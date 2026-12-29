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
std::optional<CpuPlan> parse_cpu_plan(const std::string& digit) {
  if (digit.size() != 1 || digit[0] < '0' || digit[0] > '4') return std::nullopt;
  return static_cast<CpuPlan>(digit[0] - '0');
}

void HeatGuard::update(double cpu_c, double gpu_c) {
  near_ = cpu_c >= kCpuHotC - kCoolerByC || gpu_c >= kGpuHotC - kCoolerByC;
  // No reading is not a cool reading: the step stays, and later goes all the way.
  if (cpu_c <= 0) {
    cpu_cool_ = 0;
    if (cpu_missing_ < kBlindReadings && ++cpu_missing_ == kBlindReadings) cpu_step_ = 2;
  } else {
    cpu_missing_ = 0;
    if (cpu_c >= kCpuHotterC && cpu_step_ > 0) {
      cpu_step_ = 2;
      cpu_cool_ = 0;
    } else if (cpu_c >= kCpuHotC) {
      cpu_step_ = std::max(cpu_step_, 1);
      cpu_cool_ = 0;
    } else if (cpu_c > kCpuHotC - kCoolerByC) {
      cpu_cool_ = 0;
    } else if (cpu_step_ > 0 && ++cpu_cool_ >= kCoolReadings) {
      --cpu_step_;
      cpu_cool_ = 0;
    }
  }
  if (gpu_c <= 0) {
    gpu_cool_ = 0;
    if (gpu_missing_ < kBlindReadings && ++gpu_missing_ == kBlindReadings) gpu_hot_ = true;
  } else {
    gpu_missing_ = 0;
    if (gpu_c >= kGpuHotC) {
      gpu_hot_ = true;
      gpu_cool_ = 0;
    } else if (gpu_c > kGpuHotC - kCoolerByC) {
      gpu_cool_ = 0;
    } else if (gpu_hot_ && ++gpu_cool_ >= kCoolReadings) {
      gpu_hot_ = false;
      gpu_cool_ = 0;
    }
  }
}

const std::vector<Profile>& PolicyEngine::profiles() {
  static const std::vector<Profile> kProfiles = {
      {ProfileId::Eco, "Econômico", 1977600, 1651200, 1344000, 401, 60, {60},
       {{45,0},{55,25},{65,45},{75,70},{82,100}}, 5, false, false},
      {ProfileId::Balanced, "Balanceado", 2726400, 2323200, 1785600, 550, 60, {60,90,120},
       {{45,15},{55,35},{65,55},{75,80},{82,100}}, 10, false, false},
      {ProfileId::Performance, "Performance", 3187200, 2803200, 2016000, 680, 120, {60,90,120},
       {{45,30},{55,50},{65,70},{75,90},{82,100}}, 20, false, false},
      {ProfileId::Ultra, "Ultra Performance", 3187200, 2803200, 2016000, 692, 120, {60,90,120},
       {{45,45},{55,65},{65,85},{75,100},{82,100}}, 20, false, true},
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
struct Ceilings { int prime, performance, efficiency; };
Ceilings of(ProfileId id) {
  const Profile& p = PolicyEngine::profile(id);
  return {p.cpu_prime_max_khz, p.cpu_performance_max_khz, p.cpu_efficiency_max_khz};
}
Ceilings lower(Ceilings a, Ceilings b) {
  return {std::min(a.prime, b.prime), std::min(a.performance, b.performance), std::min(a.efficiency, b.efficiency)};
}
constexpr Ceilings kBoosted{2841600, 2457600, 2016000};
// For whoever already uses Balanced's ceilings when the heat comes.
constexpr Ceilings kHalfStep{2342400, 2054400, 1555200};

Ceilings cpu_ceilings(const PolicyInput& in, ProfileId effective) {
  Ceilings c = of(effective);
  if (effective == ProfileId::Ultra) {
    if (in.cpu_plan == CpuPlan::Boost) c = lower(c, kBoosted);
    if (in.cpu_plan == CpuPlan::Saver) c = lower(c, of(ProfileId::Balanced));
    if (in.cpu_plan == CpuPlan::Lowest) c = lower(c, of(ProfileId::Eco));
  }
  if (in.cpu_step >= 2) return lower(c, of(ProfileId::Eco));
  if (in.cpu_step == 1)
    return lower(c, c.performance > of(ProfileId::Balanced).performance ? of(ProfileId::Balanced) : kHalfStep);
  return c;
}

PolicyDecision finish(const PolicyInput& in, ProfileId effective, PolicyAction action,
                      std::vector<std::string> reasons,
                      std::optional<int> fan_override = std::nullopt) {
  const Profile& eff = PolicyEngine::profile(effective);
  PolicyDecision d;
  d.requested = in.requested;
  d.effective = effective;
  d.action = action;
  const Ceilings cpu = cpu_ceilings(in, effective);
  d.cpu_prime_khz = cpu.prime;
  d.cpu_performance_khz = cpu.performance;
  d.cpu_efficiency_khz = cpu.efficiency;
  d.gpu_mhz = eff.gpu_max_mhz;
  if (in.gpu_hot) d.gpu_mhz = std::min(d.gpu_mhz, PolicyEngine::profile(ProfileId::Balanced).gpu_max_mhz);
  if (in.gpu_top_mhz > 0) d.gpu_mhz = std::min(d.gpu_mhz, in.gpu_top_mhz);
  if (in.cpu_step > 0) reasons.push_back("esfriando o processador (degrau " + std::to_string(in.cpu_step) + ")");
  if (in.gpu_hot) reasons.push_back("esfriando a GPU");
  if (in.cpu_step > 0 || in.gpu_hot) fan_override = 100;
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
  if (in.cpu_step < 0 || in.cpu_step > 2) throw std::invalid_argument("cpu_step fora de 0..2");
  const Profile& req = profile(in.requested);
  const bool runtime = in.minutes_running > 0;

  const ProfileId safe = safe_profile(in.requested);
  const std::string safe_label = profile(safe).label;

  // Watchdog: invalid/absent sensor => Balanced stock (or lower), safe fan.
  if (!in.sensor_ok)
    return finish(in, safe, PolicyAction::Fallback,
                  {"sensor de temperatura sem leitura; " + safe_label +
                   " com ventoinha no máximo"}, 100);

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
    if (state.ultra_locked && runtime) return leave("Ultra só volta ao abrir o jogo de novo");
    return finish(in, ProfileId::Ultra, PolicyAction::Allow, {});
  }

  if (in.battery_percent < req.min_battery_percent) {
    return finish(in, by_order(order(in.requested) - 1), PolicyAction::BatteryDowngrade,
                  {"bateria " + std::to_string(in.battery_percent) + "% abaixo do mínimo de " +
                   std::to_string(req.min_battery_percent) + "% do perfil"});
  }
  return finish(in, in.requested, PolicyAction::Allow, {});
}

PolicyState PolicyEngine::next_state(const PolicyState& state, const PolicyInput& in,
                                     const PolicyDecision& d) {
  PolicyState next = state;
  if (in.sensor_ok && in.minutes_running <= 0) next.ultra_locked = false;
  if (d.action == PolicyAction::Rollback || d.action == PolicyAction::Fallback) next.ultra_locked = true;
  return next;
}

Floors floors_for(const PolicyDecision& d, const PolicyInput& in, bool playing) {
  Floors f;
  if (!playing) return f;  // menus and films rest
  if (d.effective == ProfileId::Performance || d.effective == ProfileId::Ultra) f.gpu_mhz = Floors::kGpuSteadyMhz;
  if (d.effective != ProfileId::Ultra || in.cpu_step >= 2 || in.gpu_hot) return f;
  f.ram_khz = Floors::kRamHighestKhz;
  f.boost = in.cpu_plan == CpuPlan::Boost;
  if (in.cpu_plan == CpuPlan::Steady) f.cpu_performance_khz = Floors::kCpuSteadyKhz;
  return f;
}

}  // namespace valhalla
