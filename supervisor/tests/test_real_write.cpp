// Exercises the real write path (compiled in for this binary only) against a
// temporary directory. Never touches /sys.
#include <unistd.h>

#include <filesystem>
#include <fstream>
#include <iostream>
#include <string>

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

int main() {
  const fs::path root =
      fs::temp_directory_path() / ("valhalla-realwrite-" + std::to_string(::getpid()));
  fs::create_directories(root / "valhalla");
  const Node nodes[] = {Node::CpuPrimeMaxKhz, Node::CpuPerformanceMaxKhz, Node::CpuEfficiencyMaxKhz, Node::GpuMaxHz, Node::FanPercent, Node::RefreshHz};
  for (Node n : nodes) std::ofstream(root / relative_path(n)) << "0";
  const fs::path gate = root / "allow-write";
  std::ofstream(gate) << "1";

  LinuxSysfsBackend backend(root.string(), /*dry_run=*/false, gate.string());
  CHECK(LinuxSysfsBackend::real_write_compiled_in() && !backend.is_dry_run());

  // A simulated request must not reach a backend that really writes, not even
  // when the backup/stock gate is open.
  for (bool gate_open : {false, true}) {
    AuditLog audit; Supervisor sup(backend, audit);
    SupervisorRequest req;
    req.simulation = true;
    req.backup_verified = req.stock_confirmed = gate_open;
    auto r = sup.apply(req);
    CHECK(!r.applied && !r.auth.allowed && r.writes.empty());
    CHECK(audit.entries().size() == 1 && audit.entries()[0].result == "deny");
    for (Node n : nodes) CHECK(backend.read(n).value() == "0");
  }
  {
    // Real request: refused with the gate closed, written with it open.
    AuditLog audit; Supervisor sup(backend, audit);
    SupervisorRequest req;
    req.simulation = false;
    CHECK(!sup.apply(req).auth.allowed && backend.read(Node::FanPercent).value() == "0");
    req.backup_verified = req.stock_confirmed = true;
    CHECK(sup.apply(req).applied);
    CHECK(backend.read(Node::CpuPrimeMaxKhz).value() == "2726400");
    CHECK(backend.read(Node::FanPercent).value() == "55");
  }
  {
    // A write rejected by the kernel is an error, not a success.
    const fs::path node = root / relative_path(Node::GpuMaxHz);
    fs::remove(node);
    if (fs::exists("/dev/full")) {
      fs::create_symlink("/dev/full", node);
      auto r = backend.write(Node::GpuMaxHz, "680000000");
      CHECK(!r.ok && !r.message.empty());
      fs::remove(node);
    }
    // A missing node is an error and is not created.
    CHECK(!backend.write(Node::GpuMaxHz, "680000000").ok && !fs::exists(node));
  }
  fs::remove_all(root);

  std::cout << (g_failures == 0 ? "PASS" : "FAIL") << ": " << (g_checks - g_failures) << "/"
            << g_checks << " checks\n";
  return g_failures == 0 ? 0 : 1;
}
