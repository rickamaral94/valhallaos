#pragma once
#include <map>
#include <optional>
#include <string>
#include <utility>
#include <vector>

#include "valhalla/backend.hpp"
#include "valhalla/policy.hpp"

namespace valhalla {

struct Sensors {
  // Instantaneous readings from the same sample, not the smoothed policy input.
  double fan_cpu_c = -1;
  double fan_gpu_c = -1;
  // Hottest of every processor and GPU sensor, the ones HeatGuard follows.
  double cpu_c = -1, gpu_c = -1;
  bool thermal_ok = false;
  bool battery_ok = false;
  double hottest_c = 0;  // hottest CPU/GPU sensor right now
  int battery_percent = 0;
  std::optional<double> battery_temp_c;
  bool charging = false;
};

// What the in-game panel shows. -1: this kernel does not say.
struct Meters {
  double fps = -1;  // frames that reached the built-in screen, or the TV
  int cpu_mhz = -1, gpu_mhz = -1, gpu_busy = -1;
  double cpu_c = -1, gpu_c = -1;
};

// Percent of the fan's top level from each temperature on, in °C.
// The lights around the sticks. Colours are 0xRRGGBB, level is a percentage.
struct Lights {
  bool on = false;
  int level = 33;
  int left = 0, right = 0;
  bool operator==(const Lights& o) const {
    return on == o.on && level == o.level && left == o.left && right == o.right;
  }
};

using FanCurve = std::vector<std::pair<int, int>>;

// The real nodes of the AYN Odin 2 Portal, taken from the LineageOS sources:
//   CPU  cpufreq/policy*/scaling_max_freq (first = A510, last = X3)
//   GPU  kgsl-3d0/max_clock_mhz           (kgsl_pwrctrl.c)
//   Fan  thermal cooling device "pwm-fan" (kalamap-moorechip-thermal.dtsi)
// Every node must be found before anything is written: on any other machine
// this backend refuses to act. Writes exist only when compiled with
// VALHALLA_ALLOW_SYSFS_WRITE.
class PortalBackend : public ISysfsBackend {
 public:
  explicit PortalBackend(std::string root = "/");

  // Looks for the nodes; drivers may still be loading early in boot.
  bool discover();
  bool ready() const { return problem_.empty(); }
  const std::string& problem() const { return problem_; }

  WriteResult write(Node node, const std::string& value) override;
  // What the kernel is really using. Fan and refresh: the last request.
  std::optional<std::string> read(Node node) override;
  std::string name() const override { return "odin2portal"; }
  bool is_dry_run() const override { return false; }

  bool gpu_supports(int mhz) const;
  int gpu_top() const;  // MHz; 0: unknown
  // Only the constants of Floors ever reach the kernel. Writes what is not there
  // already, so it can be asked every second: Android undoes some of them. Another
  // kernel may lack a node, and that keeps no game from running. False: refused.
  bool set_floors(const Floors& wanted);
  bool screen_on() const;  // the built-in one, or a TV
  Sensors sense();
  // Enforce upper bounds independently. Never undo a lower kernel limit.
  bool reassert();
  struct Clocks {
    // Optional driver samples. Zero means the node did not supply a reading.
    long prime_now_mhz = 0;
    long gpu_now_mhz = 0;
    long prime_mhz = 0;
    long gpu_mhz = 0;
    bool within_limits = true;
    bool limited = false;
  };
  Clocks clocks() const;
  // Keeps the fan at the profile's speed, never below the stock curve. Steady,
  // in a game: it slows down only after eight calls in a row that ask for less.
  bool cool(const Sensors* sample = nullptr, bool steady = false);
  // The kernel's own governor pulls the fan down to its curve whenever a chip
  // crosses 5 °C. Between two cool(): puts back the level last decided.
  bool hold_fan();
  bool holds_fan() const { return own_level_ > 0; }
  int fan_level();
  // The person's own curve; empty follows the energy mode. It can only add
  // cooling: the stock curve and the 100 % of an emergency always win.
  void set_fan_curve(FanCurve curve) { curve_ = std::move(curve); }
  static int curve_percent(const FanCurve& curve, double temp_c);

  Meters meters() const;
  bool tv_connected() const;
  // Backlight power only: Android's own brightness is left as it is, and comes
  // back by itself. False when this kernel has no such node.
  bool panel_light(bool on);

  std::optional<Lights> lights() const;  // nothing: this device has none
  bool set_lights(const Lights& wanted);

  static int stock_fan_level(double cpu_c, double gpu_c, double usb_c);
  static int fan_level_for(int percent);

 private:
  // virtual: tests stand in for a kernel that says yes and does nothing.
  virtual bool put(const std::string& path, const std::string& value, std::string* error);
  std::optional<std::string> get(const std::string& path) const;
  std::optional<long> number(const std::string& path) const;
  const std::vector<std::string>& paths(Node node) const;
  bool enforce(Node node, long limit);

  bool finish_fan(long current, int target, bool steady);

  std::string root_;
  std::string problem_ = "ainda procurando o hardware";
  std::vector<std::string> cpu_perf_, cpu_little_;
  std::string cpu_prime_, gpu_, fan_;
  std::vector<std::string> prime_paths_, gpu_paths_;
  std::string capacity_path_, battery_temp_path_, status_path_;
  enum class Role { Other, CpuFan, GpuFan };
  struct Zone { std::string path; Role role; bool gpu; };
  std::vector<Zone> temps_;
  std::vector<std::string> fan_cpu_, fan_gpu_, fan_usb_;  // the stock curve's sensors
  std::map<Node, std::string> asked_;
  FanCurve curve_;
  int curve_level_ = 0;
  int stock_level_ = 0;
  int own_level_ = -1;  // last fan level written by us
  int cooler_ = 0;      // ticks in a row that asked for less
};

}  // namespace valhalla
