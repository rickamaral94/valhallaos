// valhalla-supervisor -- simulation CLI only.
//
// This binary NEVER writes to real sysfs: the fake backend is in-memory
// and the linux backend is constructed dry-run. There is deliberately no
// --real-write flag; real writes need a build with
// -DVALHALLA_ALLOW_SYSFS_WRITE=ON plus a gate file, in the on-device
// supervisor, after the backup + stock-AYN gate.
#include <ctime>
#include <iostream>
#include <memory>
#include <string>
#include <vector>

#include "valhalla/allowlist.hpp"
#include "valhalla/audit.hpp"
#include "valhalla/backend.hpp"
#include "valhalla/policy.hpp"
#include "valhalla/supervisor.hpp"

using namespace valhalla;

namespace {
void usage() {
  std::cout <<
      "uso:\n"
      "  valhalla-supervisor simulate --profile eco|balanced|performance|overclock\n"
      "      --battery N --temp-c C [--charging] [--opt-in] [--sensor-broken]\n"
      "      [--stage oc0-stock|oc1|oc2|oc3|oc4-max] [--minutes N]\n"
      "      [--validated-stage oc0-stock|oc1|oc2|oc3|oc4-max]\n"
      "      [--battery-temp-c C] [--refresh-hz N]\n"
      "      [--package PKG] [--uid N] [--game-id ID]\n"
      "      [--game-scope none|profile_only|turnip_only|profile_and_turnip]\n"
      "      [--user-confirmed] [--backup-verified] [--stock-confirmed]\n"
      "      [--backend fake|linux-dry-run] [--sysfs-root PATH] [--gate-file PATH]\n"
      "      [--operation OP] [--timestamp EPOCH]\n"
      "  valhalla-supervisor profiles\n"
      "  valhalla-supervisor stages\n"
      "\n"
      "simulacao apenas: nada e escrito no aparelho/sysfs.\n"
      "exit: 0 permitido, 2 negado/bloqueado, 3 falha de backend, 64 uso.\n";
}
std::string reasons_json(const std::vector<std::string>& reasons) {
  std::string out = "[";
  for (std::size_t i = 0; i < reasons.size(); ++i) {
    if (i) out += ",";
    out += "\"" + json_escape(reasons[i]) + "\"";
  }
  return out + "]";
}
bool need_value(int argc, char** /*argv*/, int i, const std::string& flag) {
  if (i + 1 >= argc) {
    std::cerr << "falta valor para " << flag << "\n";
    return false;
  }
  return true;
}
}  // namespace

int main(int argc, char** argv) {
  if (argc < 2 || std::string(argv[1]) == "--help" || std::string(argv[1]) == "-h") {
    usage();
    return argc < 2 ? 64 : 0;
  }
  std::string cmd = argv[1];
  if (cmd == "profiles") {
    for (const Profile& p : PolicyEngine::profiles()) {
      std::cout << "{\"profile\":\"" << to_string(p.id) << "\",\"label\":\"" << p.label
                << "\",\"cpu_prime_cap_mhz\":" << p.cpu_prime_cap_mhz
                << ",\"gpu_cap_mhz\":" << p.gpu_cap_mhz
                << ",\"default_refresh_hz\":" << p.default_refresh_hz
                << ",\"min_battery_percent\":" << p.min_battery_percent
                << ",\"requires_charging\":" << (p.requires_charging ? "true" : "false")
                << ",\"thermal_soft_c\":" << p.thermal_soft_c
                << ",\"thermal_hard_c\":" << p.thermal_hard_c
                << ",\"thermal_abort_c\":" << p.thermal_abort_c << "}\n";
    }
    return 0;
  }
  if (cmd == "stages") {
    for (const OcStage& s : PolicyEngine::oc_stages()) {
      std::cout << "{\"stage\":\"" << to_string(s.id) << "\",\"cpu_prime_mhz\":"
                << s.cpu_prime_mhz << ",\"gpu_mhz\":" << s.gpu_mhz
                << ",\"min_validation_minutes\":" << s.min_validation_minutes
                << ",\"voltage_policy\":\"stock_no_overvolt_v1\"}\n";
    }
    return 0;
  }
  if (cmd != "simulate") {
    usage();
    return 64;
  }

  SupervisorRequest req;
  req.simulation = true;
  req.timestamp_epoch = static_cast<std::int64_t>(std::time(nullptr));
  std::string backend_kind = "fake";
  std::string sysfs_root = "/sys";
  std::string gate_file;
  std::string operation_text;
  bool profile_set = false;
  PolicyState state;

  try {
    for (int i = 2; i < argc; ++i) {
      std::string a = argv[i];
      auto value = [&]() -> std::string {
        if (!need_value(argc, argv, i, a)) throw std::invalid_argument("uso");
        return argv[++i];
      };
      if (a == "--profile") {
        auto p = parse_profile(value());
        if (!p) { std::cerr << "perfil desconhecido\n"; return 64; }
        req.policy.requested = *p; profile_set = true;
      } else if (a == "--stage") {
        auto s = parse_oc_stage(value());
        if (!s) { std::cerr << "estagio desconhecido\n"; return 64; }
        req.policy.stage = *s;
      } else if (a == "--validated-stage") {
        auto s = parse_oc_stage(value());
        if (!s) { std::cerr << "estagio desconhecido\n"; return 64; }
        state.validated_stage = *s;
      } else if (a == "--battery") req.policy.battery_percent = std::stoi(value());
      else if (a == "--temp-c") req.policy.temp_c = std::stod(value());
      else if (a == "--battery-temp-c") req.policy.battery_temp_c = std::stod(value());
      else if (a == "--minutes") req.policy.minutes_running = std::stod(value());
      else if (a == "--refresh-hz") req.policy.refresh_hz = std::stoi(value());
      else if (a == "--charging") req.policy.charging = true;
      else if (a == "--opt-in") req.policy.opt_in = true;
      else if (a == "--sensor-broken") req.policy.sensor_ok = false;
      else if (a == "--package") req.package = value();
      else if (a == "--uid") req.uid = std::stoi(value());
      else if (a == "--game-id") req.game_id = value();
      else if (a == "--game-scope") {
        auto s = parse_game_scope(value());
        if (!s) { std::cerr << "game-scope desconhecido\n"; return 64; }
        req.game_scope = *s;
      }
      else if (a == "--user-confirmed") req.user_confirmed = true;
      else if (a == "--backup-verified") req.backup_verified = true;
      else if (a == "--stock-confirmed") req.stock_confirmed = true;
      else if (a == "--backend") backend_kind = value();
      else if (a == "--sysfs-root") sysfs_root = value();
      else if (a == "--gate-file") gate_file = value();
      else if (a == "--operation") operation_text = value();
      else if (a == "--timestamp") req.timestamp_epoch = std::stoll(value());
      else if (a == "--real-write") {
        std::cerr << "recusado: esta CLI e somente simulacao. Escrita real exige "
                     "build com VALHALLA_ALLOW_SYSFS_WRITE + gate file, no supervisor "
                     "do aparelho, apos o gate backup+stock.\n";
        return 64;
      } else {
        std::cerr << "opcao desconhecida: " << a << "\n";
        usage();
        return 64;
      }
    }
  } catch (const std::exception& e) {
    std::cerr << "erro de uso: " << e.what() << "\n";
    return 64;
  }
  if (!profile_set && operation_text.empty()) {
    std::cerr << "simulate exige --profile (ou --operation)\n";
    return 64;
  }

  AuditLog audit;

  // Single-operation authorization probe (e.g. voltage_write_v1, shell):
  // audited, never executed.
  if (!operation_text.empty()) {
    Operation op = parse_operation(operation_text);
    AuthContext ctx;
    ctx.package = req.package; ctx.uid = req.uid; ctx.operation = op;
    ctx.game_id = req.game_id; ctx.game_scope = req.game_scope;
    ctx.user_confirmed = req.user_confirmed;
    ctx.backup_verified = req.backup_verified;
    ctx.stock_confirmed = req.stock_confirmed;
    ctx.simulation = true; ctx.now_epoch = req.timestamp_epoch;
    AuthDecision auth = Allowlist::authorize(ctx);
    audit.append(req.timestamp_epoch, req.package, req.uid, to_string(op), req.game_id,
                 "", "", auth.allowed ? "simulated" : "deny",
                 auth.reasons.empty() ? "" : auth.reasons.front());
    std::cout << "{\"operation\":\"" << to_string(op) << "\",\"allowed\":"
              << (auth.allowed ? "true" : "false") << ",\"disposition\":\""
              << auth.disposition << "\",\"simulation_only\":true,\"reasons\":"
              << reasons_json(auth.reasons) << ",\"audit_chain_valid\":"
              << (audit.verify() ? "true" : "false") << "}\n";
    return auth.allowed ? 0 : 2;
  }

  std::unique_ptr<ISysfsBackend> backend;
  if (backend_kind == "fake") {
    backend = std::make_unique<FakeBackend>();
  } else if (backend_kind == "linux-dry-run") {
    // Dry-run is hard-coded here on purpose.
    backend = std::make_unique<LinuxSysfsBackend>(sysfs_root, /*dry_run=*/true, gate_file);
  } else {
    std::cerr << "backend desconhecido: " << backend_kind << "\n";
    return 64;
  }

  Supervisor supervisor(*backend, audit, state);
  SupervisorResult r;
  try {
    r = supervisor.apply(req);
  } catch (const std::exception& e) {
    std::cerr << "erro: " << e.what() << "\n";
    return 64;
  }
  const PolicyDecision& d = r.decision;
  std::cout << "{\n"
            << "  \"simulation\": true,\n"
            << "  \"backend\": \"" << backend->name() << "\",\n"
            << "  \"real_write_compiled_in\": "
            << (LinuxSysfsBackend::real_write_compiled_in() ? "true" : "false") << ",\n"
            << "  \"requested\": \"" << to_string(d.requested) << "\",\n"
            << "  \"effective\": \"" << to_string(d.effective) << "\",\n"
            << "  \"action\": \"" << to_string(d.action) << "\",\n"
            << "  \"requested_stage\": \"" << to_string(d.requested_stage) << "\",\n"
            << "  \"effective_stage\": \"" << to_string(d.effective_stage) << "\",\n"
            << "  \"cpu_prime_mhz\": " << d.cpu_prime_mhz << ",\n"
            << "  \"gpu_mhz\": " << d.gpu_mhz << ",\n"
            << "  \"fan_percent\": " << d.fan_percent << ",\n"
            << "  \"refresh_hz\": " << d.refresh_hz << ",\n"
            << "  \"voltage_policy\": \"stock_no_overvolt_v1\",\n"
            << "  \"auth_disposition\": \"" << r.auth.disposition << "\",\n"
            << "  \"applied_simulated\": " << (r.applied ? "true" : "false") << ",\n"
            << "  \"reasons\": " << reasons_json(d.reasons) << ",\n"
            << "  \"auth_reasons\": " << reasons_json(r.auth.reasons) << ",\n"
            << "  \"writes\": [";
  for (std::size_t i = 0; i < r.writes.size(); ++i) {
    if (i) std::cout << ",";
    const WriteResult& w = r.writes[i];
    std::cout << "{\"node\":\"" << to_string(w.node) << "\",\"value\":\"" << w.value
              << "\",\"ok\":" << (w.ok ? "true" : "false")
              << ",\"dry_run\":" << (w.dry_run ? "true" : "false") << "}";
  }
  std::cout << "],\n"
            << "  \"audit_entries\": " << audit.entries().size() << ",\n"
            << "  \"audit_chain_valid\": " << (audit.verify() ? "true" : "false") << ",\n"
            << "  \"summary\": \"" << json_escape(r.summary) << "\"\n}\n";

  if (!r.auth.allowed) return 2;
  if (!r.applied) return 3;
  if (d.action == PolicyAction::Blocked) return 2;
  return 0;
}
