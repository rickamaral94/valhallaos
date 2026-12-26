// valhallad: the only privileged piece of Valhalla OS. init starts it as root
// without capabilities, inside its own SELinux domain, and hands it the socket
// /dev/socket/valhallad. See rom/ and docs/supervisor-no-sistema.md.
#include <fcntl.h>
#include <poll.h>
#include <signal.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/un.h>
#include <time.h>
#include <unistd.h>

#include <cstdlib>
#include <cstring>
#include <fstream>
#include <iostream>
#include <sstream>
#include <string>

#ifdef __ANDROID__
#include <android/log.h>
#endif

#include "valhalla/daemon.hpp"

namespace {
using namespace valhalla;

volatile sig_atomic_t g_stop = 0;
void on_signal(int) { g_stop = 1; }

void say(const std::string& text) {
#ifdef __ANDROID__
  __android_log_write(ANDROID_LOG_INFO, "valhallad", text.c_str());
#else
  std::cerr << "valhallad: " << text << "\n";
#endif
}

double monotonic() {
  timespec t{};
  ::clock_gettime(CLOCK_MONOTONIC, &t);
  return static_cast<double>(t.tv_sec) + t.tv_nsec / 1e9;
}
std::int64_t wall() { return static_cast<std::int64_t>(::time(nullptr)); }

std::string slurp(const std::string& path) {
  std::ifstream in(path);
  std::ostringstream out;
  out << in.rdbuf();
  return out.str();
}

bool save(const std::string& path, const std::string& text) {
  const std::string tmp = path + ".tmp";
  int fd = ::open(tmp.c_str(), O_WRONLY | O_CREAT | O_TRUNC | O_CLOEXEC | O_NOFOLLOW, 0600);
  if (fd < 0) return false;
  bool ok = ::write(fd, text.data(), text.size()) == static_cast<ssize_t>(text.size());
  ok = ::fsync(fd) == 0 && ok;
  ok = ::close(fd) == 0 && ok;
  return ok && ::rename(tmp.c_str(), path.c_str()) == 0;
}

// PackageManager's own list: "<package> <uid> ...".
std::optional<int> uid_of(const std::string& list, const std::string& package) {
  std::ifstream in(list);
  for (std::string line; std::getline(in, line);) {
    std::istringstream words(line);
    std::string name;
    int uid;
    if (words >> name >> uid && name == package) return uid;
  }
  return std::nullopt;
}

class AuditFile {
 public:
  AuditFile(std::string path, AuditLog& log) : path_(std::move(path)), log_(log) {
    // Continue the hash chain where the last run stopped.
    std::string last;
    std::ifstream in(path_);
    for (std::string line; std::getline(in, line);)
      if (!line.empty()) last = line;
    const auto seq = last.find("{\"seq\":"), hash = last.rfind("\"hash\":\"");
    if (seq == 0 && hash != std::string::npos && last.size() >= hash + 8 + 64)
      log_.resume(std::strtoull(last.c_str() + 7, nullptr, 10) + 1, last.substr(hash + 8, 64));
  }
  void flush() {
    if (log_.entries().empty()) return;
    const std::string lines = log_.drain_json_lines();
    struct stat st{};
    if (::stat(path_.c_str(), &st) == 0 && st.st_size > kMaxBytes)
      ::rename(path_.c_str(), (path_ + ".1").c_str());
    int fd = ::open(path_.c_str(), O_WRONLY | O_CREAT | O_APPEND | O_CLOEXEC | O_NOFOLLOW, 0600);
    if (fd < 0 || ::write(fd, lines.data(), lines.size()) != static_cast<ssize_t>(lines.size()))
      say("auditoria não gravada");
    if (fd >= 0) ::close(fd);
  }

 private:
  static constexpr off_t kMaxBytes = 2 * 1024 * 1024;
  std::string path_;
  AuditLog& log_;
};

int open_socket(const std::string& path) {
  if (path.empty()) {  // created and labelled by init
    const char* fd = std::getenv("ANDROID_SOCKET_valhallad");
    return fd ? std::atoi(fd) : -1;
  }
  sockaddr_un addr{};
  addr.sun_family = AF_UNIX;
  if (path.size() >= sizeof addr.sun_path) return -1;
  std::strncpy(addr.sun_path, path.c_str(), sizeof addr.sun_path - 1);
  int fd = ::socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0);
  ::unlink(path.c_str());
  if (fd >= 0 && ::bind(fd, reinterpret_cast<sockaddr*>(&addr), sizeof addr) != 0) return -1;
  return fd;
}

void serve(int listener, Daemon& daemon, const std::string& packages) {
  int fd = ::accept4(listener, nullptr, nullptr, SOCK_CLOEXEC);
  if (fd < 0) return;
  // A silent client may hold the daemon for half a second, no more.
  timeval limit{0, 500000};
  ::setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, &limit, sizeof limit);
  ::setsockopt(fd, SOL_SOCKET, SO_SNDTIMEO, &limit, sizeof limit);
  const double deadline = monotonic() + 0.5;
  std::string line;
  char c = 0;
  while (line.size() < 512 && monotonic() < deadline && ::recv(fd, &c, 1, 0) == 1 && c != '\n')
    line += c;
  ucred peer{};
  socklen_t size = sizeof peer;
  if (c == '\n' && ::getsockopt(fd, SOL_SOCKET, SO_PEERCRED, &peer, &size) == 0) {
    const std::string reply =
        daemon.handle(line, static_cast<int>(peer.uid), uid_of(packages, kLauncherPackage),
                      monotonic(), wall()) + "\n";
    (void)::send(fd, reply.data(), reply.size(), MSG_NOSIGNAL);
  }
  ::close(fd);
}
}  // namespace

int main(int argc, char** argv) {
  std::string root = "/", data = "/data/misc/valhalla", packages = "/data/system/packages.list",
              socket_path;
  for (int i = 1; i + 1 < argc; i += 2) {  // tests only; init passes nothing
    const std::string key = argv[i];
    if (key == "--root") root = argv[i + 1];
    else if (key == "--data") data = argv[i + 1];
    else if (key == "--packages") packages = argv[i + 1];
    else if (key == "--socket") socket_path = argv[i + 1];
    else return 2;
  }

  struct sigaction stop{};
  stop.sa_handler = on_signal;  // no SA_RESTART: poll() must wake up
  ::sigaction(SIGTERM, &stop, nullptr);
  ::sigaction(SIGINT, &stop, nullptr);

  const int listener = open_socket(socket_path);
  if (listener < 0 || ::listen(listener, 4) != 0) {
    say("sem socket; encerrando");
    return 1;
  }

  PortalBackend backend(root);
  AuditLog audit;
  AuditFile audit_file(data + "/audit.jsonl", audit);
  const std::string settings_path = data + "/settings";
  std::string saved = slurp(settings_path);
  Daemon daemon(backend, audit, Settings::parse(saved));

  std::string last_problem, last_status;
  double next_tick = 0;
  while (!g_stop) {
    if (monotonic() >= next_tick) {
      daemon.tick(monotonic(), wall());
      next_tick = monotonic() + (daemon.in_session() ? 1 : backend.ready() ? 5 : 2);
    }
    if (backend.problem() != last_problem) {
      last_problem = backend.problem();
      say(last_problem.empty() ? "hardware do Portal encontrado" : last_problem);
    }
    if (const std::string text = daemon.settings().serialize(); text != saved) {
      if (save(settings_path, text)) saved = text;
      else say("configuração não gravada");
    }
    audit_file.flush();

    pollfd p{listener, POLLIN, 0};
    const double wait = std::max(0.0, next_tick - monotonic());
    if (::poll(&p, 1, static_cast<int>(wait * 1000) + 1) > 0) {
      serve(listener, daemon, packages);
      if (daemon.in_session()) next_tick = std::min(next_tick, monotonic() + 1);
    }
  }
  daemon.shutdown(monotonic(), wall());
  audit_file.flush();
  return 0;
}
