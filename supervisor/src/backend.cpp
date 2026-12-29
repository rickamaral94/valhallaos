#include "valhalla/backend.hpp"

#include <fcntl.h>
#include <unistd.h>

#include <cerrno>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <stdexcept>

namespace valhalla {
namespace fs = std::filesystem;

std::string to_string(Node node) {
  switch (node) {
    case Node::CpuPrimeMaxKhz: return "cpu_prime_max_khz";
    case Node::CpuPerformanceMaxKhz: return "cpu_performance_max_khz";
    case Node::CpuEfficiencyMaxKhz: return "cpu_efficiency_max_khz";
    case Node::GpuMaxHz: return "gpu_max_hz";
    case Node::FanPercent: return "fan_percent";
    case Node::RefreshHz: return "refresh_hz";
    case Node::ThermalTempMilliC: return "thermal_temp_millic";
  }
  return "unknown";
}
// Provisional logical mapping only. Real node paths come from the
// read-only device inventory; do not treat these as Odin 2 Portal paths.
std::string relative_path(Node node) { return "valhalla/" + to_string(node); }

// ---- FakeBackend -------------------------------------------------------
FakeBackend::FakeBackend() {
  values_[Node::CpuPrimeMaxKhz] = "3187200";
  values_[Node::CpuPerformanceMaxKhz] = "2803200";
  values_[Node::CpuEfficiencyMaxKhz] = "2016000";
  values_[Node::GpuMaxHz] = "680000000";
  values_[Node::FanPercent] = "35";
  values_[Node::RefreshHz] = "60";
  values_[Node::ThermalTempMilliC] = "65000";
}
WriteResult FakeBackend::write(Node node, const std::string& value) {
  WriteResult r{node, value, false, true, false, ""};
  if (fail_next_ || fail_nodes_.count(node)) {
    fail_next_ = false;
    r.message = "fake backend: falha injetada";
  } else {
    values_[node] = value;
    r.ok = true;
    r.message = "fake backend: registrado (simulacao)";
  }
  writes_.push_back(r);
  return r;
}
std::optional<std::string> FakeBackend::read(Node node) {
  auto it = values_.find(node);
  if (it == values_.end()) return std::nullopt;
  return it->second;
}

// ---- LinuxSysfsBackend -------------------------------------------------
LinuxSysfsBackend::LinuxSysfsBackend(std::string root, bool dry_run,
                                     std::string gate_file_path)
    : root_(std::move(root)), dry_run_(dry_run),
      gate_file_path_(std::move(gate_file_path)) {
  if (root_.empty()) throw std::invalid_argument("sysfs root vazio");
}

bool LinuxSysfsBackend::real_write_compiled_in() {
#ifdef VALHALLA_ALLOW_SYSFS_WRITE
  return true;
#else
  return false;
#endif
}

bool LinuxSysfsBackend::is_safe_relative_path(const std::string& path) {
  if (path.empty()) return false;
  fs::path p(path);
  if (p.is_absolute() || p.has_root_name()) return false;
  for (const auto& part : p) {
    if (part == "..") return false;
  }
  return true;
}

std::optional<std::string> LinuxSysfsBackend::resolve(Node node) const {
  std::string rel = relative_path(node);
  if (!is_safe_relative_path(rel)) return std::nullopt;
  fs::path root = fs::path(root_).lexically_normal();
  fs::path full = (root / rel).lexically_normal();
  // The resolved path must stay under the configured root.
  std::string root_s = root.string();
  std::string full_s = full.string();
  if (full_s.rfind(root_s, 0) != 0) return std::nullopt;
  if (full_s.size() > root_s.size() && full_s[root_s.size()] != '/') return std::nullopt;
  return full_s;
}

std::optional<std::string> LinuxSysfsBackend::read(Node node) {
  auto path = resolve(node);
  if (!path) return std::nullopt;
  std::ifstream in(*path);
  if (!in) return std::nullopt;
  std::string value;
  std::getline(in, value);
  return value;
}

WriteResult LinuxSysfsBackend::write(Node node, const std::string& value) {
  WriteResult r{node, value, false, dry_run_, false, ""};
  if (dry_run_) {
    // Default path: record intent, touch nothing on the filesystem.
    r.ok = true;
    r.message = "dry-run: escrita apenas registrada, nada tocado";
    intended_.push_back(r);
    return r;
  }
  // Real write: compile flag first. Without it we deny before opening
  // anything for writing -- the gate file alone never enables a write.
#ifndef VALHALLA_ALLOW_SYSFS_WRITE
  r.denied = true;
  r.message = "negado: build sem VALHALLA_ALLOW_SYSFS_WRITE (escrita real nao compilada)";
  return r;
#else
  std::error_code ec;
  if (gate_file_path_.empty() || !fs::is_regular_file(gate_file_path_, ec)) {
    r.denied = true;
    r.message = "negado: gate file ausente (" + gate_file_path_ + ")";
    return r;
  }
  auto path = resolve(node);
  if (!path) {
    r.denied = true;
    r.message = "negado: caminho fora da raiz sysfs configurada";
    return r;
  }
  // Plain syscalls: sysfs reports a rejected value through write(2) itself,
  // which a buffered stream would only see after we had said "ok". No O_CREAT:
  // a missing node is an error, not a new file.
  int fd = ::open(path->c_str(), O_WRONLY | O_TRUNC | O_CLOEXEC);
  if (fd < 0) {
    r.message = std::string("erro ao abrir no sysfs para escrita: ") + std::strerror(errno);
    return r;
  }
  ssize_t n;
  do {
    n = ::write(fd, value.data(), value.size());
  } while (n < 0 && errno == EINTR);
  const int write_errno = n < 0 ? errno : 0;
  const bool closed = ::close(fd) == 0;
  r.ok = n == static_cast<ssize_t>(value.size()) && closed;
  r.message = r.ok ? "escrita real realizada"
                   : "erro durante escrita sysfs: " +
                         std::string(write_errno ? std::strerror(write_errno)
                                                 : "escrita incompleta");
  return r;
#endif
}

}  // namespace valhalla
