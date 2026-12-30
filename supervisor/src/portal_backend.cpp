#include "valhalla/portal_backend.hpp"

#include <fcntl.h>
#include <unistd.h>

#include <algorithm>
#include <cerrno>
#include <cstdlib>
#include <cstring>
#include <filesystem>
#include <sstream>

namespace valhalla {
namespace fs = std::filesystem;
namespace {

constexpr Node kClocks[] = {Node::CpuPrimeMaxKhz, Node::CpuPerformanceMaxKhz, Node::CpuEfficiencyMaxKhz, Node::GpuMaxHz};

// Compare in the units exported by each driver (kHz for CPU, MHz for GPU).
long driver_limit(Node node, const std::string& requested) {
  return std::strtol(requested.c_str(), nullptr, 10) / (node == Node::GpuMaxHz ? 1000000L : 1L);
}

constexpr const char* kCpufreq = "sys/devices/system/cpu/cpufreq";
constexpr const char* kKgsl = "sys/class/kgsl/kgsl-3d0";
constexpr const char* kThermal = "sys/class/thermal";
constexpr const char* kDrm = "sys/class/drm";
constexpr const char* kPanelPower = "sys/class/backlight/panel0-backlight/bl_power";
constexpr const char* kPanelLevel = "sys/class/backlight/panel0-backlight/brightness";
constexpr const char* kRamFloor = "sys/devices/system/cpu/bus_dcvs/DDR/soc:qcom,memlat:ddr:gold/min_freq";
constexpr const char* kSchedBoost = "proc/sys/walt/sched_boost";
constexpr const char* kLeds = "sys/class/leds";
constexpr const char* kBattery = "sys/class/power_supply/battery";

// pwm-fan "cooling-levels" of the Portal's device tree.
constexpr int kFanPwm[] = {0, 40, 65, 75, 90, 100, 120, 150, 175};
constexpr int kFanMaxLevel = 8;
constexpr int kFanCoolerTicks = 8;  // one a second during a game
constexpr double kFanQuietBelowC = 45;  // first point of every profile curve

bool starts_with(const std::string& s, const char* prefix) { return s.rfind(prefix, 0) == 0; }

std::vector<std::string> list(const std::string& dir, const char* prefix) {
  std::vector<std::string> out;
  std::error_code ec;
  for (fs::directory_iterator it(dir, ec), end; !ec && it != end; it.increment(ec))
    if (starts_with(it->path().filename().string(), prefix)) out.push_back(it->path().string());
  std::sort(out.begin(), out.end(), [](const std::string& a, const std::string& b) {
    return a.size() != b.size() ? a.size() < b.size() : a < b;  // policy7 < policy10
  });
  return out;
}
}  // namespace

PortalBackend::PortalBackend(std::string root) : root_(std::move(root)) {
  if (root_.empty() || root_.back() != '/') root_ += '/';
  const auto battery = root_ + kBattery;
  capacity_path_ = battery + "/capacity";
  battery_temp_path_ = battery + "/temp";
  status_path_ = battery + "/status";
}

std::optional<std::string> PortalBackend::get(const std::string& path) const {
  int fd = ::open(path.c_str(), O_RDONLY | O_CLOEXEC);
  if (fd < 0) return std::nullopt;
  char buf[4096];
  ssize_t n;
  do {
    n = ::read(fd, buf, sizeof buf);
  } while (n < 0 && errno == EINTR);
  ::close(fd);
  if (n <= 0) return std::nullopt;
  std::string text(buf, static_cast<std::size_t>(n));
  while (!text.empty() && (text.back() == '\n' || text.back() == ' ' || text.back() == '\0'))
    text.pop_back();
  return text;
}

std::optional<long> PortalBackend::number(const std::string& path) const {
  auto text = get(path);
  if (!text) return std::nullopt;
  char* end = nullptr;
  errno = 0;
  long v = std::strtol(text->c_str(), &end, 10);
  if (errno || end == text->c_str() || *end != '\0') return std::nullopt;
  return v;
}

bool PortalBackend::put(const std::string& path, const std::string& value, std::string* error) {
#ifndef VALHALLA_ALLOW_SYSFS_WRITE
  (void)path;
  (void)value;
  *error = "negado: build sem VALHALLA_ALLOW_SYSFS_WRITE";
  return false;
#else
  int fd = ::open(path.c_str(), O_WRONLY | O_TRUNC | O_CLOEXEC);
  if (fd < 0) {
    *error = path + ": " + std::strerror(errno);
    return false;
  }
  ssize_t n;
  do {
    n = ::write(fd, value.data(), value.size());
  } while (n < 0 && errno == EINTR);
  const int err = errno;
  ::close(fd);
  if (n == static_cast<ssize_t>(value.size())) return true;
  *error = path + ": " + (n < 0 ? std::strerror(err) : "escrita incompleta");
  return false;
#endif
}

bool PortalBackend::discover() {
  if (ready()) return true;
  cpu_perf_.clear();
  cpu_little_.clear();
  prime_paths_.clear();
  gpu_paths_.clear();
  temps_.clear();
  fan_cpu_.clear();
  fan_gpu_.clear();
  fan_usb_.clear();
  cpu_prime_ = gpu_ = fan_ = "";

  const auto policies = list(root_ + kCpufreq, "policy");
  if (policies.size() >= 3) {
    for (std::size_t i = 1; i + 1 < policies.size(); ++i)
      cpu_perf_.push_back(policies[i] + "/scaling_max_freq");
    cpu_little_.push_back(policies.front() + "/scaling_max_freq");
    cpu_prime_ = policies.back() + "/scaling_max_freq";
  }
  if (get(root_ + kKgsl + "/freq_table_mhz")) gpu_ = root_ + kKgsl + "/max_clock_mhz";
  for (const auto& dir : list(root_ + kThermal, "cooling_device"))
    if (get(dir + "/type").value_or("") == "pwm-fan" &&
        number(dir + "/max_state").value_or(-1) == kFanMaxLevel)
      fan_ = dir + "/cur_state";
  for (const auto& dir : list(root_ + kThermal, "thermal_zone")) {
    const std::string type = get(dir + "/type").value_or("");
    if (type == "usb-therm") fan_usb_.push_back(dir + "/temp");
    if (!starts_with(type, "cpu-") && !starts_with(type, "gpuss-")) continue;
    Role role = Role::Other;
    if (type == "cpu-1-9" || type == "cpu-1-10") {
      role = Role::CpuFan;
      fan_cpu_.push_back(dir + "/temp");
    } else if (type == "gpuss-0" || type == "gpuss-1") {
      role = Role::GpuFan;
      fan_gpu_.push_back(dir + "/temp");
    }
    temps_.push_back({dir + "/temp", role, starts_with(type, "gpuss-")});
  }

  std::string missing;
  auto need = [&missing](bool found, const char* what) {
    if (!found) missing += (missing.empty() ? "" : ", ") + std::string(what);
  };
  need(!cpu_prime_.empty() && number(cpu_prime_), "CPU");
  need(!gpu_.empty() && number(gpu_), "GPU");
  need(!fan_.empty(), "ventoinha");
  need(!temps_.empty(), "sensores de temperatura");
  problem_ = missing.empty() ? "" : "não encontrado neste aparelho: " + missing;
  if (ready()) {
    prime_paths_.push_back(cpu_prime_);
    gpu_paths_.push_back(gpu_);
  }
  return ready();
}

const std::vector<std::string>& PortalBackend::paths(Node node) const {
  static const std::vector<std::string> empty;
  switch (node) {
    case Node::CpuPrimeMaxKhz: return prime_paths_;
    case Node::CpuPerformanceMaxKhz: return cpu_perf_;
    case Node::CpuEfficiencyMaxKhz: return cpu_little_;
    case Node::GpuMaxHz: return gpu_paths_;
    default: return empty;
  }
}

std::optional<std::string> PortalBackend::read(Node node) {
  if (!ready()) return std::nullopt;
  if (node == Node::FanPercent || node == Node::RefreshHz) {
    auto it = asked_.find(node);
    return it == asked_.end() ? std::nullopt : std::optional<std::string>(it->second);
  }
  std::optional<long> highest;
  for (const auto& path : paths(node)) {
    auto v = number(path);
    if (!v || *v <= 0) return std::nullopt;
    highest = std::max(highest.value_or(*v), *v);
  }
  if (!highest) return std::nullopt;
  return std::to_string(node == Node::GpuMaxHz ? *highest * 1000000L : *highest);
}

WriteResult PortalBackend::write(Node node, const std::string& value) {
  WriteResult r{node, value, false, false, false, ""};
  if (!ready()) {
    r.denied = true;
    r.message = "negado: " + problem_;
    return r;
  }
  const long wanted = std::strtol(value.c_str(), nullptr, 10);
  switch (node) {
    case Node::RefreshHz:
      asked_[node] = value;
      r.ok = true;
      r.message = "taxa aplicada pelo launcher nas configurações do Android";
      return r;
    case Node::FanPercent:
      asked_[node] = value;
      r.ok = cool();
      r.message = r.ok ? "ventoinha no nível " + std::to_string(fan_level())
                       : "ventoinha não respondeu";
      return r;
    case Node::ThermalTempMilliC:
      r.denied = true;
      r.message = "negado: sensor é somente leitura";
      return r;
    default: break;
  }
  const long limit = driver_limit(node, value);
  const auto previous = asked_.find(node);
  if (previous != asked_.end() && previous->second == value) {
    // Fan or refresh changes can reapply an otherwise unchanged profile.
    r.ok = enforce(node, limit);
    r.message = r.ok ? "dentro do teto" : "não foi possível confirmar o teto";
    return r;
  }
  const std::string text = std::to_string(limit);
  asked_[node] = value;
  for (const auto& path : paths(node))
    if (!put(path, text, &r.message)) return r;
  // The GPU driver applies the limit from a notifier: give it a moment, then
  // believe the kernel and not the write.
  long actual = -1;
  for (int attempt = 0; attempt < 5; ++attempt) {
    actual = std::strtol(read(node).value_or("-1").c_str(), nullptr, 10);
    if (actual == wanted) break;
    ::usleep(20000);
  }
  r.ok = actual >= 0 && actual <= wanted;
  r.message = actual == wanted ? "confirmado pelo kernel"
              : r.ok           ? "kernel mantém " + std::to_string(actual) + " (mais baixo)"
                               : "kernel não aceitou: está em " + std::to_string(actual);
  return r;
}

bool PortalBackend::gpu_supports(int mhz) const {
  std::istringstream table(get(root_ + kKgsl + "/freq_table_mhz").value_or(""));
  for (int f; table >> f;)
    if (f == mhz) return true;
  return false;
}

int PortalBackend::gpu_top() const {
  std::istringstream table(get(root_ + kKgsl + "/freq_table_mhz").value_or(""));
  int top = 0;
  for (int f; table >> f;) top = std::max(top, f);
  return top;
}

bool PortalBackend::screen_on() const {
  return number(root_ + kPanelLevel).value_or(1) > 0 || tv_connected();
}

bool PortalBackend::set_floors(const Floors& wanted) {
  if (!ready()) return false;
  bool ok = true;
  std::string error;
  std::istringstream table(get(root_ + kKgsl + "/freq_table_mhz").value_or(""));
  int lowest = 0;
  for (int f; table >> f;)
    if (f > 0 && (!lowest || f < lowest)) lowest = f;
  const std::string gpu = root_ + kKgsl + "/min_clock_mhz";
  const int mhz = wanted.gpu_mhz && gpu_supports(wanted.gpu_mhz) ? wanted.gpu_mhz : lowest;
  if (const auto now = number(gpu); now && mhz && *now != mhz) ok = put(gpu, std::to_string(mhz), &error) && ok;

  // Processor and RAM: up when asked, down only from where we took them. Below
  // that, the system's own choice stands.
  auto raise = [&](const std::string& path, long high, long low, bool up) {
    const auto now = number(path);
    if (!now) return;
    // The kernel rounds a speed up to its table: 1996800 reads back as 2054400.
    const bool ours = *now >= high && *now <= high + high / 20;
    if (up ? *now < high : ours) ok = put(path, std::to_string(up ? high : low), &error) && ok;
  };
  for (const auto& max : cpu_perf_)
    raise(max.substr(0, max.rfind('/')) + "/scaling_min_freq", Floors::kCpuSteadyKhz, Floors::kCpuLowestKhz,
          wanted.cpu_performance_khz == Floors::kCpuSteadyKhz);
  raise(root_ + kRamFloor, Floors::kRamHighestKhz, Floors::kRamLowestKhz, wanted.ram_khz == Floors::kRamHighestKhz);
  // 2 and 3 are other kinds of boost, Android's own: not ours to undo.
  raise(root_ + kSchedBoost, 1, 0, wanted.boost);
  return ok;
}

Sensors PortalBackend::sense() {
  Sensors s;
  for (const auto& zone : temps_) {
    const auto milli = number(zone.path);
    if (milli && *milli > 0) {
      const double instant = *milli / 1000.0;
      if (zone.role == Role::CpuFan) s.fan_cpu_c = std::max(s.fan_cpu_c, instant);
      if (zone.role == Role::GpuFan) s.fan_gpu_c = std::max(s.fan_gpu_c, instant);
    }
    if (!milli || *milli <= 0 || *milli > 150000) continue;  // sensor off or broken
    const double c = std::min(*milli / 1000.0, 120.0);
    double& side = zone.gpu ? s.gpu_c : s.cpu_c;
    side = std::max(side, c);
    s.hottest_c = s.thermal_ok ? std::max(s.hottest_c, c) : c;
    s.thermal_ok = true;
  }
  auto level = number(capacity_path_);
  s.battery_ok = level && *level >= 0 && *level <= 100;
  if (s.battery_ok) s.battery_percent = static_cast<int>(*level);
  if (auto t = number(battery_temp_path_); t && *t > -200 && *t < 800) s.battery_temp_c = *t / 10.0;
  const std::string status = get(status_path_).value_or("");
  s.charging = status == "Charging" || status == "Full";
  return s;
}

bool PortalBackend::reassert() {
  if (!ready()) return false;
  bool ok = true;
  for (Node node : kClocks) {
    const auto it = asked_.find(node);
    if (it == asked_.end()) continue;
    ok = enforce(node, driver_limit(node, it->second)) && ok;
  }
  return ok;
}

bool PortalBackend::enforce(Node node, long limit) {
  bool ok = true;
  for (const auto& path : paths(node)) {
    auto current = number(path);
    if (!current || *current <= 0) {
      ok = false;
      continue;
    }
    if (*current <= limit) continue;
    // One CPU policy can be throttled while another exceeds the profile.
    // Never write the entire group to correct only one of them.
    std::string error;
    if (!put(path, std::to_string(limit), &error)) {
      ok = false;
      continue;
    }
    for (int attempt = 0; attempt < 5; ++attempt) {
      if (attempt) ::usleep(20000);
      current = number(path);
      if (current && *current > 0 && *current <= limit) break;
    }
    if (!current || *current <= 0 || *current > limit) ok = false;
  }
  return ok;
}

PortalBackend::Clocks PortalBackend::clocks() const {
  Clocks result;
  if (!ready()) {
    result.within_limits = false;
    return result;
  }
  // Query only when someone asks for status, never on the watchdog path.
  const auto dir = cpu_prime_.substr(0, cpu_prime_.rfind('/') + 1);
  const long khz = number(dir + "scaling_cur_freq").value_or(0);
  auto hz = number(root_ + kKgsl + "/gpuclk");
  if (!hz || *hz <= 0) hz = number(root_ + kKgsl + "/devfreq/cur_freq");
  if (khz >= 1000 && khz <= 5000000) result.prime_now_mhz = khz / 1000;
  if (hz && *hz >= 1000000 && *hz <= 2000000000L) result.gpu_now_mhz = *hz / 1000000;

  for (Node node : kClocks) {
    const auto it = asked_.find(node);
    const long limit = it == asked_.end() ? 0 : driver_limit(node, it->second);
    for (const auto& path : paths(node)) {
      const auto current = number(path);
      if (!current || *current <= 0) {
        result.within_limits = false;
        continue;
      }
      if (node == Node::CpuPrimeMaxKhz) result.prime_mhz = *current / 1000;
      if (node == Node::GpuMaxHz) result.gpu_mhz = *current;
      if (*current > limit) result.within_limits = false;
      if (*current < limit) result.limited = true;
    }
  }
  return result;
}

// The trips of kalamap-moorechip-thermal.dtsi: one level every 5 °C, from
// level 2 with the CPU at 55 °C and from level 1 with the GPU at 50 °C, plus
// two steps for the charging port.
int PortalBackend::stock_fan_level(double cpu_c, double gpu_c, double usb_c) {
  auto level = [](double c, double first, int start) {
    return c < first ? 0 : std::min(kFanMaxLevel, start + static_cast<int>((c - first) / 5));
  };
  const int usb = usb_c >= 52 ? 4 : usb_c >= 47 ? 2 : 0;
  return std::max({level(cpu_c, 55, 2), level(gpu_c, 50, 1), usb});
}

int PortalBackend::fan_level_for(int percent) {
  for (int i = 0; i < kFanMaxLevel; ++i)
    if (kFanPwm[i] * 100 >= percent * kFanPwm[kFanMaxLevel]) return i;
  return kFanMaxLevel;
}

int PortalBackend::fan_level() { return static_cast<int>(number(fan_).value_or(-1)); }

bool PortalBackend::cool(const Sensors* sample, bool steady) {
  const auto current = number(fan_);
  if (!current) return false;
  auto hottest = [this](const std::vector<std::string>& zones) {
    double c = -1;
    for (const auto& z : zones) c = std::max(c, number(z).value_or(-1000) / 1000.0);
    return c;
  };
  const double cpu = sample ? sample->fan_cpu_c : hottest(fan_cpu_);
  const double gpu = sample ? sample->fan_gpu_c : hottest(fan_gpu_);
  const double usb = hottest(fan_usb_);
  if (cpu < 0 || gpu < 0) {
    stock_level_ = kFanMaxLevel;  // blind: cool as much as possible
  } else {
    // Same hysteresis as the kernel (10 °C, 3 °C on the port): no hunting.
    stock_level_ = std::max(stock_fan_level(cpu, gpu, usb),
                            std::min(stock_level_, stock_fan_level(cpu + 10, gpu + 10, usb + 3)));
  }
  const auto it = asked_.find(Node::FanPercent);
  const int percent = it == asked_.end() ? 0 : std::atoi(it->second.c_str());
  if (!curve_.empty() && percent < 100) {
    const double hot = std::max(cpu, gpu);
    if (hot < 0) return finish_fan(*current, kFanMaxLevel, steady);
    // Sensors jump under load: slow down only once it is 5 °C cooler.
    curve_level_ = std::max(fan_level_for(curve_percent(curve_, hot)),
                            std::min(curve_level_, fan_level_for(curve_percent(curve_, hot + 5))));
    return finish_fan(*current, std::max(stock_level_, curve_level_), steady);
  }
  const bool quiet = percent < 100 && std::max(cpu, gpu) < kFanQuietBelowC;
  return finish_fan(*current, std::max(stock_level_, quiet ? 0 : fan_level_for(percent)),
                    steady);
}

bool PortalBackend::finish_fan(long current, int target, bool steady) {
  // A game swings 10 °C within seconds. Speed up at once, slow down only after
  // it has stayed cooler; a new setting (not steady) counts at once.
  if (steady && target < own_level_ && ++cooler_ < kFanCoolerTicks) target = own_level_;
  else cooler_ = 0;
  // Above the target by the kernel's own decision: leave it alone.
  if (current == target || (current > target && current != own_level_)) return true;
  std::string error;
  if (!put(fan_, std::to_string(target), &error)) return false;
  own_level_ = target;
  return true;
}

bool PortalBackend::hold_fan() {
  const auto current = number(fan_);
  if (!current || own_level_ < 0 || *current >= own_level_) return true;
  std::string error;
  return put(fan_, std::to_string(own_level_), &error);
}

int PortalBackend::curve_percent(const FanCurve& curve, double temp_c) {
  int percent = 0;
  for (const auto& [from, value] : curve)
    if (temp_c >= from) percent = value;
  return percent;
}

Meters PortalBackend::meters() const {
  Meters m;
  // "fps: 59.9 duration:1000000 frame_count:60", one per screen; the busiest
  // is the one the game is on. No file: another kernel.
  for (const auto& dir : list(root_ + kDrm, "sde-crtc-")) {
    const std::string text = get(dir + "/measured_fps").value_or("");
    if (!starts_with(text, "fps: ")) continue;
    m.fps = std::max(m.fps, std::strtod(text.c_str() + 5, nullptr));
  }
  if (!cpu_prime_.empty()) {
    const auto khz = number(cpu_prime_.substr(0, cpu_prime_.rfind('/')) + "/scaling_cur_freq");
    if (khz) m.cpu_mhz = static_cast<int>(*khz / 1000);
  }
  if (const auto hz = number(root_ + kKgsl + "/gpuclk")) m.gpu_mhz = static_cast<int>(*hz / 1000000);
  if (const auto busy = get(root_ + kKgsl + "/gpu_busy_percentage"))  // "37 %"
    m.gpu_busy = std::clamp(std::atoi(busy->c_str()), 0, 100);
  auto hottest = [this](const std::vector<std::string>& zones) {
    double c = -1;
    for (const auto& z : zones) c = std::max(c, number(z).value_or(-1000) / 1000.0);
    return c;
  };
  m.cpu_c = hottest(fan_cpu_);
  m.gpu_c = hottest(fan_gpu_);
  return m;
}

bool PortalBackend::tv_connected() const {
  for (const auto& dir : list(root_ + kDrm, "card0-"))
    if (dir.find("-DP-") != std::string::npos && get(dir + "/status").value_or("") == "connected") return true;
  return false;
}

bool PortalBackend::panel_light(bool on) {
  const std::string path = root_ + kPanelPower, value = on ? "0" : "4";  // FB_BLANK_UNBLANK, POWERDOWN
  const auto now = get(path);
  if (!now) return false;
  std::string error;
  return *now == value || (put(path, value, &error) && get(path).value_or("") == value);
}

// "left:stick:0" to "left:stick:3", each with one intensity for red, green and
// blue. The first of each side speaks for it: we always paint them all.
std::optional<Lights> PortalBackend::lights() const {
  Lights out;
  bool found = false;
  auto side = [&](const char* prefix, int* color) {
    const auto leds = list(root_ + kLeds, prefix);
    if (leds.empty()) return;
    std::istringstream text(get(leds[0] + "/multi_intensity").value_or(""));
    int r, g, b;
    if (!(text >> r >> g >> b)) return;
    found = true;
    auto byte = [](int v) { return std::clamp(v, 0, 255); };
    *color = byte(r) << 16 | byte(g) << 8 | byte(b);
    const long now = number(leds[0] + "/brightness").value_or(0);
    const long top = std::max(1L, number(leds[0] + "/max_brightness").value_or(255));
    if (now > 0) {
      out.on = true;
      out.level = static_cast<int>(std::clamp((now * 100 + top / 2) / top, 1L, 100L));
    }
  };
  side("left:", &out.left);
  side("right:", &out.right);
  return found ? std::optional<Lights>(out) : std::nullopt;
}

bool PortalBackend::set_lights(const Lights& wanted) {
  bool found = false, ok = true;
  for (const auto& [prefix, color] : {std::pair("left:", wanted.left), std::pair("right:", wanted.right)}) {
    const std::string rgb = std::to_string(color >> 16 & 255) + " " + std::to_string(color >> 8 & 255) +
                            " " + std::to_string(color & 255);
    for (const auto& led : list(root_ + kLeds, prefix)) {
      if (!get(led + "/multi_intensity")) continue;
      found = true;
      const long top = std::max(1L, number(led + "/max_brightness").value_or(255));
      const long level = wanted.on ? std::max(1L, (top * wanted.level + 50) / 100) : 0;
      std::string error;
      ok = put(led + "/multi_intensity", rgb, &error) && ok;
      ok = put(led + "/brightness", std::to_string(level), &error) && ok;
    }
  }
  return found && ok;
}

}  // namespace valhalla
