#pragma once
#include <cstdint>
#include <optional>
#include <string>
#include <vector>

#include "valhalla/allowlist.hpp"
#include "valhalla/audit.hpp"
#include "valhalla/backend.hpp"
#include "valhalla/policy.hpp"

namespace valhalla {

struct SupervisorRequest {
  PolicyInput policy;
  std::string package = kSupervisorPackage;
  int uid = 0;
  std::string game_id;
  GameScope game_scope = GameScope::None;
  bool user_confirmed = false;
  bool backup_verified = false;
  bool stock_confirmed = false;
  bool simulation = true;  // CLI is simulation-only; real path needs the gate
  std::int64_t timestamp_epoch = 0;
  std::optional<std::int64_t> grant_expires_epoch;
};

struct SupervisorResult {
  bool applied = false;  // safe/effective plan written (or simulated)
  AuthDecision auth;
  PolicyDecision decision;
  std::vector<WriteResult> writes;
  std::string summary;
};

// Orchestrates allowlist -> policy -> backend writes, auditing every
// decision and write. Denied requests write nothing but are audited.
// Blocked/rollback/abort decisions still apply the *effective safe* plan
// (e.g. Performance stock or Balanced + fan 100%), never the requested OC.
class Supervisor {
 public:
  Supervisor(ISysfsBackend& backend, AuditLog& audit)
      : backend_(backend), audit_(audit) {}
  SupervisorResult apply(const SupervisorRequest& request);

 private:
  bool apply_plan(const SupervisorRequest& request, const PolicyDecision& plan,
                  SupervisorResult& result);
  ISysfsBackend& backend_;
  AuditLog& audit_;
};

}  // namespace valhalla
