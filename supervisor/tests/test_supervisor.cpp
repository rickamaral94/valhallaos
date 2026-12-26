// Dependency-free test harness: each CHECK is one assertion.
#include <cmath>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <string>

#include "valhalla/allowlist.hpp"
#include "valhalla/audit.hpp"
#include "valhalla/backend.hpp"
#include "valhalla/policy.hpp"
#include "valhalla/sha256.hpp"
#include "valhalla/supervisor.hpp"

using namespace valhalla;
namespace fs = std::filesystem;

static int g_checks = 0;
static int g_failures = 0;
#define CHECK(cond)                                                     \
  do {                                                                  \
    ++g_checks;                                                         \
    if (!(cond)) {                                                      \
      ++g_failures;                                                     \
      std::cerr << "FAIL " << __FILE__ << ":" << __LINE__ << ": " #cond "\n"; \
    }                                                                   \
  } while (0)

static PolicyInput oc_input() {
  PolicyInput in;
  in.requested = ProfileId::Overclock;
  in.stage = OcStageId::Oc4Max;
  in.battery_percent = 80;
  in.temp_c = 65;
  in.charging = true;
  in.opt_in = true;
  return in;
}
// OC1..OC3 already validated on this device, so OC4 may be requested.
static PolicyState validated() {
  PolicyState s;
  s.validated_stage = OcStageId::Oc3;
  return s;
}
static AuthContext auth_ctx() {
  AuthContext ctx;
  ctx.package = kSupervisorPackage;
  ctx.uid = 0;
  ctx.operation = Operation::GpuCeilingSet;
  ctx.simulation = true;
  ctx.now_epoch = 1000;
  return ctx;
}

int main() {
  // ---- SHA-256 known vectors ----
  CHECK(sha256_hex("") ==
        "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
  CHECK(sha256_hex("abc") ==
        "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");

  // ---- Profiles / stages mirror config/profiles.json ----
  CHECK(PolicyEngine::profiles().size() == 4);
  CHECK(PolicyEngine::profile(ProfileId::Eco).cpu_prime_cap_mhz == 2080);
  CHECK(PolicyEngine::profile(ProfileId::Eco).gpu_cap_mhz == 408);
  CHECK(PolicyEngine::profile(ProfileId::Balanced).cpu_prime_cap_mhz == 2720);
  CHECK(PolicyEngine::profile(ProfileId::Balanced).gpu_cap_mhz == 578);
  CHECK(PolicyEngine::profile(ProfileId::Performance).cpu_prime_cap_mhz == 3200);
  CHECK(PolicyEngine::profile(ProfileId::Performance).gpu_cap_mhz == 680);
  CHECK(PolicyEngine::profile(ProfileId::Overclock).cpu_prime_cap_mhz == 3360);
  CHECK(PolicyEngine::profile(ProfileId::Overclock).gpu_cap_mhz == 719);
  const int want_cpu[] = {3200, 3240, 3280, 3320, 3360};
  const int want_gpu[] = {680, 692, 704, 712, 719};
  const int want_min[] = {10, 10, 10, 15, 30};
  for (std::size_t i = 0; i < PolicyEngine::oc_stages().size(); ++i) {
    const OcStage& s = PolicyEngine::oc_stages()[i];
    CHECK(s.cpu_prime_mhz == want_cpu[i]);
    CHECK(s.gpu_mhz == want_gpu[i]);
    CHECK(s.min_validation_minutes == want_min[i]);
    CHECK(s.cpu_prime_mhz <= kOcCeilingPrimeMhz && s.gpu_mhz <= kOcCeilingGpuMhz);
  }
  // Fan curve is monotonic and reaches 100%.
  for (const Profile& p : PolicyEngine::profiles()) {
    CHECK(PolicyEngine::fan_percent_for(p, 200) == 100);
    CHECK(p.thermal_soft_c < p.thermal_hard_c);
    CHECK(p.thermal_hard_c <= p.thermal_abort_c);
  }

  // ---- Policy: happy paths ----
  {
    auto d = PolicyEngine::decide(oc_input(), validated());
    CHECK(d.action == PolicyAction::Allow && d.effective == ProfileId::Overclock);
    CHECK(d.cpu_prime_mhz == 3360 && d.gpu_mhz == 719 && !d.overvolt_allowed);
    CHECK(d.refresh_hz == 90 && d.fan_percent == 85);
  }
  {
    PolicyInput in; in.requested = ProfileId::Balanced; in.temp_c = 60;
    auto d = PolicyEngine::decide(in);
    CHECK(d.action == PolicyAction::Allow && d.cpu_prime_mhz == 2720 && d.refresh_hz == 60);
  }
  {
    PolicyInput in; in.requested = ProfileId::Eco; in.temp_c = 50; in.refresh_hz = 120;
    auto d = PolicyEngine::decide(in);  // 120 not an Eco option -> clamp
    CHECK(d.refresh_hz == 60 && d.action == PolicyAction::Downgrade);
  }
  {
    PolicyInput in; in.requested = ProfileId::Performance; in.battery_percent = 10;
    auto d = PolicyEngine::decide(in);
    CHECK(d.action == PolicyAction::BatteryDowngrade && d.effective == ProfileId::Balanced);
  }

  // ---- Policy: OC entry gates ----
  { auto in = oc_input(); in.opt_in = false;
    auto d = PolicyEngine::decide(in, validated());
    CHECK(d.action == PolicyAction::Blocked && d.effective == ProfileId::Performance);
    CHECK(d.cpu_prime_mhz == 3200 && d.gpu_mhz == 680); }
  { auto in = oc_input(); in.charging = false;
    CHECK(PolicyEngine::decide(in, validated()).action == PolicyAction::Blocked); }
  { auto in = oc_input(); in.battery_percent = 39;
    CHECK(PolicyEngine::decide(in, validated()).action == PolicyAction::Blocked); }
  { auto in = oc_input(); in.temp_c = 71;
    CHECK(PolicyEngine::decide(in, validated()).action == PolicyAction::Blocked); }
  { auto in = oc_input(); in.battery_temp_c = 46;
    CHECK(PolicyEngine::decide(in, validated()).action == PolicyAction::Blocked); }
  { auto in = oc_input(); in.battery_temp_c = 45; in.temp_c = 70;
    CHECK(PolicyEngine::decide(in, validated()).action == PolicyAction::Allow); }

  // ---- Policy: runtime thermal gates ----
  { auto in = oc_input(); in.minutes_running = 10; in.temp_c = 78;
    auto d = PolicyEngine::decide(in, validated());  // soft: descend one stage
    CHECK(d.action == PolicyAction::Downgrade && d.effective_stage == OcStageId::Oc3);
    CHECK(d.cpu_prime_mhz == 3320 && d.gpu_mhz == 712); }
  { auto in = oc_input(); in.minutes_running = 10; in.temp_c = 82;
    auto d = PolicyEngine::decide(in, validated());  // hard: rollback stock
    CHECK(d.action == PolicyAction::Rollback && d.effective == ProfileId::Performance);
    CHECK(d.cpu_prime_mhz == 3200 && d.gpu_mhz == 680); }
  { auto in = oc_input(); in.minutes_running = 10; in.temp_c = 85;
    auto d = PolicyEngine::decide(in, validated());  // abort: Balanced + fan 100
    CHECK(d.action == PolicyAction::ThermalAbort && d.effective == ProfileId::Balanced);
    CHECK(d.fan_percent == 100); }
  { auto in = oc_input(); in.minutes_running = 5; in.charging = false;
    CHECK(PolicyEngine::decide(in, validated()).action == PolicyAction::Rollback); }
  { auto in = oc_input(); in.minutes_running = 5; in.battery_percent = 30;
    CHECK(PolicyEngine::decide(in, validated()).action == PolicyAction::Rollback); }
  { auto in = oc_input(); in.sensor_ok = false;
    auto d = PolicyEngine::decide(in, validated());
    CHECK(d.action == PolicyAction::Fallback && d.effective == ProfileId::Balanced);
    CHECK(d.fan_percent == 100); }
  { bool threw = false;
    try { auto in = oc_input(); in.battery_percent = 101; PolicyEngine::decide(in, validated()); }
    catch (const std::invalid_argument&) { threw = true; }
    CHECK(threw); }

  // ---- Allowlist: default-deny ----
  CHECK(Allowlist::authorize(auth_ctx()).allowed);
  CHECK(Allowlist::authorize(auth_ctx()).simulation_only);
  { auto c = auth_ctx(); c.package = "com.exemplo.jogo";
    CHECK(!Allowlist::authorize(c).allowed); }  // no grant
  { auto c = auth_ctx(); c.operation = Operation::Unknown;
    CHECK(!Allowlist::authorize(c).allowed); }
  for (Operation op : {Operation::ArbitraryShell, Operation::ArbitrarySysfsWrite,
                       Operation::VoltageWriteV1, Operation::BootloaderRelock,
                       Operation::SelinuxPermissive, Operation::DisableThermalProtection}) {
    auto c = auth_ctx(); c.operation = op;
    c.backup_verified = c.stock_confirmed = true; c.simulation = false;
    CHECK(!Allowlist::authorize(c).allowed);  // denylist beats even supervisor+gate
  }
  { auto c = auth_ctx(); c.simulation = false;  // gate closed, real execution
    CHECK(!Allowlist::authorize(c).allowed); }
  { auto c = auth_ctx(); c.simulation = false;
    c.backup_verified = c.stock_confirmed = true;
    auto d = Allowlist::authorize(c);
    CHECK(d.allowed && !d.simulation_only); }
  { auto c = auth_ctx(); c.package = kSettingsPackage;
    CHECK(Allowlist::authorize(c).disposition == "allow_via_supervisor"); }
  { auto c = auth_ctx(); c.package = "com.exemplo.jogo";
    c.game_scope = GameScope::ProfileOnly;  // not user-confirmed
    CHECK(!Allowlist::authorize(c).allowed);
    c.user_confirmed = true;
    auto d = Allowlist::authorize(c);
    CHECK(d.allowed && d.disposition == "allow_via_supervisor");
    c.operation = Operation::TurnipBindMountPerApp;  // outside profile_only
    CHECK(!Allowlist::authorize(c).allowed);
    c.game_scope = GameScope::TurnipOnly;
    CHECK(Allowlist::authorize(c).allowed);
    c.operation = Operation::BackgroundFreeze;  // never in a game scope
    c.game_scope = GameScope::ProfileAndTurnip;
    CHECK(!Allowlist::authorize(c).allowed); }
  { auto c = auth_ctx(); c.package = "com.exemplo.jogo";
    c.game_scope = GameScope::ProfileOnly; c.user_confirmed = true;
    c.grant_expires_epoch = 999;  // now=1000 > expiry
    CHECK(!Allowlist::authorize(c).allowed); }
  CHECK(parse_operation("voltage_write_v1") == Operation::VoltageWriteV1);
  CHECK(parse_operation("rm_rf") == Operation::Unknown);

  // ---- Audit hash-chain ----
  {
    AuditLog log;
    log.append(100, kSupervisorPackage, 0, "gpu_ceiling_set", "", "680", "719",
               "simulated", "teste");
    log.append(101, "com.exemplo.jogo", 10123, "arbitrary_shell", "jogo", "", "",
               "deny", "denylist");
    CHECK(log.entries().size() == 2);
    CHECK(log.entries()[0].prev_hash == AuditLog::genesis_hash());
    CHECK(log.entries()[1].prev_hash == log.entries()[0].hash);
    CHECK(log.verify());
    auto tampered = log.entries();
    tampered[0].new_value = "999";  // edit history
    CHECK(!AuditLog::verify(tampered));
    auto reordered = log.entries();
    std::swap(reordered[0], reordered[1]);
    CHECK(!AuditLog::verify(reordered));
    auto truncated = log.entries();
    truncated.erase(truncated.begin());  // remove first entry
    CHECK(!AuditLog::verify(truncated));
    CHECK(log.serialize_json_lines().find("\"hash\":\"") != std::string::npos);
    CHECK(json_escape("a\"b\\c\nd") == "a\\\"b\\\\c\\nd");
  }

  // ---- Backends ----
  {
    FakeBackend fake;
    CHECK(fake.is_dry_run());
    CHECK(fake.read(Node::CpuPrimeMaxKhz).value() == "3200000");
    auto r = fake.write(Node::FanPercent, "85");
    CHECK(r.ok && r.dry_run && fake.read(Node::FanPercent).value() == "85");
    fake.fail_next_write();
    CHECK(!fake.write(Node::FanPercent, "10").ok);
    CHECK(fake.read(Node::FanPercent).value() == "85");  // unchanged on failure
  }
  {
    // Linux backend against a temp "sysfs" tree: dry-run touches nothing,
    // and (default build) a real-write attempt is denied, file unchanged.
    fs::path root = fs::temp_directory_path() / "valhalla-supervisor-test-sysfs";
    fs::remove_all(root);
    fs::create_directories(root / "valhalla");
    fs::path node_file = root / relative_path(Node::FanPercent);
    { std::ofstream out(node_file); out << "35"; }
    fs::path gate = root / "allow-write";
    { std::ofstream out(gate); out << "1"; }

    LinuxSysfsBackend dry(root.string());  // dry-run by default
    CHECK(dry.is_dry_run());
    auto r = dry.write(Node::FanPercent, "100");
    CHECK(r.ok && r.dry_run && dry.intended_writes().size() == 1);
    CHECK(dry.read(Node::FanPercent).value() == "35");  // file untouched

    LinuxSysfsBackend real_attempt(root.string(), /*dry_run=*/false, gate.string());
    auto r2 = real_attempt.write(Node::FanPercent, "100");
    if (!LinuxSysfsBackend::real_write_compiled_in()) {
      // Default build: denied before opening, even with a gate file.
      CHECK(!r2.ok && r2.denied);
      CHECK(real_attempt.read(Node::FanPercent).value() == "35");
    } else {
      std::cout << "note: VALHALLA_ALLOW_SYSFS_WRITE build; real-write denial not checked\n";
    }
    CHECK(!LinuxSysfsBackend::is_safe_relative_path("../etc/passwd"));
    CHECK(!LinuxSysfsBackend::is_safe_relative_path("/etc/passwd"));
    CHECK(!LinuxSysfsBackend::is_safe_relative_path("a/../../b"));
    CHECK(LinuxSysfsBackend::is_safe_relative_path("valhalla/fan_percent"));
    fs::remove_all(root);
  }

  // ---- Supervisor end-to-end (simulation) ----
  {
    FakeBackend fake; AuditLog audit; Supervisor sup(fake, audit, validated());
    SupervisorRequest req;
    req.policy = oc_input();
    req.timestamp_epoch = 2000;
    auto r = sup.apply(req);
    CHECK(r.applied && r.auth.allowed && r.auth.simulation_only);
    CHECK(r.writes.size() == 4);
    CHECK(fake.read(Node::CpuPrimeMaxKhz).value() == "3360000");
    CHECK(fake.read(Node::GpuMaxHz).value() == "719000000");
    CHECK(audit.entries().size() == 4 && audit.verify());
  }
  {
    // Unknown game package, no grant: denied, zero writes, still audited.
    FakeBackend fake; AuditLog audit; Supervisor sup(fake, audit, validated());
    SupervisorRequest req;
    req.policy = oc_input();
    req.package = "com.exemplo.jogo";
    req.timestamp_epoch = 2000;
    auto r = sup.apply(req);
    CHECK(!r.applied && !r.auth.allowed && r.writes.empty());
    CHECK(fake.writes().empty());
    CHECK(audit.entries().size() == 1 && audit.entries()[0].result == "deny");
    CHECK(audit.verify());
  }
  {
    // Blocked OC (no charger) applies the safe Performance-stock plan.
    FakeBackend fake; AuditLog audit; Supervisor sup(fake, audit, validated());
    SupervisorRequest req;
    req.policy = oc_input(); req.policy.charging = false;
    req.timestamp_epoch = 2000;
    auto r = sup.apply(req);
    CHECK(r.applied && r.decision.action == PolicyAction::Blocked);
    CHECK(fake.read(Node::CpuPrimeMaxKhz).value() == "3200000");
    CHECK(fake.read(Node::GpuMaxHz).value() == "680000000");
  }
  {
    // Backend failure mid-plan triggers Balanced fallback, audited.
    FakeBackend fake; AuditLog audit; Supervisor sup(fake, audit, validated());
    fake.fail_node(Node::GpuMaxHz);
    SupervisorRequest req;
    req.policy = oc_input();
    req.timestamp_epoch = 2000;
    auto r = sup.apply(req);
    CHECK(!r.applied);
    CHECK(audit.verify());
    bool saw_error = false;
    for (const auto& e : audit.entries()) if (e.result == "error") saw_error = true;
    CHECK(saw_error);
  }

  // ---- Regression: an emergency never raises a ceiling ----
  for (const Profile& p : PolicyEngine::profiles()) {
    for (bool sensor_ok : {true, false}) {
      PolicyInput in; in.requested = p.id; in.sensor_ok = sensor_ok;
      in.temp_c = p.thermal_abort_c; in.minutes_running = 5;
      auto d = PolicyEngine::decide(in);
      CHECK(d.cpu_prime_mhz <= p.cpu_prime_cap_mhz && d.gpu_mhz <= p.gpu_cap_mhz);
      CHECK(d.cpu_prime_mhz <= 2720 && d.gpu_mhz <= 578 && d.fan_percent == 100);
    }
  }
  {
    PolicyInput in; in.requested = ProfileId::Eco; in.temp_c = 82;
    auto d = PolicyEngine::decide(in);
    CHECK(d.action == PolicyAction::ThermalAbort && d.effective == ProfileId::Eco);
    CHECK(d.cpu_prime_mhz == 2080 && d.gpu_mhz == 408);
    // Same for the backend-failure fallback.
    FakeBackend fake; AuditLog audit; Supervisor sup(fake, audit);
    fake.fail_next_write();
    SupervisorRequest req; req.policy = in; req.policy.temp_c = 50;
    CHECK(!sup.apply(req).applied);
    CHECK(fake.read(Node::CpuPrimeMaxKhz).value() == "2080000");
    CHECK(fake.read(Node::FanPercent).value() == "100");
  }

  // ---- Regression: fan does not depend on the other nodes ----
  for (Node broken : {Node::CpuPrimeMaxKhz, Node::GpuMaxHz, Node::RefreshHz}) {
    FakeBackend fake; AuditLog audit; Supervisor sup(fake, audit, validated());
    fake.fail_node(broken);
    SupervisorRequest req; req.policy = oc_input();
    req.policy.temp_c = 86; req.policy.minutes_running = 5;
    auto r = sup.apply(req);
    CHECK(!r.applied && r.writes.front().node == Node::FanPercent);
    CHECK(fake.read(Node::FanPercent).value() == "100");
    if (broken != Node::CpuPrimeMaxKhz)
      CHECK(fake.read(Node::CpuPrimeMaxKhz).value() == "2720000");
    if (broken != Node::GpuMaxHz) CHECK(fake.read(Node::GpuMaxHz).value() == "578000000");
    CHECK(audit.verify());
  }
  {
    // Fan itself broken: ceilings still come down.
    FakeBackend fake; AuditLog audit; Supervisor sup(fake, audit, validated());
    fake.fail_node(Node::FanPercent);
    SupervisorRequest req; req.policy = oc_input();
    CHECK(!sup.apply(req).applied);
    CHECK(fake.read(Node::CpuPrimeMaxKhz).value() == "2720000");
    CHECK(sup.state().oc_cooldown);
  }

  // ---- Regression: caller identity and grant lifetime ----
  { auto c = auth_ctx(); c.uid = 10234;  // claims to be the supervisor
    CHECK(!Allowlist::authorize(c).allowed);
    c.uid = kSystemUid;
    CHECK(Allowlist::authorize(c).allowed); }
  for (const char* package : {kSettingsPackage, "com.exemplo.jogo"}) {
    auto c = auth_ctx(); c.package = package; c.uid = 10234;
    c.game_scope = GameScope::ProfileOnly; c.user_confirmed = true;
    c.backup_verified = c.stock_confirmed = true;
    c.simulation = false; c.game_session_active = true;
    CHECK(!Allowlist::authorize(c).allowed);  // real execution, UID not confirmed
    c.package_uid = 10999;
    CHECK(!Allowlist::authorize(c).allowed);
    c.simulation = true;
    CHECK(!Allowlist::authorize(c).allowed);  // known mismatch: denied in simulation too
    c.simulation = false; c.package_uid = 10234;
    CHECK(Allowlist::authorize(c).allowed);
  }
  { auto c = auth_ctx(); c.package = "com.exemplo.jogo"; c.uid = 10234; c.package_uid = 10234;
    c.game_scope = GameScope::ProfileOnly; c.user_confirmed = true;
    c.backup_verified = c.stock_confirmed = true; c.simulation = false;
    CHECK(!Allowlist::authorize(c).allowed);  // no deadline, no active session
    c.grant_expires_epoch = 1000 + 15 * 60;
    CHECK(Allowlist::authorize(c).allowed);
    c.grant_expires_epoch = 1000 + 15 * 60 + 1;
    CHECK(!Allowlist::authorize(c).allowed);
    c.grant_expires_epoch = 1000;  // expires exactly now
    CHECK(!Allowlist::authorize(c).allowed); }

  // ---- Regression: OC remembers heat and validation ----
  {
    auto in = oc_input();
    for (double minutes : {0.0, 5.0}) {
      in.minutes_running = minutes;
      auto d = PolicyEngine::decide(in);  // nothing validated: OC4 refused
      CHECK(d.action == PolicyAction::Blocked && d.effective == ProfileId::Performance);
    }
    in.minutes_running = 0; in.stage = OcStageId::Oc1;
    CHECK(PolicyEngine::decide(in).action == PolicyAction::Allow);
    in.stage = OcStageId::Oc2;
    CHECK(PolicyEngine::decide(in).action == PolicyAction::Blocked);
  }
  {
    FakeBackend fake; AuditLog audit; Supervisor sup(fake, audit, validated());
    auto step = [&](double temp, double minutes) {
      SupervisorRequest req; req.policy = oc_input();
      req.policy.temp_c = temp; req.policy.minutes_running = minutes;
      return sup.apply(req).decision;
    };
    CHECK(step(65, 0).effective_stage == OcStageId::Oc4Max);
    CHECK(step(80, 1).effective_stage == OcStageId::Oc3);
    CHECK(step(80, 2).effective_stage == OcStageId::Oc2);  // keeps descending
    CHECK(step(70, 3).effective_stage == OcStageId::Oc2);  // does not climb back
    CHECK(step(80, 4).effective_stage == OcStageId::Oc1);
    CHECK(step(80, 5).effective_stage == OcStageId::Oc0Stock);
    CHECK(step(80, 6).action == PolicyAction::Rollback);
    CHECK(step(77, 7).effective == ProfileId::Performance);  // cooling
    CHECK(step(66, 0).action == PolicyAction::Blocked);      // new entry, still warm
    CHECK(step(65, 8).cpu_prime_mhz == 3200);  // cooled, but same session: stock
    CHECK(step(65, 0).effective_stage == OcStageId::Oc4Max);  // new session

    CHECK(step(86, 1).effective == ProfileId::Balanced);
    CHECK(step(77, 2).effective == ProfileId::Balanced);
    // The hold also covers other profiles, and an unauthorized caller
    // reporting a low temperature cannot clear it.
    SupervisorRequest forged; forged.package = "com.exemplo.jogo";
    forged.policy.temp_c = 30;
    CHECK(!sup.apply(forged).auth.allowed && sup.state().abort_hold);
    SupervisorRequest perf; perf.policy.requested = ProfileId::Performance;
    perf.policy.temp_c = 66;
    auto held = sup.apply(perf).decision;
    CHECK(held.effective == ProfileId::Balanced && held.fan_percent == 100);
    perf.policy.temp_c = 65;
    CHECK(sup.apply(perf).decision.effective == ProfileId::Performance);
  }

  std::cout << (g_failures == 0 ? "PASS" : "FAIL") << ": " << (g_checks - g_failures)
            << "/" << g_checks << " checks\n";
  return g_failures == 0 ? 0 : 1;
}
