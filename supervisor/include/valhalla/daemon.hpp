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
  PolicyState policy;  // a cooldown also survives a restart

  std::string serialize() const;
  static Settings parse(const std::string& text);  // bad input: safe defaults
};

// valhallad without sockets and files, so it can be tested on any computer.
//
// Protocol: one line per connection, answered with one line of JSON.
//   status
//   global mode=<eco|balanced|performance> hz=<n>
//   session id=<game> mode=<...|ultra> hz=<n> confirm=<0|1>
//   end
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
  Settings settings() const;
  std::string status() const;

 private:
  struct Session {
    std::string id;
    ProfileId mode;
    int refresh_hz;
    bool confirmed;
    double started;
  };
  void sense(double now);
  PolicyInput input(double now) const;
  bool apply(double now, std::int64_t epoch, int uid, bool from_launcher);
  std::string explain(const PolicyDecision& decision) const;
  std::string error(const std::string& why) const;

  PortalBackend& backend_;
  Supervisor supervisor_;
  Settings settings_;
  std::optional<Session> session_;
  Sensors sensors_;
  double temp_c_ = 0;  // sustained temperature, what the policy looks at
  double sensed_at_ = -1;
  double cooler_since_ = -1;
  double retry_at_ = 0;
  std::optional<PolicyDecision> plan_;  // last plan that reached the kernel
  ProfileId requested_ = ProfileId::Balanced;
  std::string note_;
  bool verified_ = false;
};

}  // namespace valhalla
