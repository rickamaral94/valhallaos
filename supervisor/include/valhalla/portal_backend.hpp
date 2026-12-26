#pragma once
#include <map>
#include <optional>
#include <string>
#include <vector>

#include "valhalla/backend.hpp"

namespace valhalla {

struct Sensors {
  // Instantaneous readings from the same sample, not the smoothed policy input.
  double fan_cpu_c = -1;
  double fan_gpu_c = -1;
  bool thermal_ok = false;
  bool battery_ok = false;
  double hottest_c = 0;  // hottest CPU/GPU sensor right now
  int battery_percent = 0;
  std::optional<double> battery_temp_c;
  bool charging = false;
};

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
  // Keeps the fan at the profile's speed, never below the stock curve.
  bool cool(const Sensors* sample = nullptr);
  int fan_level();

  static int stock_fan_level(double cpu_c, double gpu_c, double usb_c);
  static int fan_level_for(int percent);

 private:
  // virtual: tests stand in for a kernel that says yes and does nothing.
  virtual bool put(const std::string& path, const std::string& value, std::string* error);
  std::optional<std::string> get(const std::string& path) const;
  std::optional<long> number(const std::string& path) const;
  const std::vector<std::string>& paths(Node node) const;
  bool enforce(Node node, long limit);

  std::string root_;
  std::string problem_ = "ainda procurando o hardware";
  std::vector<std::string> cpu_perf_;
  std::string cpu_prime_, gpu_, fan_;
  std::vector<std::string> prime_paths_, gpu_paths_;
  std::string capacity_path_, battery_temp_path_, status_path_;
  enum class Role { Other, CpuFan, GpuFan };
  struct Zone { std::string path; Role role; };
  std::vector<Zone> temps_;
  std::vector<std::string> fan_cpu_, fan_gpu_, fan_usb_;  // the stock curve's sensors
  std::map<Node, std::string> asked_;
  int stock_level_ = 0;
  int own_level_ = -1;  // last fan level written by us
};

}  // namespace valhalla
