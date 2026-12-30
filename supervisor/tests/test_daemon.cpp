// The daemon against a copy of the Portal's nodes in a temporary directory.
#include <unistd.h>

#include <cmath>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <string>

#include "valhalla/daemon.hpp"

using namespace valhalla;
namespace fs = std::filesystem;

static int g_checks = 0;
static int g_failures = 0;
#define CHECK(cond)                                                     \
  do {                                                                  \
    ++g_checks;                                                         \
    if (!(cond)) {                                                      \
      ++g_failures;                                                     \
      std::cerr << "FAIL " << __FILE__ << ":" << __LINE__ << ": " #cond "\n"; \
    }                                                                   \
  } while (0)

constexpr int kLauncher = 10123;

struct Portal {
  static constexpr const char* kRam = "sys/devices/system/cpu/bus_dcvs/DDR/soc:qcom,memlat:ddr:gold/min_freq";
  static constexpr const char* kBoost = "proc/sys/walt/sched_boost";
  fs::path root;
  Portal() : root(fs::temp_directory_path() / ("valhallad-" + std::to_string(::getpid()))) {
    fs::remove_all(root);
    cpu(0, 2016000);
    cpu(3, 2803200);
    cpu(7, 3187200);
    set("sys/class/kgsl/kgsl-3d0/freq_table_mhz", "692 680 615 550 475 401 348 295 220 ");
    set("sys/class/kgsl/kgsl-3d0/max_clock_mhz", "692");
    set("sys/class/kgsl/kgsl-3d0/min_clock_mhz", "401");
    set(kRam, "547000");
    set(kBoost, "0");
    set("sys/class/backlight/panel0-backlight/brightness", "120");
    zone(0, "cpu-0-0");
    zone(1, "cpu-1-9");
    zone(2, "cpu-1-10");
    zone(3, "gpuss-0");
    zone(4, "usb-therm");
    zone(5, "aoss-0");
    set("sys/class/thermal/cooling_device0/type", "cpufreq-cpu0");
    set("sys/class/thermal/cooling_device0/max_state", "20");
    set("sys/class/thermal/cooling_device0/cur_state", "0");
    set("sys/class/thermal/cooling_device12/type", "pwm-fan");
    set("sys/class/thermal/cooling_device12/max_state", "8");
    set("sys/class/thermal/cooling_device12/cur_state", "0");
    set("sys/class/power_supply/battery/capacity", "80");
    set("sys/class/power_supply/battery/temp", "310");
    set("sys/class/power_supply/battery/status", "Discharging");
    heat(40);
  }
  ~Portal() { fs::remove_all(root); }
  void set(const std::string& path, const std::string& v) {
    fs::create_directories((root / path).parent_path());
    std::ofstream(root / path) << v << "\n";
  }
  std::string get(const std::string& path) {
    std::ifstream in(root / path);
    std::string v;
    std::getline(in, v);
    return v;
  }
  void cpu(int n, int khz) {
    set("sys/devices/system/cpu/cpufreq/policy" + std::to_string(n) + "/scaling_max_freq",
        std::to_string(khz));
    set("sys/devices/system/cpu/cpufreq/policy" + std::to_string(n) + "/scaling_min_freq", "556800");
  }
  void zone(int n, const std::string& type) {
    set("sys/class/thermal/thermal_zone" + std::to_string(n) + "/type", type);
  }
  void heat(double c) {
    for (int n = 0; n < 4; ++n) temp(n, c);
    temp(4, 30);
    temp(5, 99);  // not a CPU or GPU sensor: ignored
  }
  void temp(int n, double c) {
    set("sys/class/thermal/thermal_zone" + std::to_string(n) + "/temp",
        std::to_string(static_cast<int>(c * 1000)));
  }
  std::string little() { return get("sys/devices/system/cpu/cpufreq/policy0/scaling_max_freq"); }
  std::string perf() { return get("sys/devices/system/cpu/cpufreq/policy3/scaling_max_freq"); }
  std::string prime() { return get("sys/devices/system/cpu/cpufreq/policy7/scaling_max_freq"); }
  std::string gpu() { return get("sys/class/kgsl/kgsl-3d0/max_clock_mhz"); }
  std::string gpu_min() { return get("sys/class/kgsl/kgsl-3d0/min_clock_mhz"); }
  std::string perf_min() { return get("sys/devices/system/cpu/cpufreq/policy3/scaling_min_freq"); }
  // RAM, middle cores, boost: what only a heavy game holds up.
  std::string held() { return get(kRam) + " " + perf_min() + " " + get(kBoost); }
  int fan() { return std::stoi(get("sys/class/thermal/cooling_device12/cur_state")); }
};

struct Rig {
  Portal portal;
  PortalBackend backend{portal.root.string()};
  AuditLog audit;
  Daemon daemon;
  double now = 100;
  explicit Rig(Settings s = {}) : daemon(backend, audit, s) {}
  std::string ask(const std::string& line, int uid = kLauncher) {
    return daemon.handle(line, uid, kLauncher, now, 1000 + static_cast<long>(now));
  }
  void run(int seconds) {
    for (int i = 0; i < seconds; ++i) {
      now += 1;
      daemon.tick(now, 1000 + static_cast<long>(now));
    }
  }
};

static bool has(const std::string& text, const std::string& part) {
  return text.find(part) != std::string::npos;
}

static void the_stick_lights() {
  CHECK(!parse_lights("") && !parse_lights("1:33:2BE0D8") && !parse_lights("2:33:2BE0D8:FF8800"));
  CHECK(!parse_lights("1:0:2BE0D8:FF8800") && !parse_lights("1:101:2BE0D8:FF8800"));
  CHECK(!parse_lights("1:33:2BE0D8:FF8800:1") && !parse_lights("1:33:+BE0D8:FF8800"));
  {
    Rig none;
    CHECK(has(none.ask("light"), "\"ok\":false") && has(none.ask("light set=1:50:2BE0D8:FF8800"), "\"ok\":false"));
  }
  Settings kept;
  Rig r;
  for (const char* led : {"left:stick:0", "left:stick:3", "right:stick:0", "right:stick:3"}) {
    const std::string dir = std::string("sys/class/leds/") + led;
    r.portal.set(dir + "/multi_intensity", "0 0 0");
    r.portal.set(dir + "/brightness", "0");
    r.portal.set(dir + "/max_brightness", "255");
  }
  r.portal.set("sys/class/leds/blue/brightness", "7");
  CHECK(has(r.ask("light"), "\"light\":\"0:33:000000:000000\""));
  CHECK(has(r.ask("light set=1:50:2BE0D8:FF8800", 10999), "recusado"));
  CHECK(has(r.ask("light set=1:50:2BE0D8:FF8800"), "\"light\":\"1:50:2BE0D8:FF8800\""));
  CHECK(r.portal.get("sys/class/leds/left:stick:3/multi_intensity") == "43 224 216");
  CHECK(r.portal.get("sys/class/leds/right:stick:0/multi_intensity") == "255 136 0");
  CHECK(r.portal.get("sys/class/leds/right:stick:3/brightness") == "128");
  CHECK(r.portal.get("sys/class/leds/blue/brightness") == "7");  // the charging light is not ours
  // Off keeps the colour and the level for the next time.
  CHECK(has(r.ask("light set=0:50:2BE0D8:FF8800"), "\"light\":\"0:50:2BE0D8:FF8800\""));
  CHECK(r.portal.get("sys/class/leds/left:stick:0/brightness") == "0");
  r.ask("light set=1:50:2BE0D8:FF8800");
  kept = Settings::parse(r.daemon.settings().serialize());
  CHECK(kept.lights && *kept.lights == (Lights{true, 50, 0x2BE0D8, 0xFF8800}));
  // Restarted: the kernel has them off, the first tick brings them back, once.
  for (const char* led : {"left:stick:0", "left:stick:3", "right:stick:0", "right:stick:3"})
    r.portal.set(std::string("sys/class/leds/") + led + "/brightness", "0");
  Daemon again(r.backend, r.audit, kept);
  again.tick(200, 2000);
  CHECK(r.portal.get("sys/class/leds/left:stick:0/brightness") == "128");
  r.portal.set("sys/class/leds/left:stick:0/multi_intensity", "1 2 3");  // Android's own settings
  again.tick(205, 2005);
  CHECK(r.portal.get("sys/class/leds/left:stick:0/multi_intensity") == "1 2 3");
  CHECK(has(again.handle("light", kLauncher, kLauncher, 206, 2006), "1:50:010203:FF8800"));
  CHECK(again.settings().lights->left == 0x010203);
}

static void every_mode_reaches_the_hardware() {
  Rig r;
  r.run(1);
  CHECK(r.portal.prime() == "2726400" && r.portal.perf() == "2323200" && r.portal.gpu() == "550");
  struct { const char *mode, *prime, *perf, *little, *gpu, *gpu_min; } want[] = {
      {"eco", "1977600", "1651200", "1344000", "401", "220"},
      {"balanced", "2726400", "2323200", "1785600", "550", "220"},
      {"performance", "3187200", "2803200", "2016000", "680", "220"},
      {"eco", "1977600", "1651200", "1344000", "401", "220"}};
  for (const auto& w : want) {
    const std::string s = r.ask(std::string("global mode=") + w.mode + " hz=60");
    CHECK(has(s, "\"ok\":true") && has(s, "\"verified\":true") && has(s, "\"limited\":false"));
    CHECK(has(s, std::string("\"effective\":\"") + w.mode));
    CHECK(r.portal.prime() == w.prime && r.portal.perf() == w.perf && r.portal.gpu() == w.gpu);
    CHECK(r.portal.little() == w.little && r.portal.gpu_min() == w.gpu_min);
    CHECK(r.portal.held() == "547000 556800 0");  // only a game may ask for these
  }
  CHECK(r.audit.verify());
}

static void a_game_has_its_own_mode_until_it_ends() {
  Rig r;
  r.ask("global mode=eco hz=60");
  std::string s = r.ask("session id=org.game mode=ultra hz=120 confirm=1");
  CHECK(has(s, "\"effective\":\"ultra\"") && has(s, "\"session\":\"org.game\"") && has(s, "\"refresh_hz\":120"));
  CHECK(r.portal.gpu() == "692" && r.portal.prime() == "3187200");
  r.run(120);
  CHECK(r.portal.gpu() == "692");
  CHECK(r.portal.gpu_min() == "475");
  // Changing the console mode during the game does not touch the game.
  s = r.ask("global mode=balanced hz=90");
  CHECK(has(s, "\"global\":\"balanced\"") && r.portal.gpu() == "692");
  s = r.ask("end");
  CHECK(has(s, "\"session\":\"\"") && has(s, "\"refresh_hz\":90") && r.portal.gpu() == "550" && r.portal.gpu_min() == "220");
  r.ask("session id=org.game mode=performance hz=120");
  CHECK(r.portal.gpu() == "680" && r.portal.gpu_min() == "475");
  r.ask("end");
  CHECK(r.portal.gpu_min() == "220");
  CHECK(has(r.ask("end"), "\"ok\":true"));  // nothing running: harmless
}

static void only_the_launcher_and_only_known_requests() {
  Rig r;
  r.run(1);
  CHECK(has(r.ask("global mode=performance hz=60", 10999), "\"ok\":false"));
  CHECK(has(r.ask("status", 0), "\"ok\":false"));
  CHECK(has(r.daemon.handle("status", 5, std::nullopt, 1, 1), "\"ok\":false"));
  for (const char* bad : {"", "shell id=x", "global", "global mode=turbo hz=60", "global mode=eco hz=120", "global mode=performance hz=165",
                          "global mode=ultra hz=60", "global mode=eco hz=-60", "global mode=eco hz=60 id=x",
                          "global mode=eco hz=60 mode=performance", "session mode=eco hz=60",
                          "session id=../../etc mode=eco hz=60", "session id=a\"b mode=eco hz=60",
                          "global mode=eco hz=60 path=/sys", "status x", "end id=x", "global mode=eco hz=60 cpu=5", "session id=g mode=ultra hz=60 cpu=5", "session id=g mode=ultra hz=60 cpu=-1"})
    CHECK(has(r.ask(bad), "\"ok\":false"));
  CHECK(r.portal.prime() == "2726400" && !r.daemon.in_session());
}

static void ultra_gates() {
  {
    Rig r;
    CHECK(has(r.ask("session id=g mode=ultra hz=60 confirm=0"), "\"effective\":\"performance\""));
    CHECK(r.portal.gpu() == "680");
  }
  {
    Rig r;
    r.portal.set("sys/class/power_supply/battery/capacity", "15");
    CHECK(has(r.ask("session id=g mode=ultra hz=60 confirm=1"), "\"effective\":\"performance\""));
    // Charging up during the game does not switch the overclock on by itself.
    r.portal.set("sys/class/power_supply/battery/capacity", "90");
    r.run(60);
    CHECK(r.portal.gpu() == "680");
    CHECK(has(r.ask("session id=g mode=ultra hz=60 confirm=1"), "\"effective\":\"ultra\""));
  }
  {
    Rig r;  // the stock kernel: Ultra without the extra step of the GPU
    r.portal.set("sys/class/kgsl/kgsl-3d0/freq_table_mhz", "680 615 550 475 401 348 295 220 ");
    const std::string s = r.ask("session id=g mode=ultra hz=60 confirm=1");
    CHECK(has(s, "\"effective\":\"ultra\"") && has(s, "\"verified\":true") && has(s, "\"ultra\":false"));
    CHECK(r.portal.gpu() == "680" && r.portal.held() == "4224000 556800 0");
  }
}

static void a_heavy_game_is_not_slowed_down_for_nothing() {
  Rig r;
  r.ask("session id=g mode=ultra hz=120 confirm=1");
  r.portal.heat(83);  // GPU and processor of Red Dead Redemption, for as long as it lasts
  for (int n : {0, 1, 2}) r.portal.temp(n, 89);
  r.run(600);
  CHECK(r.portal.gpu() == "692" && r.portal.prime() == "3187200" && r.portal.held() == "4224000 556800 0");
  CHECK(has(r.ask("status"), "\"cooling\":\"\"") && has(r.ask("status"), "\"limited\":false"));
}

static void heat_steps_down_and_comes_back() {
  Rig r;
  r.ask("session id=g mode=ultra hz=60 confirm=1 cpu=4");
  CHECK(r.portal.held() == "4224000 1996800 0");
  r.portal.temp(1, 91);
  r.run(1);
  CHECK(r.portal.prime() == "2726400" && r.portal.perf() == "2323200" && r.portal.gpu() == "692" && r.portal.fan() == 8);
  CHECK(r.portal.held() == "4224000 1996800 0");
  CHECK(has(r.ask("status"), "\"cooling\":\"processador\"") && has(r.ask("status"), "\"limited\":true"));
  CHECK(has(r.ask("status"), "\"effective\":\"ultra\"") && has(r.ask("meters"), "\"cooling\":\"processador\""));
  r.portal.temp(1, 95);
  r.run(1);
  CHECK(r.portal.prime() == "1977600" && r.portal.little() == "1344000" && r.portal.held() == "547000 499200 0");
  r.portal.temp(1, 85);  // cooler, not cool
  r.run(30);
  CHECK(r.portal.prime() == "1977600");
  r.portal.temp(1, 78);
  r.run(7);
  for (int i = 0; i < 20; ++i) r.ask("status");  // asking does not make time pass
  CHECK(r.portal.prime() == "1977600");
  r.run(1);
  CHECK(r.portal.prime() == "2726400");
  r.run(8);
  CHECK(r.portal.prime() == "3187200" && r.portal.held() == "4224000 1996800 0");
  r.portal.temp(3, 84);
  r.run(1);
  CHECK(r.portal.gpu() == "550" && r.portal.gpu_min() == "475" && r.portal.held() == "547000 499200 0");
  CHECK(has(r.ask("status"), "\"cooling\":\"GPU\""));
  r.portal.temp(3, 74);
  r.run(8);
  CHECK(r.portal.gpu() == "692");
  // Balanced already uses the first step's ceilings: it goes to a halfway one.
  r.ask("end");
  r.portal.temp(1, 90);
  r.run(1);
  CHECK(r.portal.prime() == "2342400" && r.portal.perf() == "2054400" && r.portal.little() == "1555200" && r.daemon.watchful());
  CHECK(r.audit.verify());
}

static void each_game_has_its_processor_plan() {
  struct { const char *cpu, *prime, *perf, *held; } want[] = {
      {"0", "3187200", "2803200", "4224000 556800 0"}, {"1", "2841600", "2457600", "4224000 556800 1"},
      {"2", "2726400", "2323200", "4224000 556800 0"}, {"3", "1977600", "1651200", "4224000 556800 0"},
      {"4", "3187200", "2803200", "4224000 1996800 0"}};
  for (const auto& w : want) {
    Rig r;
    const auto s = r.ask(std::string("session id=g mode=ultra hz=120 confirm=1 cpu=") + w.cpu);
    CHECK(has(s, "\"effective\":\"ultra\"") && has(s, "\"verified\":true"));
    CHECK(r.portal.prime() == w.prime && r.portal.perf() == w.perf && r.portal.held() == w.held);
    CHECK(r.portal.gpu() == "692" && r.portal.gpu_min() == "475");
  }
  Rig r;
  r.ask("session id=g mode=performance hz=120 cpu=4");  // the plans are Ultra's
  CHECK(r.portal.held() == "547000 556800 0" && r.portal.prime() == "3187200");
  r.ask("session id=g mode=ultra hz=120 confirm=1 cpu=1");
  r.portal.set(Portal::kBoost, "0");  // Android takes it back after its own boosts
  r.run(1);
  CHECK(r.portal.get(Portal::kBoost) == "1");
  r.portal.set("sys/class/backlight/panel0-backlight/brightness", "0");  // screen off
  r.run(1);
  CHECK(r.portal.held() == "547000 556800 0");
  r.portal.set("sys/class/drm/card0-DP-1/status", "connected");  // the game is on the TV
  r.run(1);
  CHECK(r.portal.held() == "4224000 556800 1");
  r.ask("end");
  CHECK(r.portal.held() == "547000 556800 0" && r.portal.gpu_min() == "220");
  r.portal.set(Portal::kBoost, "3");  // somebody else's
  r.run(5);
  CHECK(r.portal.get(Portal::kBoost) == "3");
}

static void a_kernel_without_the_extra_nodes_still_plays() {
  Rig r;
  for (const char* node : {Portal::kRam, Portal::kBoost, "sys/class/kgsl/kgsl-3d0/min_clock_mhz"}) fs::remove(r.portal.root / node);
  CHECK(has(r.ask("session id=g mode=ultra hz=120 confirm=1 cpu=1"), "\"verified\":true"));
  CHECK(r.portal.prime() == "2841600" && !fs::exists(r.portal.root / Portal::kRam));
}

static void a_crash_leaves_nothing_held_up() {
  Portal portal;
  portal.set(Portal::kRam, "4224000");
  portal.set(Portal::kBoost, "1");
  portal.set("sys/devices/system/cpu/cpufreq/policy3/scaling_min_freq", "1996800");
  PortalBackend backend(portal.root.string());
  AuditLog audit;
  Daemon daemon(backend, audit, {});
  daemon.tick(100, 1);
  CHECK(portal.held() == "547000 499200 0" && portal.gpu_min() == "220");
}

static void a_rounded_floor_is_let_go() {
  Rig r;
  r.ask("session id=g mode=ultra hz=120 confirm=1 cpu=4");
  // What the Portal's kernel answers to 1996800 (30/12/2026).
  r.portal.set("sys/devices/system/cpu/cpufreq/policy3/scaling_min_freq", "2054400");
  r.ask("session id=g mode=ultra hz=120 confirm=1 cpu=0");
  CHECK(r.portal.perf_min() == "499200");
}

static void the_kernel_does_not_make_the_fan_hunt() {
  Rig r;
  r.ask("session id=g mode=ultra hz=120 confirm=1");
  r.portal.heat(80);
  r.run(2);
  const int level = r.portal.fan();
  r.portal.set("sys/class/thermal/cooling_device12/cur_state", "4");
  CHECK(level > 4 && r.backend.hold_fan() && r.portal.fan() == level);
  r.portal.set("sys/class/thermal/cooling_device12/cur_state", "8");  // more is the kernel's right
  CHECK(r.backend.hold_fan() && r.portal.fan() == 8);
}

static void the_fan_rises_at_once_and_slows_down_later() {
  Rig r;
  r.ask("session id=g mode=balanced hz=120");
  r.portal.heat(80);
  r.run(1);
  const int level = r.portal.fan();
  for (int swing = 0; swing < 5; ++swing) {  // 12 °C up and down, as in FC 27
    r.portal.heat(64);
    r.run(4);
    CHECK(r.portal.fan() == level);
    r.portal.heat(80);
    r.run(1);
    CHECK(r.portal.fan() == level);
  }
  r.portal.heat(50);
  r.run(20);
  CHECK(r.portal.fan() < level);
  r.portal.heat(85);
  r.run(1);
  CHECK(r.portal.fan() == 8);
}

static void the_fan_is_never_below_stock() {
  CHECK(PortalBackend::stock_fan_level(54, 49, 46) == 0);
  CHECK(PortalBackend::stock_fan_level(55, 0, 0) == 2 && PortalBackend::stock_fan_level(85, 0, 0) == 8);
  CHECK(PortalBackend::stock_fan_level(0, 50, 0) == 1 && PortalBackend::stock_fan_level(0, 85, 0) == 8);
  CHECK(PortalBackend::stock_fan_level(0, 0, 47) == 2 && PortalBackend::stock_fan_level(0, 0, 52) == 4);
  CHECK(PortalBackend::fan_level_for(0) == 0 && PortalBackend::fan_level_for(15) == 1 &&
        PortalBackend::fan_level_for(100) == 8);
  for (int p = 0; p < 100; ++p) CHECK(PortalBackend::fan_level_for(p) <= PortalBackend::fan_level_for(p + 1));
  for (const char* mode : {"eco", "balanced", "performance"}) {
    Rig r;
    r.ask(std::string("global mode=") + mode + " hz=60");
    for (int c = 40; c <= 100; c += 3) {
      r.portal.heat(c);
      r.run(1);
      CHECK(r.portal.fan() >= PortalBackend::stock_fan_level(c, c, 30));
    }
  }
  Rig r;  // cool and idle: silent
  r.run(3);
  CHECK(r.portal.fan() == 0);
  r.portal.set("sys/class/thermal/cooling_device12/cur_state", "6");  // the kernel asked for more
  r.run(3);
  CHECK(r.portal.fan() == 6);
  r.portal.set("sys/class/thermal/cooling_device12/cur_state", "0");
  r.portal.heat(70);
  r.run(20);
  const int hot = r.portal.fan();
  r.portal.heat(35);
  r.run(90);
  CHECK(hot >= 5 && r.portal.fan() == 0);  // what we raised, we lower
}

static void drift_is_corrected_and_reported() {
  Rig r;
  r.ask("global mode=eco hz=60");
  const auto audited = r.audit.entries().size();
  r.portal.cpu(7, 3187200);  // another service raised the ceiling
  r.portal.set("sys/class/kgsl/kgsl-3d0/max_clock_mhz", "680");
  r.run(1);
  CHECK(r.portal.prime() == "1977600" && r.portal.gpu() == "401");
  r.run(300);
  CHECK(r.audit.entries().size() == audited);  // nothing changed, nothing logged

  // A GPU node that ignores writes: never reported as applied.
  const fs::path gpu = r.portal.root / "sys/class/kgsl/kgsl-3d0/max_clock_mhz";
  fs::remove(gpu);
  fs::create_symlink("/dev/full", gpu);
  const std::string s = r.ask("global mode=performance hz=60");
  CHECK(has(s, "\"verified\":false") && !has(s, "\"note\":\"\""));
  fs::remove(gpu);
  r.portal.set("sys/class/kgsl/kgsl-3d0/max_clock_mhz", "401");
  r.run(40);
  CHECK(has(r.ask("status"), "\"verified\":true") && r.portal.gpu() == "680");
}

static void lower_limits_are_respected_per_policy() {
  Rig r;
  r.portal.cpu(5, 2803200);
  r.ask("global mode=balanced hz=60");
  r.portal.cpu(3, 1651200);
  r.portal.cpu(5, 2803200);
  r.portal.cpu(7, 1977600);
  r.portal.set("sys/class/kgsl/kgsl-3d0/max_clock_mhz", "401");
  CHECK(has(r.ask("status"), "\"verified\":false"));
  r.run(100);
  CHECK(r.portal.get("sys/devices/system/cpu/cpufreq/policy5/scaling_max_freq") == "2323200");
  CHECK(r.portal.perf() == "1651200" && r.portal.prime() == "1977600" && r.portal.gpu() == "401");
  auto s = r.ask("global mode=balanced hz=90");
  CHECK(r.portal.perf() == "1651200" && r.portal.prime() == "1977600" && r.portal.gpu() == "401");
  CHECK(has(s, "\"verified\":true") && has(s, "\"limited\":true"));
  CHECK(has(s, "\"cpu_mhz\":1977") && has(s, "\"gpu_mhz\":401"));
  r.portal.cpu(7, 2726400);
  r.portal.set("sys/class/kgsl/kgsl-3d0/max_clock_mhz", "550");
  CHECK(has(r.ask("status"), "\"limited\":true"));  // only policy3 is low
  r.portal.cpu(3, 2323200);
  CHECK(has(r.ask("status"), "\"limited\":false"));
  r.portal.cpu(3, 0);
  CHECK(has(r.ask("status"), "\"verified\":false"));
  CHECK(!r.backend.reassert() && r.portal.perf() == "0");
  fs::remove(r.portal.root / "sys/devices/system/cpu/cpufreq/policy3/scaling_max_freq");
  r.portal.cpu(7, 3187200);
  CHECK(!r.backend.reassert() && r.portal.prime() == "2726400");
  CHECK(has(r.ask("status"), "\"verified\":false"));
}

static void a_kernel_that_only_says_yes_is_caught() {
  struct Deaf : PortalBackend {
    using PortalBackend::PortalBackend;
    bool put(const std::string&, const std::string&, std::string*) override { return true; }
  };
  Portal portal;
  Deaf backend(portal.root.string());
  AuditLog audit;
  Daemon daemon(backend, audit, {});
  const std::string s = daemon.handle("global mode=eco hz=60", kLauncher, kLauncher, 100, 1);
  CHECK(has(s, "\"verified\":false") && has(s, "kernel não aceitou"));
  CHECK(portal.gpu() == "692");
}

static void a_restart_does_not_forget_a_lost_ultra() {
  Rig r;
  r.ask("session id=g mode=ultra hz=60 confirm=1");
  r.portal.set("sys/class/power_supply/battery/temp", "460");
  r.run(2);
  CHECK(r.portal.gpu() == "680");
  CHECK(Settings::parse(r.daemon.settings().serialize()).policy.ultra_locked);
}

static void broken_sensors_mean_safe_mode() {
  Rig r;
  r.ask("session id=g mode=performance hz=60");
  for (int n = 0; n < 4; ++n) r.portal.set("sys/class/thermal/thermal_zone" + std::to_string(n) + "/temp", "");
  r.run(4);  // a hiccup changes nothing but the fan
  CHECK(r.portal.gpu() == "680" && r.portal.fan() == 8);
  r.run(1);
  CHECK(r.portal.gpu() == "550" && r.portal.prime() == "1977600" && r.portal.fan() == 8);
  r.portal.heat(45);
  r.run(20);
  CHECK(r.portal.gpu() == "680");
  r.portal.set("sys/class/power_supply/battery/capacity", "lixo");
  r.run(1);
  CHECK(r.portal.gpu() == "550" && has(r.ask("status"), "bateria"));
}

static void other_hardware_is_left_alone() {
  Rig r;
  r.portal.set("sys/class/thermal/cooling_device12/type", "outra-coisa");
  r.run(5);
  const std::string s = r.ask("global mode=eco hz=60");
  CHECK(has(s, "\"ok\":false") && has(s, "ventoinha") && r.portal.prime() == "3187200");
  r.portal.set("sys/class/thermal/cooling_device12/type", "pwm-fan");  // driver loaded late
  r.run(1);
  CHECK(r.portal.prime() == "2726400");
}

static void choices_survive_and_stopping_is_safe() {
  Rig r;
  r.ask("global mode=performance hz=90");
  const Settings s = Settings::parse(r.daemon.settings().serialize());
  CHECK(s.mode == ProfileId::Performance && s.refresh_hz == 90);
  Rig again(s);
  again.run(1);
  CHECK(again.portal.gpu() == "680" && has(again.ask("status"), "\"refresh_hz\":90"));
  again.daemon.shutdown(again.now, 1);
  CHECK(again.portal.gpu() == "550" && again.portal.prime() == "2726400");
  for (const char* bad : {"", "lixo", "mode=ultra hz=60", "mode=eco hz=120", "mode=performance hz=144", "mode=performance"})
    CHECK(Settings::parse(bad).mode == ProfileId::Balanced && Settings::parse(bad).refresh_hz == 60);
  CHECK(Settings::parse("mode=eco hz=60 locked=1 hold=1").mode == ProfileId::Eco);  // written before 0.33.0
}

static void a_custom_fan_curve_only_adds_cooling() {
  Rig r;
  r.run(1);
  CHECK(has(r.ask("fan curve=40:50,60:80"), "\"fan_curve\":\"40:50,60:80\""));
  r.portal.heat(42);  // stock and Balanced would still be silent
  r.run(2);
  CHECK(r.portal.fan() == PortalBackend::fan_level_for(50));
  r.portal.heat(38);  // less than 5 °C below the point: no hunting
  r.run(2);
  CHECK(r.portal.fan() == PortalBackend::fan_level_for(50));
  r.portal.heat(33);
  r.run(2);
  CHECK(r.portal.fan() == 0);
  r.ask("fan curve=30:0");  // as lazy as it gets
  for (int c = 40; c <= 100; c += 3) {
    r.portal.heat(c);
    r.run(1);
    CHECK(r.portal.fan() >= PortalBackend::stock_fan_level(c, c, 30));
  }
  for (int n = 0; n < 4; ++n) r.portal.set("sys/class/thermal/thermal_zone" + std::to_string(n) + "/temp", "");
  r.run(1);
  CHECK(r.portal.fan() == 8);  // blind
  const Settings s = Settings::parse(r.daemon.settings().serialize());
  CHECK(to_string(s.fan) == "30:0");
  CHECK(has(r.ask("fan curve=auto"), "\"fan_curve\":\"\""));
  for (const char* bad : {"", "40", "40:", "40:101", "29:10", "96:10", "50:40,50:50", "50:40,45:50", "50:40,60:30",
                          "50:40,", ",50:40", "31:1,32:1,33:1,34:1,35:1,36:1,37:1,38:1,39:1", "50:-1", "50:4 0"})
    CHECK(has(r.ask(std::string("fan curve=") + bad), "\"ok\":false"));
}

static void meters_read_what_the_kernel_says() {
  Rig r;
  r.run(1);
  CHECK(has(r.ask("meters"), "\"fps\":-1") && has(r.ask("meters"), "\"gpu_busy\":-1"));
  r.portal.set("sys/class/drm/sde-crtc-0/measured_fps", "fps: 59.9 duration:1000000 frame_count:60");
  r.portal.set("sys/class/drm/sde-crtc-1/measured_fps", "fps: 0.0 duration:1000000 frame_count:0");
  r.portal.set("sys/class/kgsl/kgsl-3d0/gpu_busy_percentage", "37 %");
  r.portal.set("sys/class/kgsl/kgsl-3d0/gpuclk", "615000000");
  r.portal.set("sys/devices/system/cpu/cpufreq/policy7/scaling_cur_freq", "2726400");
  r.portal.heat(61);
  const std::string m = r.ask("meters");
  CHECK(has(m, "\"fps\":59.9") && has(m, "\"gpu_busy\":37") && has(m, "\"gpu_mhz\":615") &&
        has(m, "\"cpu_mhz\":2726") && has(m, "\"cpu_c\":61") && has(m, "\"tv\":false"));
  CHECK(has(r.ask("meters", 10999), "\"ok\":false"));
}

static void the_panel_is_only_off_while_a_tv_is_there() {
  const char* power = "sys/class/backlight/panel0-backlight/bl_power";
  Rig r;
  r.portal.set(power, "4");  // left behind by a crash
  r.run(1);
  CHECK(r.portal.get(power) == "0");
  r.portal.set("sys/class/drm/card0-DP-1/status", "disconnected");
  CHECK(has(r.ask("screen panel=off"), "\"ok\":false") && r.portal.get(power) == "0");
  r.portal.set("sys/class/drm/card0-DP-1/status", "connected");
  CHECK(has(r.ask("screen panel=off"), "\"panel\":false") && r.portal.get(power) == "4" && r.daemon.watchful());
  r.portal.set("sys/class/drm/card0-DP-1/status", "disconnected");
  r.run(1);
  CHECK(r.portal.get(power) == "0" && !r.daemon.watchful());
  r.portal.set("sys/class/drm/card0-DP-1/status", "connected");
  r.ask("screen panel=off");
  r.daemon.shutdown(r.now, 1);
  CHECK(r.portal.get(power) == "0");
  CHECK(has(r.ask("screen panel=0"), "\"ok\":false") && has(r.ask("screen"), "\"ok\":false"));
}

static void clock_samples_are_optional_and_read_only() {
  Rig r;
  r.run(1);
  const auto before = r.audit.entries().size();
  CHECK(has(r.ask("status"), "\"cpu_now_mhz\":0"));
  CHECK(has(r.ask("status"), "\"gpu_now_mhz\":0"));
  auto cpu = "sys/devices/system/cpu/cpufreq/policy7/scaling_cur_freq";
  auto gpu = "sys/class/kgsl/kgsl-3d0/gpuclk";
  r.portal.set(cpu, "1651200");
  r.portal.set(gpu, "348000000");
  const auto s = r.ask("status");
  CHECK(has(s, "\"cpu_now_mhz\":1651") && has(s, "\"gpu_now_mhz\":348"));
  CHECK(has(s, "\"cpu_mhz\":2726") && has(s, "\"gpu_mhz\":550"));
  CHECK(has(s, "\"sensor_ok\":true"));
  r.portal.set(cpu, "off");
  r.portal.set(gpu, "-1");
  r.portal.set("sys/class/kgsl/kgsl-3d0/devfreq/cur_freq", "401000000");
  CHECK(has(r.ask("status"), "\"gpu_now_mhz\":401"));
  CHECK(has(r.ask("status"), "\"cpu_now_mhz\":0"));
  CHECK(r.portal.get(cpu) == "off" && r.portal.get(gpu) == "-1");
  CHECK(r.audit.entries().size() == before);
}

static void a_warm_entry_and_fresh_fan_samples() {
  Rig r;
  r.run(10);
  r.portal.temp(3, 72);  // straight from another game
  CHECK(has(r.ask("session id=warm mode=ultra hz=120 confirm=1"), "\"effective\":\"ultra\""));
  r.portal.temp(3, 88);
  r.run(1);
  CHECK(r.portal.fan() == 8);
  r.portal.heat(35);
  r.run(40);
  CHECK(r.portal.fan() == 0);
  r.portal.temp(4, 53);
  r.run(1);
  CHECK(r.portal.fan() >= 4);
  r.portal.set("sys/class/thermal/thermal_zone3/temp", "off");
  r.run(1);
  CHECK(r.portal.fan() == 8 && r.portal.gpu() == "692");
  r.run(4);
  CHECK(r.portal.gpu() == "550");
  const auto blind = r.ask("session id=blind mode=ultra hz=60 confirm=1");
  CHECK(has(blind, "sensor") && !has(blind, "bateria") && r.portal.gpu() == "550");
  r.portal.heat(38);
  r.run(20);
  CHECK(r.portal.gpu() == "680");  // refused at the door: it does not slip in later
  CHECK(r.audit.verify());
}

int main() {
  a_warm_entry_and_fresh_fan_samples();
  clock_samples_are_optional_and_read_only();
  the_stick_lights();
  every_mode_reaches_the_hardware();
  a_game_has_its_own_mode_until_it_ends();
  only_the_launcher_and_only_known_requests();
  ultra_gates();
  a_heavy_game_is_not_slowed_down_for_nothing();
  heat_steps_down_and_comes_back();
  each_game_has_its_processor_plan();
  a_kernel_without_the_extra_nodes_still_plays();
  a_crash_leaves_nothing_held_up();
  a_rounded_floor_is_let_go();
  the_kernel_does_not_make_the_fan_hunt();
  the_fan_rises_at_once_and_slows_down_later();
  the_fan_is_never_below_stock();
  drift_is_corrected_and_reported();
  lower_limits_are_respected_per_policy();
  a_kernel_that_only_says_yes_is_caught();
  a_restart_does_not_forget_a_lost_ultra();
  broken_sensors_mean_safe_mode();
  other_hardware_is_left_alone();
  choices_survive_and_stopping_is_safe();
  a_custom_fan_curve_only_adds_cooling();
  meters_read_what_the_kernel_says();
  the_panel_is_only_off_while_a_tv_is_there();
  std::cout << (g_failures == 0 ? "PASS" : "FAIL") << ": " << (g_checks - g_failures) << "/"
            << g_checks << " checks\n";
  return g_failures == 0 ? 0 : 1;
}
