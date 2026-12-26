#pragma once
#include <cstdint>
#include <optional>
#include <string>
#include <vector>

namespace valhalla {

// Mirrors config/root.json + docs/root-controlado.md: default-deny,
// one privileged supervisor, games never get direct su.
enum class Operation {
  CpuCeilingSet, GpuCeilingSet, FanCurveSet, RefreshRateSet, ThermalRead,
  BackgroundFreeze, TurnipBindMountPerApp,
  // Denylist:
  ArbitraryShell, ArbitrarySysfsWrite, VoltageWriteV1, BootloaderRelock,
  SelinuxPermissive, DisableThermalProtection,
  Unknown
};
enum class GameScope { None, ProfileOnly, TurnipOnly, ProfileAndTurnip };

std::string to_string(Operation op);
std::string to_string(GameScope scope);
Operation parse_operation(const std::string& text);  // unknown -> Unknown (denied)
std::optional<GameScope> parse_game_scope(const std::string& text);
bool is_denylisted(Operation op);
bool is_allowlisted(Operation op);

inline constexpr const char* kSupervisorPackage = "org.valhallaos.supervisor";
inline constexpr const char* kSettingsPackage = "org.valhallaos.settings";
inline constexpr const char* kLauncherPackage = "org.valhallaos.launcher";
inline constexpr int kTemporaryGrantMinutesMax = 15;
inline constexpr int kRootUid = 0;
inline constexpr int kSystemUid = 1000;

struct AuthContext {
  std::string package;
  int uid = -1;                    // from the kernel/Binder, never from the client
  // UID that PackageManager reports for `package`. Must match `uid`; required
  // for real execution of anything but the supervisor itself.
  std::optional<int> package_uid;
  Operation operation = Operation::Unknown;
  std::string game_id;
  GameScope game_scope = GameScope::None;
  bool user_confirmed = false;
  bool backup_verified = false;    // execution gate, part 1
  bool stock_confirmed = false;    // execution gate, part 2 (stock AYN)
  bool simulation = true;          // simulation never executes for real
  std::int64_t now_epoch = 0;
  // A game grant lives either until a deadline (manual grant, at most
  // kTemporaryGrantMinutesMax ahead) or while its game session is active.
  std::optional<std::int64_t> grant_expires_epoch;
  bool game_session_active = false;
};

struct AuthDecision {
  bool allowed = false;
  bool simulation_only = false;    // allowed, but only as dry-run/simulation
  std::string disposition;         // allow | allow_via_supervisor | deny
  std::vector<std::string> reasons;
};

class Allowlist {
 public:
  static AuthDecision authorize(const AuthContext& ctx);
};

}  // namespace valhalla
