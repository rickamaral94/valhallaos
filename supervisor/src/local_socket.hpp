#pragma once
// What valhallad and valhalla-input share: init's socket, one line per
// connection, and who is on the other end.
#include <sys/socket.h>
#include <sys/un.h>
#include <time.h>
#include <unistd.h>

#include <cstdlib>
#include <cstring>
#include <fstream>
#include <functional>
#include <optional>
#include <sstream>
#include <string>

namespace valhalla {

inline double monotonic() {
  timespec t{};
  ::clock_gettime(CLOCK_MONOTONIC, &t);
  return static_cast<double>(t.tv_sec) + t.tv_nsec / 1e9;
}

// PackageManager's own list: "<package> <uid> ...".
inline std::optional<int> uid_of(const std::string& list, const std::string& package) {
  std::ifstream in(list);
  for (std::string line; std::getline(in, line);) {
    std::istringstream words(line);
    std::string name;
    int uid;
    if (words >> name >> uid && name == package) return uid;
  }
  return std::nullopt;
}

// Empty path: the socket created and labelled by init, by its name.
inline int open_socket(const std::string& name, const std::string& path) {
  if (path.empty()) {
    std::string variable = "ANDROID_SOCKET_" + name;
    for (char& c : variable)
      if (c == '-') c = '_';  // init does the same
    const char* fd = std::getenv(variable.c_str());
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

// Answers one connection. A silent client may hold us for `patience` seconds,
// no more.
inline void serve_line(int listener, std::size_t longest, double patience,
                       const std::function<std::string(const std::string&, int uid)>& answer) {
  int fd = ::accept4(listener, nullptr, nullptr, SOCK_CLOEXEC);
  if (fd < 0) return;
  timeval limit{0, static_cast<suseconds_t>(patience * 1e6)};
  ::setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, &limit, sizeof limit);
  ::setsockopt(fd, SOL_SOCKET, SO_SNDTIMEO, &limit, sizeof limit);
  const double deadline = monotonic() + patience;
  std::string line;
  char c = 0;
  while (line.size() < longest && monotonic() < deadline && ::recv(fd, &c, 1, 0) == 1 && c != '\n') line += c;
  ucred peer{};
  socklen_t size = sizeof peer;
  if (c == '\n' && ::getsockopt(fd, SOL_SOCKET, SO_PEERCRED, &peer, &size) == 0) {
    const std::string reply = answer(line, static_cast<int>(peer.uid)) + "\n";
    (void)::send(fd, reply.data(), reply.size(), MSG_NOSIGNAL);
  }
  ::close(fd);
}

}  // namespace valhalla
