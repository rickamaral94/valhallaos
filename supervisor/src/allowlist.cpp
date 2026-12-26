#include "valhalla/allowlist.hpp"

#include <set>

namespace valhalla {

std::string to_string(Operation op) {
  switch (op) {
    case Operation::CpuCeilingSet: return "cpu_ceiling_set";
    case Operation::GpuCeilingSet: return "gpu_ceiling_set";
    case Operation::FanCurveSet: return "fan_curve_set";
    case Operation::RefreshRateSet: return "refresh_rate_set";
    case Operation::ThermalRead: return "thermal_read";
    case Operation::BackgroundFreeze: return "background_freeze";
    case Operation::TurnipBindMountPerApp: return "turnip_bind_mount_per_app";
    case Operation::ArbitraryShell: return "arbitrary_shell";
    case Operation::ArbitrarySysfsWrite: return "arbitrary_sysfs_write";
    case Operation::VoltageWriteV1: return "voltage_write_v1";
    case Operation::BootloaderRelock: return "bootloader_relock";
    case Operation::SelinuxPermissive: return "selinux_permissive";
    case Operation::DisableThermalProtection: return "disable_thermal_protection";
    case Operation::Unknown: return "unknown";
  }
  return "unknown";
}
std::string to_string(GameScope s) {
  switch (s) {
    case GameScope::None: return "none";
    case GameScope::ProfileOnly: return "profile_only";
    case GameScope::TurnipOnly: return "turnip_only";
    case GameScope::ProfileAndTurnip: return "profile_and_turnip";
  }
  return "none";
}
Operation parse_operation(const std::string& t) {
  static const std::pair<const char*, Operation> kMap[] = {
      {"cpu_ceiling_set", Operation::CpuCeilingSet},
      {"gpu_ceiling_set", Operation::GpuCeilingSet},
      {"fan_curve_set", Operation::FanCurveSet},
      {"refresh_rate_set", Operation::RefreshRateSet},
      {"thermal_read", Operation::ThermalRead},
      {"background_freeze", Operation::BackgroundFreeze},
      {"turnip_bind_mount_per_app", Operation::TurnipBindMountPerApp},
      {"arbitrary_shell", Operation::ArbitraryShell},
      {"arbitrary_sysfs_write", Operation::ArbitrarySysfsWrite},
      {"voltage_write_v1", Operation::VoltageWriteV1},
      {"bootloader_relock", Operation::BootloaderRelock},
      {"selinux_permissive", Operation::SelinuxPermissive},
      {"disable_thermal_protection", Operation::DisableThermalProtection},
  };
  for (const auto& [name, op] : kMap) if (t == name) return op;
  return Operation::Unknown;
}
std::optional<GameScope> parse_game_scope(const std::string& t) {
  if (t == "none") return GameScope::None;
  if (t == "profile_only") return GameScope::ProfileOnly;
  if (t == "turnip_only") return GameScope::TurnipOnly;
  if (t == "profile_and_turnip") return GameScope::ProfileAndTurnip;
  return std::nullopt;
}
bool is_denylisted(Operation op) {
  return op == Operation::ArbitraryShell || op == Operation::ArbitrarySysfsWrite ||
         op == Operation::VoltageWriteV1 || op == Operation::BootloaderRelock ||
         op == Operation::SelinuxPermissive || op == Operation::DisableThermalProtection;
}
bool is_allowlisted(Operation op) {
  return op == Operation::CpuCeilingSet || op == Operation::GpuCeilingSet ||
         op == Operation::FanCurveSet || op == Operation::RefreshRateSet ||
         op == Operation::ThermalRead || op == Operation::BackgroundFreeze ||
         op == Operation::TurnipBindMountPerApp;
}

namespace {
AuthDecision deny(std::string reason) {
  return {false, false, "deny", {std::move(reason)}};
}
std::set<Operation> scope_ops(GameScope s) {
  const std::set<Operation> profile = {Operation::CpuCeilingSet, Operation::GpuCeilingSet,
                                       Operation::FanCurveSet, Operation::RefreshRateSet};
  switch (s) {
    case GameScope::ProfileOnly: return profile;
    case GameScope::TurnipOnly: return {Operation::TurnipBindMountPerApp};
    case GameScope::ProfileAndTurnip: {
      auto ops = profile;
      ops.insert(Operation::TurnipBindMountPerApp);
      return ops;
    }
    case GameScope::None: return {};
  }
  return {};
}
}  // namespace

AuthDecision Allowlist::authorize(const AuthContext& ctx) {
  // Denylist and unknown operations are denied for everyone, always --
  // including the supervisor itself and including simulation.
  if (is_denylisted(ctx.operation)) return deny("operacao na denylist: " + to_string(ctx.operation));
  if (!is_allowlisted(ctx.operation)) return deny("operacao fora da allowlist (default-deny)");

  const bool gate_open = ctx.backup_verified && ctx.stock_confirmed;
  if (!ctx.simulation && !gate_open)
    return deny("gate fechado: execucao real exige backup verificado + stock AYN confirmado");

  // Identity: a package name alone is just a claim.
  if (ctx.package == kSupervisorPackage) {
    if (ctx.uid != kRootUid && ctx.uid != kSystemUid)
      return deny("UID " + std::to_string(ctx.uid) + " nao e o supervisor");
  } else if (ctx.package_uid ? *ctx.package_uid != ctx.uid : !ctx.simulation) {
    return deny("identidade nao verificada: UID " + std::to_string(ctx.uid) +
                " nao confirmado para " + ctx.package);
  }

  AuthDecision ok;
  ok.allowed = true;
  ok.simulation_only = ctx.simulation;  // simulation never executes for real
  if (ctx.package == kSupervisorPackage) {
    ok.disposition = "allow";
    ok.reasons = {"supervisor e o unico componente privilegiado"};
  } else if (ctx.package == kSettingsPackage || ctx.package == kLauncherPackage) {
    // They only *request*; the supervisor validates and executes.
    ok.disposition = "allow_via_supervisor";
    ok.reasons = {ctx.package + " apenas pede; supervisor executa"};
  } else {
    // Default-deny for every other package: only a per-game scope grant,
    // confirmed by the user and not expired, lets the supervisor act.
    // The game itself never receives su.
    if (ctx.game_scope == GameScope::None)
      return deny("default-deny: sem concessao por jogo para " + ctx.package);
    if (!ctx.user_confirmed)
      return deny("concessao por jogo exige confirmacao do usuario");
    if (ctx.grant_expires_epoch) {
      if (ctx.now_epoch >= *ctx.grant_expires_epoch)
        return deny("concessao por jogo expirada");
      if (*ctx.grant_expires_epoch > ctx.now_epoch + kTemporaryGrantMinutesMax * 60)
        return deny("concessao temporaria acima de " +
                    std::to_string(kTemporaryGrantMinutesMax) + " minutos");
    } else if (!ctx.simulation && !ctx.game_session_active) {
      return deny("concessao sem prazo exige sessao de jogo ativa");
    }
    if (!scope_ops(ctx.game_scope).count(ctx.operation))
      return deny("operacao fora do escopo concedido ao jogo (" + to_string(ctx.game_scope) + ")");
    ok.disposition = "allow_via_supervisor";
    ok.reasons = {"supervisor executa no escopo concedido; jogo nao recebe su"};
  }
  if (ctx.simulation && !gate_open)
    ok.reasons.push_back("gate fechado: permitido apenas como simulacao dry-run");
  return ok;
}

}  // namespace valhalla
