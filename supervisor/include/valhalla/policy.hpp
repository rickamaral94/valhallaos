#pragma once
#include <optional>
#include <string>
#include <utility>
#include <vector>

namespace valhalla {

// Values mirror config/profiles.json + docs/perfis-e-overclock.md.
// Stock: prime 3200 MHz, GPU 680 MHz. OC ceiling (candidate, no overvolt
// in v1): prime 3360 MHz (+5.00%), GPU 719 MHz (+5.74%).
inline constexpr int kStockPrimeMhz = 3200;
inline constexpr int kStockGpuMhz = 680;
inline constexpr int kOcCeilingPrimeMhz = 3360;
inline constexpr int kOcCeilingGpuMhz = 719;
inline constexpr double kOcMaxStartTempC = 70.0;
inline constexpr double kOcMaxBatteryTempC = 45.0;  // candidate gate
inline constexpr double kCooldownUntilC = 65.0;
inline constexpr int kOcMinBatteryPercent = 40;

enum class ProfileId { Eco, Balanced, Performance, Overclock };
enum class OcStageId { Oc0Stock, Oc1, Oc2, Oc3, Oc4Max };
enum class PolicyAction {
  Allow, Downgrade, Blocked, Rollback, Fallback, ThermalAbort, BatteryDowngrade
};

std::string to_string(ProfileId id);
std::string to_string(OcStageId id);
std::string to_string(PolicyAction action);
std::optional<ProfileId> parse_profile(const std::string& text);
std::optional<OcStageId> parse_oc_stage(const std::string& text);

struct OcStage {
  OcStageId id;
  std::string label;
  int cpu_prime_mhz;
  int gpu_mhz;
  int min_validation_minutes;
};

struct Profile {
  ProfileId id;
  std::string label;
  int cpu_cap_percent_of_stock;
  int gpu_cap_percent_of_stock;
  int cpu_prime_cap_mhz;
  int gpu_cap_mhz;
  int default_refresh_hz;
  std::vector<int> refresh_hz_options;
  std::vector<std::pair<double, int>> fan_curve;  // (temp_c, fan_percent)
  int min_battery_percent;
  bool requires_charging;
  bool requires_explicit_opt_in;
  double thermal_soft_c;
  double thermal_hard_c;
  double thermal_abort_c;
};

struct PolicyInput {
  ProfileId requested = ProfileId::Balanced;
  OcStageId stage = OcStageId::Oc1;
  int battery_percent = 80;
  double temp_c = 65.0;
  std::optional<double> battery_temp_c;
  bool charging = false;
  bool opt_in = false;
  bool sensor_ok = true;
  double minutes_running = 0.0;  // 0 = entry decision, >0 = runtime gate
  std::optional<int> refresh_hz;
};

// Memory between decisions. Owned by the Supervisor, never by the caller: a
// client must not be able to clear a cooldown or claim a validated stage.
struct PolicyState {
  // Highest stage with sustained A/B validation on THIS device. Only the next
  // one up may be requested, so by default nothing beyond OC1.
  OcStageId validated_stage = OcStageId::Oc0Stock;
  // Highest stage still usable in the current OC session (lowered by heat).
  std::optional<OcStageId> session_ceiling;
  bool oc_cooldown = false;  // after rollback: no OC until <= kCooldownUntilC
  bool abort_hold = false;   // after abort: safe plan until <= kCooldownUntilC
};

struct PolicyDecision {
  ProfileId requested;
  ProfileId effective;
  PolicyAction action;
  OcStageId requested_stage;
  OcStageId effective_stage;
  int cpu_prime_mhz;
  int gpu_mhz;
  int fan_percent;
  int refresh_hz;
  bool overvolt_allowed = false;  // hard rule in v1, never true
  std::vector<std::string> reasons;
};

class PolicyEngine {
 public:
  static const std::vector<Profile>& profiles();
  static const std::vector<OcStage>& oc_stages();
  static const Profile& profile(ProfileId id);
  static const OcStage& oc_stage(OcStageId id);
  static int fan_percent_for(const Profile& profile, double temp_c);
  // Pure decision function: no I/O, no sysfs. Throws std::invalid_argument
  // on out-of-range input instead of guessing.
  static PolicyDecision decide(const PolicyInput& input, const PolicyState& state = {});
  // State to carry into the next decision, after `decision` was taken.
  static PolicyState next_state(const PolicyState& state, const PolicyInput& input,
                                const PolicyDecision& decision);
  // Balanced, or the given profile when it is already lower: an emergency
  // must never raise a ceiling.
  static ProfileId safe_profile(ProfileId id);
};

}  // namespace valhalla
