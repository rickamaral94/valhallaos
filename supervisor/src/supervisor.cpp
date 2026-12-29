#include "valhalla/supervisor.hpp"

#include <utility>

namespace valhalla {
namespace {
std::string join(const std::vector<std::string>& parts, const std::string& sep) {
  std::string out;
  for (std::size_t i = 0; i < parts.size(); ++i) {
    if (i) out += sep;
    out += parts[i];
  }
  return out;
}
struct PlannedWrite { Operation op; Node node; std::string value; };
std::vector<PlannedWrite> plan_writes(const PolicyDecision& d) {
  // Fan first: cooling must not depend on any other node accepting a write.
  return {
      {Operation::FanCurveSet, Node::FanPercent, std::to_string(d.fan_percent)},
      {Operation::CpuCeilingSet, Node::CpuPrimeMaxKhz,
       std::to_string(d.cpu_prime_khz)},
      {Operation::CpuCeilingSet, Node::CpuPerformanceMaxKhz,
       std::to_string(d.cpu_performance_khz)},
      {Operation::CpuCeilingSet, Node::CpuEfficiencyMaxKhz,
       std::to_string(d.cpu_efficiency_khz)},
      {Operation::GpuCeilingSet, Node::GpuMaxHz,
       std::to_string(static_cast<long long>(d.gpu_mhz) * 1000000LL)},
      {Operation::RefreshRateSet, Node::RefreshHz, std::to_string(d.refresh_hz)},
  };
}
}  // namespace

bool Supervisor::apply_plan(const SupervisorRequest& req, const PolicyDecision& plan,
                            SupervisorResult& result, bool best_effort) {
  bool all_ok = true;
  for (const PlannedWrite& w : plan_writes(plan)) {
    std::string old = backend_.read(w.node).value_or("");
    WriteResult wr = backend_.write(w.node, w.value);
    result.writes.push_back(wr);
    audit_.append(req.timestamp_epoch, req.package, req.uid, to_string(w.op),
                  req.game_id, old, w.value,
                  wr.ok ? (wr.dry_run ? "simulated" : "ok") : "error",
                  to_string(plan.action) + ": " + join(plan.reasons, "; ") +
                      " | " + wr.message);
    if (!wr.ok) {
      all_ok = false;
      if (!best_effort) break;
    }
  }
  return all_ok;
}

SupervisorResult Supervisor::apply(const SupervisorRequest& req) {
  SupervisorResult result;
  result.decision = PolicyEngine::decide(req.policy, state_);

  // Authorize every operation the plan needs; any denial denies the plan.
  AuthDecision auth;
  for (const PlannedWrite& w : plan_writes(result.decision)) {
    AuthContext ctx;
    ctx.package = req.package;
    ctx.uid = req.uid;
    ctx.operation = w.op;
    ctx.game_id = req.game_id;
    ctx.game_scope = req.game_scope;
    ctx.user_confirmed = req.user_confirmed;
    ctx.backup_verified = req.backup_verified;
    ctx.stock_confirmed = req.stock_confirmed;
    ctx.simulation = req.simulation;
    ctx.now_epoch = req.timestamp_epoch;
    ctx.grant_expires_epoch = req.grant_expires_epoch;
    ctx.package_uid = req.package_uid;
    ctx.game_session_active = req.game_session_active;
    auth = Allowlist::authorize(ctx);
    if (!auth.allowed) break;
  }
  // Simulation skips the backup/stock gate, so it must never reach a backend
  // that writes for real.
  if (req.simulation && !backend_.is_dry_run())
    auth = {false, false, "deny", {"simulacao recusada: backend faz escrita real"}};
  result.auth = auth;

  if (!auth.allowed) {
    audit_.append(req.timestamp_epoch, req.package, req.uid, "cpu_ceiling_set",
                  req.game_id, "", to_string(result.decision.effective), "deny",
                  join(auth.reasons, "; "));
    result.applied = false;
    result.summary = "negado pela allowlist; nenhuma escrita";
    return result;
  }

  // Only authorized requests may move the state (e.g. unlock Ultra).
  state_ = PolicyEngine::next_state(state_, req.policy, result.decision);

  if (apply_plan(req, result.decision, result, /*best_effort=*/false)) {
    result.applied = true;
    result.summary = std::string(backend_.is_dry_run() ? "simulado" : "aplicado") + ": " +
                     to_string(result.decision.requested) + " -> " +
                     to_string(result.decision.effective) + " (" +
                     to_string(result.decision.action) + ")";
    return result;
  }

  // Backend failure mid-plan: fall back once to the safe plan (Balanced or
  // lower, fan 100%), trying EVERY node even if some keep failing.
  PolicyInput safe_in = req.policy;
  safe_in.requested = PolicyEngine::safe_profile(result.decision.effective);
  safe_in.sensor_ok = false;  // forces fallback decision: Balanced + fan 100
  PolicyDecision safe = PolicyEngine::decide(safe_in);
  state_ = PolicyEngine::next_state(state_, safe_in, safe);
  bool fallback_ok = apply_plan(req, safe, result, /*best_effort=*/true);
  const std::string label = PolicyEngine::profile(safe.effective).label;
  audit_.append(req.timestamp_epoch, req.package, req.uid, "cpu_ceiling_set",
                req.game_id, "", to_string(safe.effective),
                fallback_ok ? "fallback_ok" : "fallback_error",
                "falha de backend; fallback " + label + " fan 100%");
  result.applied = false;
  result.summary = fallback_ok
      ? "falha de backend; fallback " + label + " aplicado/simulado"
      : "falha de backend; fallback incompleto, ver writes";
  return result;
}

}  // namespace valhalla
