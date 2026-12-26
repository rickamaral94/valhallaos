#include "valhalla/audit.hpp"

#include "valhalla/sha256.hpp"

namespace valhalla {

std::string json_escape(const std::string& text) {
  std::string out;
  for (char c : text) {
    switch (c) {
      case '"': out += "\\\""; break;
      case '\\': out += "\\\\"; break;
      case '\n': out += "\\n"; break;
      case '\r': out += "\\r"; break;
      case '\t': out += "\\t"; break;
      default:
        if (static_cast<unsigned char>(c) < 0x20) {
          static constexpr char kHex[] = "0123456789abcdef";
          out += "\\u00";
          out.push_back(kHex[(c >> 4) & 0xf]);
          out.push_back(kHex[c & 0xf]);
        } else {
          out.push_back(c);
        }
    }
  }
  return out;
}

std::string AuditLog::genesis_hash() { return std::string(64, '0'); }

std::string AuditLog::compute_hash(const AuditEntry& e) {
  // Length-prefixed canonical form: field boundaries cannot be forged by
  // embedding separators in a value.
  std::string canon;
  auto field = [&canon](const std::string& v) {
    canon += std::to_string(v.size());
    canon += ':';
    canon += v;
    canon += ';';
  };
  field(std::to_string(e.seq));
  field(std::to_string(e.timestamp_epoch));
  field(e.package);
  field(std::to_string(e.uid));
  field(e.operation);
  field(e.game_id);
  field(e.old_value);
  field(e.new_value);
  field(e.result);
  field(e.reason);
  field(e.prev_hash);
  return sha256_hex(canon);
}

bool AuditLog::verify(const std::vector<AuditEntry>& entries) {
  std::string prev = genesis_hash();
  for (std::size_t i = 0; i < entries.size(); ++i) {
    const AuditEntry& e = entries[i];
    if (e.seq != i) return false;
    if (e.prev_hash != prev) return false;
    if (e.hash != compute_hash(e)) return false;
    prev = e.hash;
  }
  return true;
}

const AuditEntry& AuditLog::append(std::int64_t ts, std::string package, int uid,
                                   std::string operation, std::string game_id,
                                   std::string old_value, std::string new_value,
                                   std::string result, std::string reason) {
  AuditEntry e;
  e.seq = next_seq_++;
  e.timestamp_epoch = ts;
  e.package = std::move(package);
  e.uid = uid;
  e.operation = std::move(operation);
  e.game_id = std::move(game_id);
  e.old_value = std::move(old_value);
  e.new_value = std::move(new_value);
  e.result = std::move(result);
  e.reason = std::move(reason);
  e.prev_hash = last_hash_;
  e.hash = last_hash_ = compute_hash(e);
  entries_.push_back(std::move(e));
  return entries_.back();
}

void AuditLog::resume(std::uint64_t next_seq, std::string last_hash) {
  entries_.clear();
  next_seq_ = next_seq;
  last_hash_ = std::move(last_hash);
}

std::string AuditLog::drain_json_lines() {
  std::string out = serialize_json_lines();
  entries_.clear();
  return out;
}

std::string AuditLog::serialize_json_lines() const {
  std::string out;
  for (const AuditEntry& e : entries_) {
    out += "{\"seq\":" + std::to_string(e.seq) +
           ",\"timestamp\":" + std::to_string(e.timestamp_epoch) +
           ",\"package\":\"" + json_escape(e.package) + "\"" +
           ",\"uid\":" + std::to_string(e.uid) +
           ",\"operation\":\"" + json_escape(e.operation) + "\"" +
           ",\"game_id\":\"" + json_escape(e.game_id) + "\"" +
           ",\"old_value\":\"" + json_escape(e.old_value) + "\"" +
           ",\"new_value\":\"" + json_escape(e.new_value) + "\"" +
           ",\"result\":\"" + json_escape(e.result) + "\"" +
           ",\"reason\":\"" + json_escape(e.reason) + "\"" +
           ",\"prev_hash\":\"" + e.prev_hash + "\"" +
           ",\"hash\":\"" + e.hash + "\"}\n";
  }
  return out;
}

}  // namespace valhalla
