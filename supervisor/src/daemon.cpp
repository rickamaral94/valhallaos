#include "valhalla/daemon.hpp"

#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <map>
#include <sstream>

namespace valhalla {
namespace {

// CPU sensors jump 20 °C in a fraction of a second under any load. The policy
// acts on what lasts; the kernel keeps its own instant protection, and the
// fan always follows the instant reading.
constexpr double kSmoothingSeconds = 8;
constexpr double kFanDownAfterSeconds = 15;
constexpr double kRetryAfterSeconds = 30;

std::optional<int> to_int(const std::string& s) {
  if (s.empty() || s.size() > 6) return std::nullopt;
  for (char c : s)
    if (c < '0' || c > '9') return std::nullopt;
  return std::atoi(s.c_str());
}

bool valid_id(const std::string& id) {
  if (id.empty() || id.size() > 200) return false;
  return std::all_of(id.begin(), id.end(), [](unsigned char c) {
    return std::isalnum(c) || c == '.' || c == '_' || c == '-' || c == '%' || c == ':';
  });
}

// "key=value" words. Unknown or repeated keys make the request invalid.
std::optional<std::map<std::string, std::string>> parse_args(std::istringstream& words) {
  std::map<std::string, std::string> out;
  for (std::string w; words >> w;) {
    const auto eq = w.find('=');
    if (eq == std::string::npos) return std::nullopt;
    const std::string key = w.substr(0, eq);
    if (key != "id" && key != "mode" && key != "hz" && key != "confirm" && key != "curve" && key != "panel" && key != "set" && key != "cpu") return std::nullopt;
    if (!out.emplace(key, w.substr(eq + 1)).second) return std::nullopt;
  }
  return out;
}

bool offers(ProfileId mode, int hz) {
  const auto& options = PolicyEngine::profile(mode).refresh_hz_options;
  return std::find(options.begin(), options.end(), hz) != options.end();
}

bool same_ceilings(const PolicyDecision& a, const PolicyDecision& b) {
  return a.effective == b.effective && a.action == b.action &&
         a.cpu_prime_khz == b.cpu_prime_khz && a.cpu_performance_khz == b.cpu_performance_khz &&
         a.cpu_efficiency_khz == b.cpu_efficiency_khz &&
         a.gpu_mhz == b.gpu_mhz && a.refresh_hz == b.refresh_hz;
}

std::string join(const std::vector<std::string>& parts) {
  std::string out;
  for (const auto& p : parts) out += (out.empty() ? "" : "; ") + p;
  return out;
}
}  // namespace

std::optional<FanCurve> parse_fan_curve(const std::string& text) {
  FanCurve curve;
  std::istringstream points(text);
  for (std::string point; std::getline(points, point, ',');) {
    const auto colon = point.find(':');
    if (colon == std::string::npos) return std::nullopt;
    const auto c = to_int(point.substr(0, colon)), percent = to_int(point.substr(colon + 1));
    if (!c || !percent || *c < 30 || *c > 95 || *percent > 100 || curve.size() == 8) return std::nullopt;
    if (!curve.empty() && (*c <= curve.back().first || *percent < curve.back().second)) return std::nullopt;
    curve.emplace_back(*c, *percent);
  }
  if (curve.empty() || text.back() == ',') return std::nullopt;
  return curve;
}

std::string to_string(const FanCurve& curve) {
  std::string out;
  for (const auto& [c, percent] : curve)
    out += (out.empty() ? "" : ",") + std::to_string(c) + ":" + std::to_string(percent);
  return out;
}

std::optional<Lights> parse_lights(const std::string& text) {
  std::istringstream parts(text);
  std::string on, level, left, right, extra;
  std::getline(parts, on, ':');
  std::getline(parts, level, ':');
  std::getline(parts, left, ':');
  std::getline(parts, right, ':');
  auto color = [](const std::string& hex) -> std::optional<int> {
    if (hex.size() != 6 || hex.find_first_not_of("0123456789abcdefABCDEF") != std::string::npos) return std::nullopt;
    return static_cast<int>(std::strtol(hex.c_str(), nullptr, 16));
  };
  const auto percent = to_int(level), l = color(left), r = color(right);
  if ((on != "0" && on != "1") || !percent || *percent < 1 || *percent > 100 || !l || !r || std::getline(parts, extra))
    return std::nullopt;
  return Lights{on == "1", *percent, *l, *r};
}

std::string to_string(const Lights& lights) {
  char out[32];
  std::snprintf(out, sizeof out, "%d:%d:%06X:%06X", lights.on ? 1 : 0, lights.level, lights.left, lights.right);
  return out;
}

std::string Settings::serialize() const {
  return "mode=" + to_string(mode) + " hz=" + std::to_string(refresh_hz) +
         " locked=" + (policy.ultra_locked ? "1" : "0") +
         (fan.empty() ? "" : " fan=" + to_string(fan)) +
         (lights ? " light=" + to_string(*lights) : "") + "\n";
}

Settings Settings::parse(const std::string& text) {
  Settings s;
  std::istringstream words(text);
  std::optional<ProfileId> mode;
  std::optional<int> hz;
  for (std::string w; words >> w;) {
    if (w.rfind("mode=", 0) == 0) mode = parse_profile(w.substr(5));
    if (w.rfind("hz=", 0) == 0) hz = to_int(w.substr(3));
    if (w.rfind("fan=", 0) == 0) s.fan = parse_fan_curve(w.substr(4)).value_or(FanCurve{});
    if (w.rfind("light=", 0) == 0) s.lights = parse_lights(w.substr(6));
    if (w == "locked=1") s.policy.ultra_locked = true;
  }
  if (mode && *mode != ProfileId::Ultra && hz && offers(*mode, *hz)) {
    s.mode = *mode;
    s.refresh_hz = *hz;
  }
  return s;
}

Daemon::Daemon(PortalBackend& backend, AuditLog& audit, Settings settings)
    : backend_(backend), audit_(audit), supervisor_(backend, audit, settings.policy), settings_(settings) {
  backend_.set_fan_curve(settings_.fan);
}

Settings Daemon::settings() const {
  Settings s = settings_;
  s.policy = supervisor_.state();
  return s;
}

/** The kernel starts with the lights off: once, what was chosen comes back. */
void Daemon::restore_lights() {
  if (lights_restored_) return;
  lights_restored_ = !settings_.lights || !backend_.lights() || backend_.set_lights(*settings_.lights);
}

/** What the hardware says: a colour chosen in Android's own settings counts too. */
std::string Daemon::lights() {
  auto now = backend_.lights();
  if (!now) return error("este aparelho não tem luzes nos analógicos");
  if (!now->on && settings_.lights) now->level = settings_.lights->level;
  settings_.lights = now;
  const std::string text = to_string(*now);
  return "{\"ok\":true,\"light\":\"" + text + "\"}";
}

void Daemon::sense(double now) {
  sensors_ = backend_.sense();
  // Questions from the launcher must not count as extra seconds.
  if (heat_at_ < 0 || now - heat_at_ >= 0.9) {
    heat_.update(sensors_.cpu_c, sensors_.gpu_c);
    heat_at_ = now;
  }
  if (!sensors_.thermal_ok) return;
  if (sensed_at_ < 0) {
    temp_c_ = sensors_.hottest_c;
  } else {
    const double weight = 1 - std::exp(-std::max(0.0, now - sensed_at_) / kSmoothingSeconds);
    temp_c_ += weight * (sensors_.hottest_c - temp_c_);
  }
  sensed_at_ = now;
}

PolicyInput Daemon::input(double now) const {
  PolicyInput in;
  in.requested = session_ ? session_->mode : settings_.mode;
  in.refresh_hz = session_ ? session_->refresh_hz : settings_.refresh_hz;
  in.opt_in = session_ && session_->confirmed;
  in.minutes_running = session_ ? std::max(0.0, (now - session_->started) / 60) : 0;
  in.sensor_ok = !heat_.blind() && sensors_.battery_ok;
  in.temp_c = temp_c_;
  in.cpu_plan = session_ ? session_->cpu : CpuPlan::Normal;
  in.cpu_step = heat_.cpu_step();
  in.gpu_hot = heat_.gpu_hot();
  in.gpu_top_mhz = backend_.gpu_top();
  in.battery_percent = sensors_.battery_percent;
  in.battery_temp_c = sensors_.battery_temp_c;
  in.charging = sensors_.charging;
  return in;
}

bool Daemon::keep_floors(const Floors& wanted, std::int64_t epoch) {
  const bool ok = backend_.set_floors(wanted);
  if (wanted == floors_) return ok;
  auto text = [](const Floors& f) {
    return "gpu=" + std::to_string(f.gpu_mhz) + " cpu=" + std::to_string(f.cpu_performance_khz) +
           " ram=" + std::to_string(f.ram_khz) + " boost=" + (f.boost ? "1" : "0");
  };
  audit_.append(epoch, kSupervisorPackage, kRootUid, "performance_floor_set", session_ ? session_->id : "",
                text(floors_), text(wanted), ok ? "ok" : "error", "pisos do modo e do jogo");
  floors_ = wanted;
  return ok;
}

bool Daemon::apply(double now, std::int64_t epoch, int uid, bool from_launcher) {
  SupervisorRequest req;
  req.policy = input(now);
  req.package = from_launcher ? kLauncherPackage : kSupervisorPackage;
  req.uid = from_launcher ? uid : kRootUid;
  if (from_launcher) req.package_uid = uid;  // already compared in handle()
  req.game_id = session_ ? session_->id : "";
  // Being on a device means the gate was already passed: the ROM only builds,
  // and the package only installs, after whoever does it confirms the backup and
  // the AYN restore package (rom/valhalla.mk, rom/package/instalar.sh).
  req.backup_verified = req.stock_confirmed = true;
  req.simulation = false;
  req.timestamp_epoch = epoch;

  // Never a floor above a ceiling on the way: the floors go down first, up last.
  const bool playing = session_ && backend_.screen_on();
  const Floors next = floors_for(PolicyEngine::decide(req.policy, supervisor_.state()), req.policy, playing);
  Floors less = next;
  less.gpu_mhz = std::min(less.gpu_mhz, floors_.gpu_mhz);
  less.cpu_performance_khz = std::min(less.cpu_performance_khz, floors_.cpu_performance_khz);
  less.ram_khz = std::min(less.ram_khz, floors_.ram_khz);
  less.boost = less.boost && floors_.boost;
  keep_floors(less, epoch);

  const SupervisorResult result = supervisor_.apply(req);
  requested_ = result.decision.requested;
  verified_ = result.applied;
  cooler_since_ = -1;
  if (result.applied) {
    plan_ = result.decision;
    note_ = explain(result.decision);
    if (!keep_floors(next, epoch)) note_ = "o kernel recusou um dos pisos de velocidade";
  } else {
    plan_.reset();
    note_ = result.summary;
    for (const auto& w : result.writes)
      if (!w.ok) {
        note_ = to_string(w.node) + ": " + w.message;
        break;
      }
    retry_at_ = now + kRetryAfterSeconds;
  }
  return result.applied;
}

void Daemon::tick(double now, std::int64_t epoch) {
  restore_lights();
  if (!backend_.discover()) return;
  // A previous run may have ended with the panel off. And without a TV nobody
  // could see how to turn it back on.
  if (!panel_checked_) {
    panel_checked_ = true;
    backend_.panel_light(true);
  }
  if (panel_off_ && !backend_.tv_connected()) panel_off_ = !backend_.panel_light(true);
  sense(now);
  if (!plan_) {
    if (now >= retry_at_) apply(now, epoch, kRootUid, false);
    else backend_.cool(&sensors_, in_session());
    return;
  }
  const PolicyInput in = input(now);
  const PolicyDecision next = PolicyEngine::decide(in, supervisor_.state());
  const PolicyState state = PolicyEngine::next_state(supervisor_.state(), in, next);
  const bool state_moved = state.ultra_locked != supervisor_.state().ultra_locked;
  // The fan speeds up at once and slows down only after a while.
  if (next.fan_percent >= plan_->fan_percent) cooler_since_ = -1;
  else if (cooler_since_ < 0) cooler_since_ = now;
  const bool fan_moved =
      next.fan_percent > plan_->fan_percent ||
      (cooler_since_ >= 0 && now - cooler_since_ >= kFanDownAfterSeconds);

  if (!same_ceilings(next, *plan_) || state_moved || fan_moved) {
    apply(now, epoch, kRootUid, false);
  } else {
    // Use this tick's raw CPU/GPU sample before any clock readback retries.
    const bool cooled = backend_.cool(&sensors_, in_session());
    verified_ = backend_.reassert() && cooled;
    note_ = explain(next);
    if (!keep_floors(floors_for(next, in, session_ && backend_.screen_on()), epoch)) note_ = "o kernel recusou um dos pisos de velocidade";
  }
}

void Daemon::shutdown(double now, std::int64_t epoch) {
  if (!backend_.ready()) return;
  backend_.panel_light(true);
  panel_off_ = false;
  session_.reset();
  settings_.mode = PolicyEngine::safe_profile(settings_.mode);
  settings_.refresh_hz = PolicyEngine::profile(settings_.mode).default_refresh_hz;
  sense(now);
  apply(now, epoch, kRootUid, false);
}

std::string Daemon::handle(const std::string& line, int uid, std::optional<int> launcher_uid,
                           double now, std::int64_t epoch) {
  if (!launcher_uid || uid != *launcher_uid) return error("pedido recusado: não veio do launcher");
  std::istringstream words(line);
  std::string verb;
  words >> verb;
  const auto args = parse_args(words);
  if (!args) return error("pedido inválido");
  auto arg = [&args](const char* key) {
    auto it = args->find(key);
    return it == args->end() ? std::string() : it->second;
  };

  if (verb == "status" && args->empty()) {
    if (backend_.ready()) sense(now);
    return status();
  }
  if (verb == "meters" && args->empty()) return backend_.discover() ? meters() : error(backend_.problem());
  if (verb == "screen" && args->size() == 1) {
    const std::string want = arg("panel");
    if (want != "on" && want != "off") return error("pedido inválido");
    if (!backend_.discover()) return error(backend_.problem());
    if (want == "off" && !backend_.tv_connected()) return error("nenhuma TV conectada");
    if (!backend_.panel_light(want == "on")) return error("a tela não respondeu");
    panel_off_ = want == "off";
    return meters();
  }
  if (verb == "light" && args->size() <= 1) {
    restore_lights();
    if (args->empty()) return lights();
    const auto wanted = parse_lights(arg("set"));
    if (!wanted) return error("luz inválida");
    if (!backend_.lights()) return lights();
    if (!backend_.set_lights(*wanted)) return error("as luzes não responderam");
    settings_.lights = wanted;
    return lights();
  }
  if (verb == "fan" && args->size() == 1 && args->count("curve")) {
    const auto curve = arg("curve") == "auto" ? std::optional<FanCurve>(FanCurve{}) : parse_fan_curve(arg("curve"));
    if (!curve) return error("curva de ventoinha inválida");
    if (!backend_.discover()) return error(backend_.problem());
    settings_.fan = *curve;
    backend_.set_fan_curve(*curve);
    sense(now);
    verified_ = backend_.cool() && verified_;
    return status();
  }
  if (verb != "global" && verb != "session" && verb != "end") return error("pedido inválido");
  if (!backend_.discover()) return error(backend_.problem());
  sense(now);

  if (verb == "end") {
    if (!args->empty()) return error("pedido inválido");
    if (!session_) return status();
    session_.reset();
    apply(now, epoch, uid, true);
    return status();
  }

  const auto mode = parse_profile(arg("mode"));
  const auto hz = to_int(arg("hz"));
  if (!mode || !hz) return error("modo ou taxa inválidos");
  if (!offers(*mode, *hz)) return error(arg("hz") + " Hz não existe neste modo");

  if (verb == "global") {
    if (args->size() != 2) return error("pedido inválido");
    if (*mode == ProfileId::Ultra) return error("Ultra só pode ser usado por jogo");
    settings_.mode = *mode;
    settings_.refresh_hz = *hz;
    // A running game keeps its own mode; this one waits for the end of it.
    if (!session_) apply(now, epoch, uid, true);
    return status();
  }

  if (!valid_id(arg("id"))) return error("jogo inválido");
  const ProfileId asked = *mode;
  const auto cpu = args->count("cpu") ? parse_cpu_plan(arg("cpu")) : std::optional<CpuPlan>(CpuPlan::Normal);
  if (!cpu) return error("plano de processador inválido");
  session_ = Session{arg("id"), asked, *hz, arg("confirm") == "1", now, *cpu};
  apply(now, epoch, uid, true);
  // Refused at the door: it must not slip in later, in the middle of the game.
  if (asked == ProfileId::Ultra && (!plan_ || plan_->effective != asked))
    session_->mode = ProfileId::Performance;
  requested_ = asked;
  return status();
}

std::string Daemon::explain(const PolicyDecision& d) const {
  if (d.action == PolicyAction::Fallback && sensors_.thermal_ok && !sensors_.battery_ok) return "bateria ilegível; modo seguro";
  return d.reasons == std::vector<std::string>{"dentro dos gates"} ? "" : join(d.reasons);
}

std::string Daemon::cooling() const {
  const bool cpu = heat_.cpu_step() > 0, gpu = heat_.gpu_hot();
  return cpu && gpu ? "processador e GPU" : cpu ? "processador" : gpu ? "GPU" : "";
}

std::string Daemon::error(const std::string& why) const {
  return "{\"ok\":false,\"error\":\"" + json_escape(why) + "\"}";
}

std::string Daemon::status() const {
  if (!backend_.ready()) return error(backend_.problem());
  auto text = [](const std::string& v) { return "\"" + json_escape(v) + "\""; };
  auto flag = [](bool v) { return std::string(v ? "true" : "false"); };
  const auto clocks = backend_.clocks();
  const ProfileId effective = plan_ ? plan_->effective : ProfileId::Balanced;
  std::ostringstream o;
  o << "{\"ok\":true"
    << ",\"global\":" << text(to_string(settings_.mode))
    << ",\"global_hz\":" << settings_.refresh_hz
    << ",\"session\":" << text(session_ ? session_->id : "")
    << ",\"requested\":" << text(to_string(requested_))
    << ",\"effective\":" << text(to_string(effective))
    << ",\"refresh_hz\":" << (plan_ ? plan_->refresh_hz : 60)
    << ",\"verified\":" << flag(plan_ && verified_ && clocks.within_limits)
    << ",\"limited\":" << flag(clocks.limited || heat_.acting())
    << ",\"cooling\":" << text(cooling())
    << ",\"note\":" << text(note_)
    << ",\"cpu_now_mhz\":" << clocks.prime_now_mhz
    << ",\"gpu_now_mhz\":" << clocks.gpu_now_mhz
    << ",\"sensor_ok\":" << flag(sensors_.thermal_ok)
    << ",\"cpu_mhz\":" << clocks.prime_mhz
    << ",\"gpu_mhz\":" << clocks.gpu_mhz
    << ",\"fan_level\":" << backend_.fan_level()
    << ",\"fan_curve\":" << text(to_string(settings_.fan))
    << ",\"temp_c\":" << std::lround(temp_c_)
    << ",\"battery\":" << sensors_.battery_percent
    << ",\"charging\":" << flag(sensors_.charging)
    << ",\"ultra\":" << flag(backend_.gpu_supports(PolicyEngine::profile(ProfileId::Ultra).gpu_max_mhz))
    << "}";
  return o.str();
}

std::string Daemon::meters() const {
  const Meters m = backend_.meters();
  std::ostringstream o;
  o << "{\"ok\":true"
    << ",\"fps\":" << std::lround(m.fps * 10) / 10.0
    << ",\"cpu_mhz\":" << m.cpu_mhz
    << ",\"gpu_mhz\":" << m.gpu_mhz
    << ",\"gpu_busy\":" << m.gpu_busy
    << ",\"cpu_c\":" << std::lround(m.cpu_c)
    << ",\"gpu_c\":" << std::lround(m.gpu_c)
    << ",\"fan_level\":" << backend_.fan_level()
    << ",\"cooling\":\"" << cooling() << "\""
    << ",\"tv\":" << (backend_.tv_connected() ? "true" : "false")
    << ",\"panel\":" << (panel_off_ ? "false" : "true")
    << "}";
  return o.str();
}

}  // namespace valhalla
