#pragma once
#include <optional>
#include <string>
#include <utility>
#include <vector>

namespace valhalla {

// Values mirror config/profiles.json (checked by tests/test_parity.py).
// Performance is the chip's stock maximum; Ultra is the same CPU with the GPU
// at 719 MHz, which only exists with kernel/for-galaxy applied.
inline constexpr double kUltraMaxStartTempC = 70.0;
inline constexpr double kUltraMaxBatteryTempC = 45.0;  // candidate gate
inline constexpr double kCooldownUntilC = 65.0;

enum class ProfileId { Eco, Balanced, Performance, Ultra };
enum class PolicyAction {
  Allow, Downgrade, Blocked, Rollback, Fallback, ThermalAbort, BatteryDowngrade
};

std::string to_string(ProfileId id);
std::string to_string(PolicyAction action);
std::optional<ProfileId> parse_profile(const std::string& text);

struct Profile {
  ProfileId id;
  std::string label;
  int cpu_prime_max_khz;        // Cortex-X3
  int cpu_performance_max_khz;  // A715/A710; the A510 cluster stays stock
  int gpu_max_mhz;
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
// client must not be able to clear a cooldown.
struct PolicyState {
  // Ultra was lost to heat, charger, battery or a failure: it needs a NEW
  // session (minutes_running == 0) started at <= kCooldownUntilC.
  bool ultra_locked = false;
  bool abort_hold = false;  // after abort: safe plan until <= kCooldownUntilC
};

struct PolicyDecision {
  ProfileId requested;
  ProfileId effective;
  PolicyAction action;
  int cpu_prime_khz;
  int cpu_performance_khz;
  int gpu_mhz;
  int fan_percent;
  int refresh_hz;
  std::vector<std::string> reasons;
};

class PolicyEngine {
 public:
  static const std::vector<Profile>& profiles();
  static const Profile& profile(ProfileId id);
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
