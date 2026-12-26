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
  return {
      {Operation::CpuCeilingSet, Node::CpuPrimeMaxKhz,
       std::to_string(d.cpu_prime_mhz * 1000)},
      {Operation::GpuCeilingSet, Node::GpuMaxHz,
       std::to_string(static_cast<long long>(d.gpu_mhz) * 1000000LL)},
      {Operation::FanCurveSet, Node::FanPercent, std::to_string(d.fan_percent)},
      {Operation::RefreshRateSet, Node::RefreshHz, std::to_string(d.refresh_hz)},
  };
}
}  // namespace

bool Supervisor::apply_plan(const SupervisorRequest& req, const PolicyDecision& plan,
                            SupervisorResult& result) {
  for (const PlannedWrite& w : plan_writes(plan)) {
    std::string old = backend_.read(w.node).value_or("");
    WriteResult wr = backend_.write(w.node, w.value);
    result.writes.push_back(wr);
    audit_.append(req.timestamp_epoch, req.package, req.uid, to_string(w.op),
                  req.game_id, old, w.value,
                  wr.ok ? (wr.dry_run ? "simulated" : "ok") : "error",
                  to_string(plan.action) + ": " + join(plan.reasons, "; ") +
                      " | " + wr.message);
    if (!wr.ok) return false;
  }
  return true;
}

SupervisorResult Supervisor::apply(const SupervisorRequest& req) {
  SupervisorResult result;
  result.decision = PolicyEngine::decide(req.policy);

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
    auth = Allowlist::authorize(ctx);
    if (!auth.allowed) break;
  }
  result.auth = auth;

  if (!auth.allowed) {
    audit_.append(req.timestamp_epoch, req.package, req.uid, "cpu_ceiling_set",
                  req.game_id, "", to_string(result.decision.effective), "deny",
                  join(auth.reasons, "; "));
    result.applied = false;
    result.summary = "negado pela allowlist; nenhuma escrita";
    return result;
  }

  if (apply_plan(req, result.decision, result)) {
    result.applied = true;
    result.summary = std::string(req.simulation ? "simulado" : "aplicado") + ": " +
                     to_string(result.decision.requested) + " -> " +
                     to_string(result.decision.effective) + " (" +
                     to_string(result.decision.action) + ")";
    return result;
  }

  // Backend failure mid-plan: fall back once to the safe Balanced plan
  // (fan 100%) instead of leaving a half-applied overclock behind.
  PolicyInput safe_in = req.policy;
  safe_in.requested = ProfileId::Balanced;
  safe_in.sensor_ok = false;  // forces fallback decision: Balanced + fan 100
  PolicyDecision safe = PolicyEngine::decide(safe_in);
  bool fallback_ok = apply_plan(req, safe, result);
  audit_.append(req.timestamp_epoch, req.package, req.uid, "cpu_ceiling_set",
                req.game_id, "", to_string(safe.effective),
                fallback_ok ? "fallback_ok" : "fallback_error",
                "falha de backend; fallback Balanceado fan 100%");
  result.applied = false;
  result.summary = fallback_ok
      ? "falha de backend; fallback Balanceado aplicado/simulado"
      : "falha de backend; fallback tambem falhou";
  return result;
}

}  // namespace valhalla
