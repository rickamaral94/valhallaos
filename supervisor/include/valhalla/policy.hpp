#pragma once
#include <optional>
#include <string>
#include <utility>
#include <vector>

namespace valhalla {

// Values mirror config/profiles.json (checked by tests/test_parity.py).
// Performance is the chip's stock maximum; Ultra is the same CPU with the GPU at
// 692 MHz where the kernel has that step (stock/gpu692.py), 680 where it has not,
// and with the floors that keep a heavy game steady.
inline constexpr double kUltraMaxBatteryTempC = 45.0;  // candidate gate

// Measured on the Portal in heavy games, December 2026 (stock/scripts/teto.sh):
// they run for hours at 80 to 90 °C, so nothing is cut below that.
inline constexpr double kCpuHotC = 90, kCpuHotterC = 94, kGpuHotC = 84;
inline constexpr double kCoolerByC = 10;   // a step comes back this far below
inline constexpr int kCoolReadings = 8;    // and only after this many in a row
inline constexpr int kBlindReadings = 5;   // no reading for this long: lowest step

enum class ProfileId { Eco, Balanced, Performance, Ultra };
enum class PolicyAction {
  Allow, Downgrade, Blocked, Rollback, Fallback, BatteryDowngrade
};

std::string to_string(ProfileId id);
std::string to_string(PolicyAction action);
std::optional<ProfileId> parse_profile(const std::string& text);

// What one game asks of the processor, only in Ultra. The numbers are the
// launcher's (GameTuning.kt).
enum class CpuPlan {
  Normal,  // Ultra's own ceilings
  Boost,   // the kernel moves work to the fast cores at once, ceilings a little lower
  Saver,   // Balanced's ceilings, for games held back by the GPU
  Lowest,  // Eco's
  Steady,  // the middle cores never below 2.0 GHz
};
std::optional<CpuPlan> parse_cpu_plan(const std::string& digit);

// Heat steps, from the hottest sensor of each side once a second. It only ever
// lowers our own ceilings; the kernel keeps its own protection underneath.
class HeatGuard {
 public:
  // Below zero: that side gave no reading.
  void update(double cpu_c, double gpu_c);
  int cpu_step() const { return cpu_missing_ >= kBlindReadings ? 2 : cpu_step_; }  // 0 to 2
  bool gpu_hot() const { return gpu_missing_ >= kBlindReadings || gpu_hot_; }
  bool blind() const { return cpu_missing_ >= kBlindReadings || gpu_missing_ >= kBlindReadings; }
  bool acting() const { return cpu_step() > 0 || gpu_hot(); }
  // Close enough to a limit to be worth a look every second.
  bool near() const { return near_ || acting(); }

 private:
  int cpu_step_ = 0, cpu_cool_ = 0, cpu_missing_ = kBlindReadings;  // nothing read yet
  int gpu_cool_ = 0, gpu_missing_ = kBlindReadings;
  bool gpu_hot_ = false, near_ = false;
};

struct Profile {
  ProfileId id;
  std::string label;
  int cpu_prime_max_khz;        // Cortex-X3
  int cpu_performance_max_khz;  // A715/A710
  int cpu_efficiency_max_khz;   // A510
  int gpu_max_mhz;
  int default_refresh_hz;
  std::vector<int> refresh_hz_options;
  std::vector<std::pair<double, int>> fan_curve;  // (temp_c, fan_percent)
  int min_battery_percent;
  bool requires_charging;
  bool requires_explicit_opt_in;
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
  CpuPlan cpu_plan = CpuPlan::Normal;
  int cpu_step = 0;       // HeatGuard
  bool gpu_hot = false;
  int gpu_top_mhz = 0;    // fastest step of this kernel; 0: unknown
};

// Memory between decisions. Owned by the Supervisor, never by the caller: a
// client must not be able to clear a cooldown.
struct PolicyState {
  // Ultra was lost to the battery or a failure: it needs a NEW session
  // (minutes_running == 0).
  bool ultra_locked = false;
};

struct PolicyDecision {
  ProfileId requested;
  ProfileId effective;
  PolicyAction action;
  int cpu_prime_khz;
  int cpu_performance_khz;
  int cpu_efficiency_khz;
  int gpu_mhz;
  int fan_percent;
  int refresh_hz;
  std::vector<std::string> reasons;
};

// The slowest the hardware may go. Defaults: as slow as the chip can.
struct Floors {
  static constexpr int kCpuLowestKhz = 499200, kCpuSteadyKhz = 1996800;
  static constexpr int kRamLowestKhz = 547000, kRamHighestKhz = 4224000;
  static constexpr int kGpuSteadyMhz = 475;
  int gpu_mhz = 0;  // 0: the slowest step of this kernel
  int cpu_performance_khz = kCpuLowestKhz;
  int ram_khz = kRamLowestKhz;
  bool boost = false;
  bool operator==(const Floors& o) const {
    return gpu_mhz == o.gpu_mhz && cpu_performance_khz == o.cpu_performance_khz && ram_khz == o.ram_khz && boost == o.boost;
  }
};
// [playing]: a game is open and the screen is on. Mario Odyssey: without the GPU's
// floor the kernel picks 348 MHz and 51 FPS, with it 60; RAM left loose lost the
// rhythm of 17% of the frames instead of 7%.
Floors floors_for(const PolicyDecision& decision, const PolicyInput& input, bool playing);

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
