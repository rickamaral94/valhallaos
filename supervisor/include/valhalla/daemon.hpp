#pragma once
#include <cstdint>
#include <optional>
#include <string>

#include "valhalla/portal_backend.hpp"
#include "valhalla/supervisor.hpp"

namespace valhalla {

// What the person chose for the whole console. Survives a reboot.
struct Settings {
  ProfileId mode = ProfileId::Balanced;
  int refresh_hz = 60;
  FanCurve fan;        // empty: each mode's own
  std::optional<Lights> lights;  // back after a restart; empty: never chosen here
  PolicyState policy;

  std::string serialize() const;
  static Settings parse(const std::string& text);  // bad input: safe defaults
};

// valhallad without sockets and files, so it can be tested on any computer.
//
// Protocol: one line per connection, answered with one line of JSON.
//   status
//   global mode=<eco|balanced|performance> hz=<n>
//   session id=<game> mode=<...|ultra> hz=<n> confirm=<0|1> [cpu=<0..4>]
//   end
//   fan curve=<°C>:<%>,...   or curve=auto
//   screen panel=<on|off>     off only while a TV is connected
//   meters
// There is no way to express a path, a frequency or a command.
class Daemon {
 public:
  Daemon(PortalBackend& backend, AuditLog& audit, Settings settings = {});

  // `uid` comes from the kernel (SO_PEERCRED) and `launcher_uid` from
  // PackageManager's list. `now` is monotonic seconds, `epoch` wall time.
  std::string handle(const std::string& line, int uid, std::optional<int> launcher_uid,
                     double now, std::int64_t epoch);
  // Reads the sensors, runs the policy and fixes whatever drifted.
  void tick(double now, std::int64_t epoch);
  // Before the daemon stops: no session and no ceiling above Balanced.
  void shutdown(double now, std::int64_t epoch);

  bool in_session() const { return session_.has_value(); }
  // Something needs a look every second.
  bool watchful() const { return in_session() || panel_off_ || heat_.near(); }
  Settings settings() const;
  std::string status() const;
  std::string meters() const;

 private:
  struct Session {
    std::string id;
    ProfileId mode;
    int refresh_hz;
    bool confirmed;
    double started;
    CpuPlan cpu = CpuPlan::Normal;
  };
  void sense(double now);
  PolicyInput input(double now) const;
  bool apply(double now, std::int64_t epoch, int uid, bool from_launcher);
  std::string explain(const PolicyDecision& decision) const;
  std::string error(const std::string& why) const;
  bool keep_floors(const Floors& wanted, std::int64_t epoch);
  std::string cooling() const;
  void restore_lights();
  std::string lights();

  PortalBackend& backend_;
  AuditLog& audit_;
  Supervisor supervisor_;
  Settings settings_;
  std::optional<Session> session_;
  Sensors sensors_;
  double temp_c_ = 0;  // sustained temperature, what the policy looks at
  double sensed_at_ = -1;
  HeatGuard heat_;
  double heat_at_ = -1;
  Floors floors_;
  double cooler_since_ = -1;
  double retry_at_ = 0;
  std::optional<PolicyDecision> plan_;  // last plan that reached the kernel
  ProfileId requested_ = ProfileId::Balanced;
  std::string note_;
  bool verified_ = false;
  bool panel_off_ = false;
  bool panel_checked_ = false;
  bool lights_restored_ = false;
};

// "45:20,60:50": 1 to 8 points, 30 to 95 °C, never slower when hotter.
std::optional<FanCurve> parse_fan_curve(const std::string& text);
std::string to_string(const FanCurve& curve);
/** "1:33:2BE0D8:FF8800": on, level in percent, left and right. */
std::optional<Lights> parse_lights(const std::string& text);
std::string to_string(const Lights& lights);

}  // namespace valhalla
