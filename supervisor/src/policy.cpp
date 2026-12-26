#include "valhalla/policy.hpp"

#include <algorithm>
#include <cmath>
#include <stdexcept>

namespace valhalla {

std::string to_string(ProfileId id) {
  switch (id) {
    case ProfileId::Eco: return "eco";
    case ProfileId::Balanced: return "balanced";
    case ProfileId::Performance: return "performance";
    case ProfileId::Ultra: return "ultra";
  }
  return "unknown";
}
std::string to_string(PolicyAction a) {
  switch (a) {
    case PolicyAction::Allow: return "allow";
    case PolicyAction::Downgrade: return "downgrade";
    case PolicyAction::Blocked: return "blocked";
    case PolicyAction::Rollback: return "rollback";
    case PolicyAction::Fallback: return "fallback";
    case PolicyAction::ThermalAbort: return "thermal_abort";
    case PolicyAction::BatteryDowngrade: return "battery_downgrade";
  }
  return "unknown";
}
std::optional<ProfileId> parse_profile(const std::string& t) {
  if (t == "eco") return ProfileId::Eco;
  if (t == "balanced" || t == "balanceado") return ProfileId::Balanced;
  if (t == "performance") return ProfileId::Performance;
  if (t == "ultra") return ProfileId::Ultra;
  return std::nullopt;
}
const std::vector<Profile>& PolicyEngine::profiles() {
  static const std::vector<Profile> kProfiles = {
      {ProfileId::Eco, "Econômico", 1977600, 1651200, 401, 60, {60},
       {{45,0},{55,25},{65,45},{75,70},{82,100}}, 5, false, false, 72, 78, 82},
      {ProfileId::Balanced, "Balanceado", 2726400, 2323200, 550, 60, {60,90,120},
       {{45,15},{55,35},{65,55},{75,80},{82,100}}, 10, false, false, 75, 80, 84},
      {ProfileId::Performance, "Performance", 3187200, 2803200, 680, 120, {60,90,120,144,165},
       {{45,30},{55,50},{65,70},{75,90},{82,100}}, 20, false, false, 78, 82, 86},
      {ProfileId::Ultra, "Ultra Performance", 3187200, 2803200, 719, 120, {60,90,120,144,165},
       {{45,45},{55,65},{65,85},{75,100},{82,100}}, 40, false, true, 78, 82, 85},
  };
  return kProfiles;
}
const Profile& PolicyEngine::profile(ProfileId id) {
  for (const auto& p : profiles()) if (p.id == id) return p;
  throw std::invalid_argument("perfil desconhecido");
}
int PolicyEngine::fan_percent_for(const Profile& p, double temp_c) {
  int fan = p.fan_curve.empty() ? 100 : p.fan_curve.front().second;
  for (const auto& [t, pct] : p.fan_curve) if (temp_c >= t) fan = pct;
  return std::clamp(fan, 0, 100);
}

namespace {
int order(ProfileId id) { return static_cast<int>(id); }
ProfileId by_order(int i) { return static_cast<ProfileId>(std::clamp(i, 0, 3)); }
std::string num(double v) {
  long long r = std::llround(v);
  return std::to_string(r);
}
PolicyDecision finish(const PolicyInput& in, ProfileId effective, PolicyAction action,
                      std::vector<std::string> reasons,
                      std::optional<int> fan_override = std::nullopt) {
  const Profile& eff = PolicyEngine::profile(effective);
  PolicyDecision d;
  d.requested = in.requested;
  d.effective = effective;
  d.action = action;
  d.cpu_prime_khz = eff.cpu_prime_max_khz;
  d.cpu_performance_khz = eff.cpu_performance_max_khz;
  d.gpu_mhz = eff.gpu_max_mhz;
  d.fan_percent = fan_override.value_or(PolicyEngine::fan_percent_for(eff, in.temp_c));
  d.refresh_hz = eff.default_refresh_hz;
  if (in.refresh_hz.has_value()) {
    if (std::find(eff.refresh_hz_options.begin(), eff.refresh_hz_options.end(),
                  *in.refresh_hz) != eff.refresh_hz_options.end()) {
      d.refresh_hz = *in.refresh_hz;
    } else {
      reasons.push_back("refresh " + std::to_string(*in.refresh_hz) +
                        " Hz fora das opções do modo; usando " +
                        std::to_string(eff.default_refresh_hz) + " Hz");
      if (d.action == PolicyAction::Allow) d.action = PolicyAction::Downgrade;
    }
  }
  d.reasons = reasons.empty() ? std::vector<std::string>{"dentro dos gates"} : reasons;
  return d;
}
}  // namespace

ProfileId PolicyEngine::safe_profile(ProfileId id) {
  return by_order(std::min(order(id), order(ProfileId::Balanced)));
}

PolicyDecision PolicyEngine::decide(const PolicyInput& in, const PolicyState& state) {
  if (in.battery_percent < 0 || in.battery_percent > 100)
    throw std::invalid_argument("battery_percent fora de 0..100");
  if (!std::isfinite(in.temp_c) || in.temp_c < -20 || in.temp_c > 120)
    throw std::invalid_argument("temp_c fora de -20..120");
  if (in.battery_temp_c && (!std::isfinite(*in.battery_temp_c) ||
      *in.battery_temp_c < -20 || *in.battery_temp_c > 80))
    throw std::invalid_argument("battery_temp_c fora de -20..80");
  if (!std::isfinite(in.minutes_running) || in.minutes_running < 0)
    throw std::invalid_argument("minutes_running negativo");
  const Profile& req = profile(in.requested);
  const bool runtime = in.minutes_running > 0;

  const ProfileId safe = safe_profile(in.requested);
  const std::string safe_label = profile(safe).label;

  // Watchdog: invalid/absent sensor => Balanced stock (or lower), safe fan.
  if (!in.sensor_ok)
    return finish(in, safe, PolicyAction::Fallback,
                  {"sensor de temperatura sem leitura; " + safe_label +
                   " com ventoinha no máximo"}, 100);

  // Thermal abort beats everything else.
  if (in.temp_c >= req.thermal_abort_c)
    return finish(in, safe, PolicyAction::ThermalAbort,
                  {num(in.temp_c) + "C >= limite de segurança " + num(req.thermal_abort_c) + "C; " +
                   safe_label + " com ventoinha no máximo até " + num(kCooldownUntilC) + "C"}, 100);
  const bool cooled = in.temp_c <= kCooldownUntilC;
  if (state.abort_hold && !cooled)
    return finish(in, safe, PolicyAction::ThermalAbort,
                  {"resfriando: " + num(in.temp_c) + "C; " + safe_label +
                   " com ventoinha no máximo até " + num(kCooldownUntilC) + "C"}, 100);

  if (in.requested == ProfileId::Ultra) {
    auto leave = [&](std::string reason) {
      return finish(in, ProfileId::Performance,
                    runtime ? PolicyAction::Rollback : PolicyAction::Blocked, {std::move(reason)});
    };
    if (!in.opt_in)
      return finish(in, ProfileId::Performance, PolicyAction::Blocked,
                    {"Ultra precisa ser confirmado para este jogo"});
    if (req.requires_charging && !in.charging) return leave("Ultra exige carregador conectado");
    if (in.battery_percent < req.min_battery_percent)
      return leave("bateria " + std::to_string(in.battery_percent) + "% abaixo do mínimo de " +
                   std::to_string(req.min_battery_percent) + "% para Ultra");
    if (in.battery_temp_c && *in.battery_temp_c > kUltraMaxBatteryTempC)
      return leave("bateria a " + num(*in.battery_temp_c) +
                   "C acima de " + num(kUltraMaxBatteryTempC) + "C");
    if (state.ultra_locked && (runtime || !cooled))
      return leave("Ultra só volta ao abrir o jogo de novo com até " + num(kCooldownUntilC) + "C");
    if (!runtime && in.temp_c > kUltraMaxStartTempC)
      return leave("Ultra só inicia com até " + num(kUltraMaxStartTempC) + "C");
    if (in.temp_c >= req.thermal_soft_c)
      return leave(num(in.temp_c) + "C >= " + num(req.thermal_soft_c) +
                   "C; GPU volta aos 680 MHz");
    return finish(in, ProfileId::Ultra, PolicyAction::Allow, {});
  }

  // Other profiles: soft/hard are monitor/reduce signals (fan curve does
  // the work); abort above already cut to Balanced.
  std::vector<std::string> reasons;
  PolicyAction action = PolicyAction::Allow;
  if (in.temp_c >= req.thermal_hard_c) {
    reasons.push_back(num(in.temp_c) + "C >= limite duro " + num(req.thermal_hard_c) +
                      "C; ventoinha no máximo");
    action = PolicyAction::Downgrade;
  } else if (in.temp_c >= req.thermal_soft_c) {
    reasons.push_back(num(in.temp_c) + "C >= limite suave " + num(req.thermal_soft_c) +
                      "C; quente, mas dentro do limite");
  }
  if (in.battery_percent < req.min_battery_percent) {
    ProfileId lower = by_order(order(in.requested) - 1);
    reasons.push_back("bateria " + std::to_string(in.battery_percent) + "% abaixo do mínimo de " +
                      std::to_string(req.min_battery_percent) + "% do perfil");
    return finish(in, lower, PolicyAction::BatteryDowngrade, reasons);
  }
  return finish(in, in.requested, action, reasons);
}

PolicyState PolicyEngine::next_state(const PolicyState& state, const PolicyInput& in,
                                     const PolicyDecision& d) {
  PolicyState next = state;
  if (in.sensor_ok && in.temp_c <= kCooldownUntilC) {
    next.abort_hold = false;
    if (in.minutes_running <= 0) next.ultra_locked = false;
  }

  if (d.action == PolicyAction::ThermalAbort) next.abort_hold = true;
  if (d.action == PolicyAction::ThermalAbort || d.action == PolicyAction::Rollback ||
      d.action == PolicyAction::Fallback)
    next.ultra_locked = true;
  return next;
}

}  // namespace valhalla
