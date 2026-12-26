#pragma once
#include <cstdint>
#include <string>
#include <vector>

namespace valhalla {

// Tamper-evident audit log: every grant/operation is appended with the
// SHA-256 of the previous entry chained in. Editing, removing or
// reordering any entry breaks verify(). Fields mirror config/root.json.
struct AuditEntry {
  std::uint64_t seq = 0;
  std::int64_t timestamp_epoch = 0;
  std::string package;
  int uid = -1;
  std::string operation;
  std::string game_id;
  std::string old_value;
  std::string new_value;
  std::string result;   // allow | deny | simulated | dry_run | ok | error ...
  std::string reason;
  std::string prev_hash;
  std::string hash;
};

class AuditLog {
 public:
  static std::string genesis_hash();  // 64 zeros
  static std::string compute_hash(const AuditEntry& entry_without_hash);
  static bool verify(const std::vector<AuditEntry>& entries);

  const AuditEntry& append(std::int64_t timestamp_epoch, std::string package,
                           int uid, std::string operation, std::string game_id,
                           std::string old_value, std::string new_value,
                           std::string result, std::string reason);
  // Continues a chain stored elsewhere, and forgets what was already stored.
  void resume(std::uint64_t next_seq, std::string last_hash);
  std::string drain_json_lines();
  const std::vector<AuditEntry>& entries() const { return entries_; }
  bool verify() const { return verify(entries_); }
  std::string serialize_json_lines() const;

 private:
  std::vector<AuditEntry> entries_;
  std::uint64_t next_seq_ = 0;
  std::string last_hash_ = genesis_hash();
};

std::string json_escape(const std::string& text);

}  // namespace valhalla
