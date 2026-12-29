#pragma once
#include <map>
#include <optional>
#include <set>
#include <string>
#include <vector>

namespace valhalla {

// Abstract sysfs backend. Logical nodes only: the real Odin 2 Portal node
// paths must come from a read-only inventory of the device (see
// docs/arquitetura.md) -- they are NOT guessed here. relative_path() is a
// provisional logical mapping under the configured root.
enum class Node {
  CpuPrimeMaxKhz, CpuPerformanceMaxKhz, CpuEfficiencyMaxKhz, GpuMaxHz, FanPercent, RefreshHz, ThermalTempMilliC
};

std::string to_string(Node node);
std::string relative_path(Node node);

struct WriteResult {
  Node node;
  std::string value;
  bool ok = false;
  bool dry_run = false;
  bool denied = false;
  std::string message;
};

class ISysfsBackend {
 public:
  virtual ~ISysfsBackend() = default;
  virtual WriteResult write(Node node, const std::string& value) = 0;
  virtual std::optional<std::string> read(Node node) = 0;
  virtual std::string name() const = 0;
  virtual bool is_dry_run() const = 0;
};

// In-memory backend for simulation/tests. Records every write.
class FakeBackend : public ISysfsBackend {
 public:
  FakeBackend();
  WriteResult write(Node node, const std::string& value) override;
  std::optional<std::string> read(Node node) override;
  std::string name() const override { return "fake"; }
  bool is_dry_run() const override { return true; }
  const std::vector<WriteResult>& writes() const { return writes_; }
  void fail_next_write() { fail_next_ = true; }
  void fail_node(Node node) { fail_nodes_.insert(node); }

 private:
  std::map<Node, std::string> values_;
  std::vector<WriteResult> writes_;
  bool fail_next_ = false;
  std::set<Node> fail_nodes_;
};

// Real-filesystem backend, dry-run BY DEFAULT: write() only records the
// intended write and touches nothing. A real write requires ALL of:
//   1. compiled with VALHALLA_ALLOW_SYSFS_WRITE (CMake option, default OFF),
//   2. dry_run explicitly set to false by the caller,
//   3. an existing gate file at gate_file_path.
// Without the compile flag, a real write is denied before any file is
// opened for writing. The simulation CLI never disables dry-run.
class LinuxSysfsBackend : public ISysfsBackend {
 public:
  explicit LinuxSysfsBackend(std::string root = "/sys", bool dry_run = true,
                             std::string gate_file_path = "");
  WriteResult write(Node node, const std::string& value) override;
  std::optional<std::string> read(Node node) override;
  std::string name() const override { return "linux-sysfs"; }
  bool is_dry_run() const override { return dry_run_; }
  const std::vector<WriteResult>& intended_writes() const { return intended_; }
  static bool real_write_compiled_in();
  // Rejects absolute paths and any ".." component (path traversal guard).
  static bool is_safe_relative_path(const std::string& path);

 private:
  std::optional<std::string> resolve(Node node) const;
  std::string root_;
  bool dry_run_;
  std::string gate_file_path_;
  std::vector<WriteResult> intended_;
};

}  // namespace valhalla
