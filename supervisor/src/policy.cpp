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
    case ProfileId::Overclock: return "overclock";
  }
  return "unknown";
}
std::string to_string(OcStageId id) {
  switch (id) {
    case OcStageId::Oc0Stock: return "oc0-stock";
    case OcStageId::Oc1: return "oc1";
    case OcStageId::Oc2: return "oc2";
    case OcStageId::Oc3: return "oc3";
    case OcStageId::Oc4Max: return "oc4-max";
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
  if (t == "overclock" || t == "oc") return ProfileId::Overclock;
  return std::nullopt;
}
std::optional<OcStageId> parse_oc_stage(const std::string& t) {
  if (t == "oc0-stock" || t == "oc0") return OcStageId::Oc0Stock;
  if (t == "oc1") return OcStageId::Oc1;
  if (t == "oc2") return OcStageId::Oc2;
  if (t == "oc3") return OcStageId::Oc3;
  if (t == "oc4-max" || t == "oc4") return OcStageId::Oc4Max;
  return std::nullopt;
}

const std::vector<Profile>& PolicyEngine::profiles() {
  static const std::vector<Profile> kProfiles = {
      {ProfileId::Eco, "Eco", 65, 60, 2080, 408, 60, {40,45,60},
       {{45,0},{55,25},{65,45},{75,70},{82,100}}, 5, false, false, 72, 78, 82},
      {ProfileId::Balanced, "Balanceado", 85, 85, 2720, 578, 60, {40,45,60,90},
       {{45,15},{55,35},{65,55},{75,80},{82,100}}, 10, false, false, 75, 80, 84},
      {ProfileId::Performance, "Performance", 100, 100, 3200, 680, 90, {45,60,90,120},
       {{45,30},{55,50},{65,70},{75,90},{82,100}}, 20, false, false, 78, 82, 86},
      {ProfileId::Overclock, "Overclock", 105, 105, 3360, 719, 90, {60,90,120},
       {{45,45},{55,65},{65,85},{75,100},{82,100}}, 40, true, true, 78, 82, 85},
  };
  return kProfiles;
}
const std::vector<OcStage>& PolicyEngine::oc_stages() {
  static const std::vector<OcStage> kStages = {
      {OcStageId::Oc0Stock, "Stock", 3200, 680, 10},
      {OcStageId::Oc1, "OC1", 3240, 692, 10},
      {OcStageId::Oc2, "OC2", 3280, 704, 10},
      {OcStageId::Oc3, "OC3", 3320, 712, 15},
      {OcStageId::Oc4Max, "OC4 maximo candidato", 3360, 719, 30},
  };
  return kStages;
}
const Profile& PolicyEngine::profile(ProfileId id) {
  for (const auto& p : profiles()) if (p.id == id) return p;
  throw std::invalid_argument("perfil desconhecido");
}
const OcStage& PolicyEngine::oc_stage(OcStageId id) {
  for (const auto& s : oc_stages()) if (s.id == id) return s;
  throw std::invalid_argument("estagio OC desconhecido");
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
                      OcStageId stage, std::vector<std::string> reasons,
                      std::optional<int> fan_override = std::nullopt) {
  const Profile& eff = PolicyEngine::profile(effective);
  PolicyDecision d;
  d.requested = in.requested;
  d.effective = effective;
  d.action = action;
  d.requested_stage = in.stage;
  d.effective_stage = stage;
  if (effective == ProfileId::Overclock) {
    const OcStage& s = PolicyEngine::oc_stage(stage);
    d.cpu_prime_mhz = s.cpu_prime_mhz;
    d.gpu_mhz = s.gpu_mhz;
  } else {
    d.cpu_prime_mhz = eff.cpu_prime_cap_mhz;
    d.gpu_mhz = eff.gpu_cap_mhz;
  }
  d.fan_percent = fan_override.value_or(PolicyEngine::fan_percent_for(eff, in.temp_c));
  d.refresh_hz = eff.default_refresh_hz;
  if (in.refresh_hz.has_value()) {
    if (std::find(eff.refresh_hz_options.begin(), eff.refresh_hz_options.end(),
                  *in.refresh_hz) != eff.refresh_hz_options.end()) {
      d.refresh_hz = *in.refresh_hz;
    } else {
      reasons.push_back("refresh " + std::to_string(*in.refresh_hz) +
                        " Hz fora das opcoes do perfil; usando padrao " +
                        std::to_string(eff.default_refresh_hz) + " Hz");
      if (d.action == PolicyAction::Allow) d.action = PolicyAction::Downgrade;
    }
  }
  d.overvolt_allowed = false;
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
    return finish(in, safe, PolicyAction::Fallback, OcStageId::Oc0Stock,
                  {"sensor termico invalido/ausente; fallback " + safe_label +
                   ", fan segura"}, 100);

  // Thermal abort beats everything else.
  if (in.temp_c >= req.thermal_abort_c)
    return finish(in, safe, PolicyAction::ThermalAbort, OcStageId::Oc0Stock,
                  {num(in.temp_c) + "C >= abort " + num(req.thermal_abort_c) + "C; " +
                   safe_label + " + fan 100% ate <= " + num(kCooldownUntilC) + "C"}, 100);
  const bool cooled = in.temp_c <= kCooldownUntilC;
  if (state.abort_hold && !cooled)
    return finish(in, safe, PolicyAction::ThermalAbort, OcStageId::Oc0Stock,
                  {"resfriando apos abort: " + num(in.temp_c) + "C; " + safe_label +
                   " + fan 100% ate <= " + num(kCooldownUntilC) + "C"}, 100);

  if (in.requested == ProfileId::Overclock) {
    auto blocked_or_rollback = [&](std::string reason) {
      return finish(in, ProfileId::Performance,
                    runtime ? PolicyAction::Rollback : PolicyAction::Blocked,
                    OcStageId::Oc0Stock, {std::move(reason)});
    };
    if (!in.opt_in)
      return finish(in, ProfileId::Performance, PolicyAction::Blocked, OcStageId::Oc0Stock,
                    {"overclock exige opt-in explicito por jogo"});
    if (static_cast<int>(in.stage) > static_cast<int>(state.validated_stage) + 1)
      return finish(in, ProfileId::Performance, PolicyAction::Blocked, OcStageId::Oc0Stock,
                    {to_string(in.stage) + " exige validacao sustentada do estagio anterior; "
                     "validado ate " + to_string(state.validated_stage)});
    if (!in.charging)
      return blocked_or_rollback(runtime
          ? "carregador desconectado; rollback imediato para Performance stock 3200/680 MHz"
          : "overclock exige carregador conectado");
    if (in.battery_percent < kOcMinBatteryPercent)
      return blocked_or_rollback("bateria " + std::to_string(in.battery_percent) +
                                 "% < minimo 40% para overclock");
    if (in.battery_temp_c && *in.battery_temp_c > kOcMaxBatteryTempC)
      return blocked_or_rollback("temperatura de bateria " + num(*in.battery_temp_c) +
                                 "C > gate candidato 45C");
    if (state.oc_cooldown && !cooled)
      return blocked_or_rollback("resfriando apos rollback: overclock so volta com <= " +
                                 num(kCooldownUntilC) + "C");
    if (!runtime && in.temp_c > kOcMaxStartTempC)
      return finish(in, ProfileId::Performance, PolicyAction::Blocked, OcStageId::Oc0Stock,
                    {"inicio OC exige <= 70C apos pre-resfriamento fan 100% por 60s"});
    if (in.temp_c >= req.thermal_hard_c)  // 82C runtime
      return finish(in, ProfileId::Performance, PolicyAction::Rollback, OcStageId::Oc0Stock,
                    {num(in.temp_c) + "C >= limite duro 82C; rollback Performance stock 3200/680 MHz"});
    // A stage lost to heat stays lost for the rest of the session.
    OcStageId stage = in.stage;
    if (runtime && state.session_ceiling) stage = std::min(stage, *state.session_ceiling);
    if (in.temp_c >= req.thermal_soft_c) {  // 78C runtime: descend one stage
      int idx = static_cast<int>(stage);
      if (idx > 0) {
        auto lower = static_cast<OcStageId>(idx - 1);
        return finish(in, ProfileId::Overclock, PolicyAction::Downgrade, lower,
                      {num(in.temp_c) + "C >= limite suave 78C; descer para " + to_string(lower)});
      }
      return finish(in, ProfileId::Performance, PolicyAction::Rollback, OcStageId::Oc0Stock,
                    {num(in.temp_c) + "C >= limite suave 78C ja em oc0-stock; rollback Performance"});
    }
    if (stage != in.stage)
      return finish(in, ProfileId::Overclock, PolicyAction::Downgrade, stage,
                    {"estagio limitado a " + to_string(stage) + " nesta sessao"});
    return finish(in, ProfileId::Overclock, PolicyAction::Allow, stage, {});
  }

  // Non-OC profiles: soft/hard are monitor/reduce signals (fan curve does
  // the work); abort above already cut to Balanced.
  std::vector<std::string> reasons;
  PolicyAction action = PolicyAction::Allow;
  if (in.temp_c >= req.thermal_hard_c) {
    reasons.push_back(num(in.temp_c) + "C >= limite duro " + num(req.thermal_hard_c) +
                      "C; fan maxima da curva, monitorar");
    action = PolicyAction::Downgrade;
  } else if (in.temp_c >= req.thermal_soft_c) {
    reasons.push_back(num(in.temp_c) + "C >= limite suave " + num(req.thermal_soft_c) +
                      "C; monitorar/reduzir");
  }
  if (in.battery_percent < req.min_battery_percent) {
    ProfileId lower = by_order(order(in.requested) - 1);
    reasons.push_back("bateria " + std::to_string(in.battery_percent) + "% < minimo " +
                      std::to_string(req.min_battery_percent) + "% do perfil");
    return finish(in, lower, PolicyAction::BatteryDowngrade, OcStageId::Oc0Stock, reasons);
  }
  return finish(in, in.requested, action, OcStageId::Oc0Stock, reasons);
}

PolicyState PolicyEngine::next_state(const PolicyState& state, const PolicyInput& in,
                                     const PolicyDecision& d) {
  PolicyState next = state;
  if (in.sensor_ok && in.temp_c <= kCooldownUntilC)
    next.oc_cooldown = next.abort_hold = false;

  if (d.effective == ProfileId::Overclock) {
    if (in.minutes_running <= 0) next.session_ceiling.reset();  // accepted new session
    if (d.effective_stage < in.stage) next.session_ceiling = d.effective_stage;
  }
  if (d.action == PolicyAction::ThermalAbort) next.abort_hold = true;
  if (d.action == PolicyAction::ThermalAbort || d.action == PolicyAction::Rollback ||
      d.action == PolicyAction::Fallback) {
    // Ends the OC session: cool down, then go through the entry gates again.
    next.oc_cooldown = true;
    next.session_ceiling = OcStageId::Oc0Stock;
  }
  return next;
}

}  // namespace valhalla
