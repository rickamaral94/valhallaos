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

static PolicyInput ultra_input() {
  PolicyInput in;
  in.requested = ProfileId::Ultra;
  in.battery_percent = 80;
  in.temp_c = 65;
  in.opt_in = true;
  return in;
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

  // ---- Four modes ----
  CHECK(PolicyEngine::profiles().size() == 4);
  const Profile& perf_mode = PolicyEngine::profile(ProfileId::Performance);
  const Profile& ultra_mode = PolicyEngine::profile(ProfileId::Ultra);
  CHECK(perf_mode.cpu_prime_max_khz == 3187200 && perf_mode.gpu_max_mhz == 680);
  CHECK(ultra_mode.cpu_prime_max_khz == perf_mode.cpu_prime_max_khz);  // only the GPU changes
  CHECK(ultra_mode.cpu_performance_max_khz == perf_mode.cpu_performance_max_khz);
  CHECK(ultra_mode.gpu_max_mhz == 719);
  for (const Profile& p : PolicyEngine::profiles()) {
    CHECK(PolicyEngine::fan_percent_for(p, 200) == 100);
    CHECK(p.thermal_soft_c < p.thermal_hard_c);
    CHECK(p.thermal_hard_c <= p.thermal_abort_c);
    CHECK(parse_profile(to_string(p.id)) == p.id);
  }

  // ---- Policy: happy paths ----
  {
    auto d = PolicyEngine::decide(ultra_input());
    CHECK(d.action == PolicyAction::Allow && d.effective == ProfileId::Ultra);
    CHECK(d.cpu_prime_khz == 3187200 && d.gpu_mhz == 719);
    CHECK(d.refresh_hz == 120 && d.fan_percent == 85);
  }
  {
    PolicyInput in; in.requested = ProfileId::Balanced; in.temp_c = 60;
    auto d = PolicyEngine::decide(in);
    CHECK(d.action == PolicyAction::Allow && d.cpu_prime_khz == 2726400 && d.refresh_hz == 60);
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

  // ---- Policy: Ultra gates, at entry (blocked) and running (rollback) ----
  for (double minutes : {0.0, 5.0}) {
    auto expect_performance = [&](PolicyInput in) {
      in.minutes_running = minutes;
      auto d = PolicyEngine::decide(in);
      CHECK(d.action == (minutes > 0 ? PolicyAction::Rollback : PolicyAction::Blocked));
      CHECK(d.effective == ProfileId::Performance && d.gpu_mhz == 680);
    };
    { auto in = ultra_input(); in.battery_percent = 39; expect_performance(in); }
    { auto in = ultra_input(); in.battery_temp_c = 46; expect_performance(in); }
    { auto in = ultra_input(); in.temp_c = 78; expect_performance(in); }
  }
  for (bool charging : {false, true}) {  // Ultra also runs on battery
    auto in = ultra_input(); in.charging = charging;
    CHECK(PolicyEngine::decide(in).effective == ProfileId::Ultra);
  }
  { auto in = ultra_input(); in.opt_in = false;
    CHECK(PolicyEngine::decide(in).action == PolicyAction::Blocked); }
  { auto in = ultra_input(); in.temp_c = 71;
    CHECK(PolicyEngine::decide(in).action == PolicyAction::Blocked);
    in.minutes_running = 5;
    CHECK(PolicyEngine::decide(in).action == PolicyAction::Allow); }
  { auto in = ultra_input(); in.battery_temp_c = 45; in.temp_c = 70;
    CHECK(PolicyEngine::decide(in).action == PolicyAction::Allow); }
  { auto in = ultra_input(); in.minutes_running = 10; in.temp_c = 85;
    auto d = PolicyEngine::decide(in);  // abort: Balanced + fan 100
    CHECK(d.action == PolicyAction::ThermalAbort && d.effective == ProfileId::Balanced);
    CHECK(d.fan_percent == 100); }
  { auto in = ultra_input(); in.sensor_ok = false;
    auto d = PolicyEngine::decide(in);
    CHECK(d.action == PolicyAction::Fallback && d.effective == ProfileId::Balanced);
    CHECK(d.fan_percent == 100); }
  { bool threw = false;
    try { auto in = ultra_input(); in.battery_percent = 101; PolicyEngine::decide(in); }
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
    CHECK(fake.read(Node::CpuPrimeMaxKhz).value() == "3187200");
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
    FakeBackend fake; AuditLog audit; Supervisor sup(fake, audit);
    SupervisorRequest req;
    req.policy = ultra_input();
    req.timestamp_epoch = 2000;
    auto r = sup.apply(req);
    CHECK(r.applied && r.auth.allowed && r.auth.simulation_only);
    CHECK(r.writes.size() == 5);
    CHECK(fake.read(Node::CpuPrimeMaxKhz).value() == "3187200");
    CHECK(fake.read(Node::GpuMaxHz).value() == "719000000");
    CHECK(audit.entries().size() == 5 && audit.verify());
  }
  {
    // Unknown game package, no grant: denied, zero writes, still audited.
    FakeBackend fake; AuditLog audit; Supervisor sup(fake, audit);
    SupervisorRequest req;
    req.policy = ultra_input();
    req.package = "com.exemplo.jogo";
    req.timestamp_epoch = 2000;
    auto r = sup.apply(req);
    CHECK(!r.applied && !r.auth.allowed && r.writes.empty());
    CHECK(fake.writes().empty());
    CHECK(audit.entries().size() == 1 && audit.entries()[0].result == "deny");
    CHECK(audit.verify());
  }
  {
    // Blocked Ultra (low battery) applies the safe Performance-stock plan.
    FakeBackend fake; AuditLog audit; Supervisor sup(fake, audit);
    SupervisorRequest req;
    req.policy = ultra_input(); req.policy.battery_percent = 39;
    req.timestamp_epoch = 2000;
    auto r = sup.apply(req);
    CHECK(r.applied && r.decision.action == PolicyAction::Blocked);
    CHECK(fake.read(Node::CpuPrimeMaxKhz).value() == "3187200");
    CHECK(fake.read(Node::GpuMaxHz).value() == "680000000");
  }
  {
    // Backend failure mid-plan triggers Balanced fallback, audited.
    FakeBackend fake; AuditLog audit; Supervisor sup(fake, audit);
    fake.fail_node(Node::GpuMaxHz);
    SupervisorRequest req;
    req.policy = ultra_input();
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
      CHECK(d.cpu_prime_khz <= p.cpu_prime_max_khz && d.gpu_mhz <= p.gpu_max_mhz &&
            d.cpu_performance_khz <= p.cpu_performance_max_khz);
      CHECK(d.cpu_prime_khz <= 2726400 && d.gpu_mhz <= 550 && d.fan_percent == 100);
    }
  }
  {
    PolicyInput in; in.requested = ProfileId::Eco; in.temp_c = 82;
    auto d = PolicyEngine::decide(in);
    CHECK(d.action == PolicyAction::ThermalAbort && d.effective == ProfileId::Eco);
    CHECK(d.cpu_prime_khz == 1977600 && d.gpu_mhz == 401);
    // Same for the backend-failure fallback.
    FakeBackend fake; AuditLog audit; Supervisor sup(fake, audit);
    fake.fail_next_write();
    SupervisorRequest req; req.policy = in; req.policy.temp_c = 50;
    CHECK(!sup.apply(req).applied);
    CHECK(fake.read(Node::CpuPrimeMaxKhz).value() == "1977600");
    CHECK(fake.read(Node::FanPercent).value() == "100");
  }

  // ---- Regression: fan does not depend on the other nodes ----
  for (Node broken : {Node::CpuPrimeMaxKhz, Node::CpuPerformanceMaxKhz, Node::GpuMaxHz, Node::RefreshHz}) {
    FakeBackend fake; AuditLog audit; Supervisor sup(fake, audit);
    fake.fail_node(broken);
    SupervisorRequest req; req.policy = ultra_input();
    req.policy.temp_c = 86; req.policy.minutes_running = 5;
    auto r = sup.apply(req);
    CHECK(!r.applied && r.writes.front().node == Node::FanPercent);
    CHECK(fake.read(Node::FanPercent).value() == "100");
    if (broken != Node::CpuPrimeMaxKhz)
      CHECK(fake.read(Node::CpuPrimeMaxKhz).value() == "2726400");
    if (broken != Node::GpuMaxHz) CHECK(fake.read(Node::GpuMaxHz).value() == "550000000");
    CHECK(audit.verify());
  }
  {
    // Fan itself broken: ceilings still come down.
    FakeBackend fake; AuditLog audit; Supervisor sup(fake, audit);
    fake.fail_node(Node::FanPercent);
    SupervisorRequest req; req.policy = ultra_input();
    CHECK(!sup.apply(req).applied);
    CHECK(fake.read(Node::CpuPrimeMaxKhz).value() == "2726400");
    CHECK(sup.state().ultra_locked);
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

  // ---- Regression: Ultra remembers heat ----
  {
    FakeBackend fake; AuditLog audit; Supervisor sup(fake, audit);
    auto step = [&](double temp, double minutes) {
      SupervisorRequest req; req.policy = ultra_input();
      req.policy.temp_c = temp; req.policy.minutes_running = minutes;
      return sup.apply(req).decision;
    };
    CHECK(step(65, 0).effective == ProfileId::Ultra);
    CHECK(step(77, 1).effective == ProfileId::Ultra);
    CHECK(step(78, 2).action == PolicyAction::Rollback);
    CHECK(fake.read(Node::GpuMaxHz).value() == "680000000");
    CHECK(step(70, 3).effective == ProfileId::Performance);  // does not oscillate back
    CHECK(step(60, 4).effective == ProfileId::Performance);  // cool, but same session
    CHECK(step(66, 0).action == PolicyAction::Blocked);      // new session, still warm
    CHECK(step(65, 0).effective == ProfileId::Ultra);        // new session, cool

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
