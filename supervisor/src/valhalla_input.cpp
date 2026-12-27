// valhalla-input: turbo and buttons that touch the screen. Kept apart from
// valhallad on purpose: this one handles every button press, that one the
// clocks and the fan, and neither can take the other down.
//
// While a plan is active it holds the built-in controller for itself
// (EVIOCGRAB) and shows the game a copy of it plus a virtual touchscreen. The
// kernel undoes both if this process ends, so the real controller always
// comes back. With no plan it does nothing at all.
#include <fcntl.h>
#include <linux/input.h>
#include <linux/uinput.h>
#include <poll.h>
#include <signal.h>
#include <sys/ioctl.h>
#include <unistd.h>

#include <algorithm>
#include <cerrno>
#include <cstdio>
#include <iostream>
#include <memory>
#include <string>
#include <vector>

#ifdef __ANDROID__
#include <android/log.h>
#endif

#include "local_socket.hpp"
#include "valhalla/input_map.hpp"

namespace {
using namespace valhalla;

constexpr const char* kLauncher = "org.valhallaos.launcher";
constexpr const char* kPadName = "Xbox Wireless Controller";
constexpr const char* kTouchName = "Valhalla Touch";  // Valhalla_Touch.idc
constexpr const char* kOurs = "valhalla/input";
constexpr int kFingers = 18;  // two sticks and every button

volatile sig_atomic_t g_stop = 0;
void on_signal(int) { g_stop = 1; }

void say(const std::string& text) {
#ifdef __ANDROID__
  __android_log_write(ANDROID_LOG_INFO, "valhalla-input", text.c_str());
#endif
  std::cerr << "valhalla-input: " << text << "\n";
}

std::int64_t now_ms() { return static_cast<std::int64_t>(monotonic() * 1000); }

class Fd {
 public:
  explicit Fd(int fd = -1) : fd_(fd) {}
  Fd(Fd&& o) noexcept : fd_(o.fd_) { o.fd_ = -1; }
  Fd& operator=(Fd&& o) noexcept {
    std::swap(fd_, o.fd_);
    return *this;
  }
  ~Fd() {
    if (fd_ >= 0) ::close(fd_);
  }
  int get() const { return fd_; }
  explicit operator bool() const { return fd_ >= 0; }

 private:
  int fd_;
};

bool bit(const std::vector<unsigned char>& bits, int n) {
  return (bits[static_cast<std::size_t>(n) / 8] >> (n % 8)) & 1;
}

struct Pad {
  Fd fd;
  input_id id{};
  std::vector<unsigned char> keys = std::vector<unsigned char>(KEY_MAX / 8 + 1);
  std::vector<unsigned char> axes = std::vector<unsigned char>(ABS_MAX / 8 + 1);
  std::map<int, input_absinfo> range;
  PadLayout layout = PadLayout::lineage();
};

// The built-in controller only: 045e:028e version 1234 on LineageOS,
// 2020:0112 on the AYN system. External pads are left alone.
std::optional<Pad> find_pad() {
  for (int n = 0; n < 64; ++n) {
    const std::string path = "/dev/input/event" + std::to_string(n);
    Pad pad;
    pad.fd = Fd(::open(path.c_str(), O_RDWR | O_CLOEXEC | O_NONBLOCK));
    if (!pad.fd) continue;
    char name[128] = {}, phys[128] = {};
    const int fd = pad.fd.get();
    if (::ioctl(fd, EVIOCGNAME(sizeof name - 1), name) < 0 || std::string(name) != kPadName) continue;
    if (::ioctl(fd, EVIOCGPHYS(sizeof phys - 1), phys) >= 0 && std::string(phys) == kOurs) continue;
    if (::ioctl(fd, EVIOCGID, &pad.id) < 0) continue;
    const bool lineage = pad.id.vendor == 0x045e && pad.id.product == 0x028e && pad.id.version == 0x1234;
    const bool stock = pad.id.vendor == 0x2020 && pad.id.product == 0x0112;
    if (!lineage && !stock) continue;
    if (::ioctl(fd, EVIOCGBIT(EV_KEY, pad.keys.size()), pad.keys.data()) < 0 ||
        ::ioctl(fd, EVIOCGBIT(EV_ABS, pad.axes.size()), pad.axes.data()) < 0)
      continue;
    if (stock) pad.layout = PadLayout::stock();
    for (int a = 0; a <= ABS_MAX; ++a) {
      input_absinfo info{};
      if (!bit(pad.axes, a) || ::ioctl(fd, EVIOCGABS(a), &info) < 0) continue;
      pad.range[a] = info;
      pad.layout.range[a] = {info.minimum, info.maximum};
    }
    return pad;
  }
  return std::nullopt;
}

bool emit(int fd, std::vector<input_event>& events) {
  if (events.empty()) return true;
  input_event sync{};
  sync.type = EV_SYN;
  sync.code = SYN_REPORT;
  events.push_back(sync);
  const std::size_t size = events.size() * sizeof(input_event);
  return ::write(fd, events.data(), size) == static_cast<ssize_t>(size);
}

input_event event(int type, int code, int value) {
  input_event e{};
  e.type = static_cast<std::uint16_t>(type);
  e.code = static_cast<std::uint16_t>(code);
  e.value = value;
  return e;
}

Fd create(const char* name, const input_id& id, const std::map<int, input_absinfo>& axes,
          const std::function<bool(int fd)>& more) {
  Fd fd(::open("/dev/uinput", O_WRONLY | O_CLOEXEC | O_NONBLOCK));
  if (!fd) return fd;
  uinput_setup setup{};
  setup.id = id;
  std::snprintf(setup.name, sizeof setup.name, "%s", name);
  bool ok = ::ioctl(fd.get(), UI_SET_PHYS, kOurs) == 0 && ::ioctl(fd.get(), UI_SET_EVBIT, EV_KEY) == 0 &&
            ::ioctl(fd.get(), UI_SET_EVBIT, EV_ABS) == 0 && more(fd.get());
  for (const auto& [code, info] : axes) {
    uinput_abs_setup axis{};
    axis.code = static_cast<std::uint16_t>(code);
    axis.absinfo = info;
    ok = ok && ::ioctl(fd.get(), UI_ABS_SETUP, &axis) == 0;
  }
  ok = ok && ::ioctl(fd.get(), UI_DEV_SETUP, &setup) == 0 && ::ioctl(fd.get(), UI_DEV_CREATE) == 0;
  return ok ? std::move(fd) : Fd();
}

class Session {
 public:
  // Null and a reason, or everything working.
  static std::unique_ptr<Session> start(const InputPlan& plan, std::string* why) {
    auto pad = find_pad();
    if (!pad) {
      *why = "controle embutido não encontrado";
      return nullptr;
    }
    // Taking the controller in the middle of a press would leave that button
    // stuck in the game.
    std::vector<unsigned char> down(KEY_MAX / 8 + 1);
    for (int i = 0; i < 40; ++i) {
      std::fill(down.begin(), down.end(), 0);
      if (::ioctl(pad->fd.get(), EVIOCGKEY(down.size()), down.data()) < 0) break;
      if (std::all_of(down.begin(), down.end(), [](unsigned char c) { return c == 0; })) break;
      ::usleep(20000);
    }
    auto session = std::unique_ptr<Session>(new Session(std::move(*pad), plan));
    const bool touches = !plan.touch.empty() || plan.move || plan.look;
    if (!session->create_devices(touches)) {
      *why = "o sistema não deixou criar o controle virtual";
      return nullptr;
    }
    if (::ioctl(session->pad_.fd.get(), EVIOCGRAB, 1) != 0) {
      *why = "outro programa está segurando o controle";
      return nullptr;
    }
    return session;
  }

  ~Session() {
    (void)write(map_.release());
    if (copy_) ::ioctl(copy_.get(), UI_DEV_DESTROY);
    if (touch_) ::ioctl(touch_.get(), UI_DEV_DESTROY);
    ::ioctl(pad_.fd.get(), EVIOCGRAB, 0);
  }

  int fd() const { return pad_.fd.get(); }
  int wait() const { return map_.next_tick_ms(now_ms()); }
  bool escape() const { return map_.escape(now_ms()); }
  bool tick() { return write(map_.tick(now_ms())); }

  // False when the controller went away.
  bool read() {
    input_event events[64];
    for (;;) {
      const ssize_t n = ::read(pad_.fd.get(), events, sizeof events);
      if (n < 0 && errno == EINTR) continue;
      if (n < 0) return errno == EAGAIN;
      if (n == 0) return false;
      for (std::size_t i = 0; i < static_cast<std::size_t>(n) / sizeof *events; ++i) {
        pending_.push_back({events[i].type, events[i].code, events[i].value});
        if (events[i].type != EV_SYN) continue;
        if (events[i].code == SYN_DROPPED) {
          resync();
        } else if (events[i].code == SYN_REPORT) {
          if (!write(map_.feed(pending_, now_ms()))) return false;
          pending_.clear();
        }
      }
    }
  }

 private:
  Session(Pad pad, const InputPlan& plan) : pad_(std::move(pad)), map_(plan, pad_.layout) {}

  bool create_devices(bool touches) {
    copy_ = create(kPadName, pad_.id, pad_.range, [this](int fd) {
      for (int k = 0; k <= KEY_MAX; ++k)
        if (bit(pad_.keys, k) && ::ioctl(fd, UI_SET_KEYBIT, k) != 0) return false;
      return true;
    });
    if (!copy_) return false;
    if (!touches) return true;
    input_absinfo place{}, slot{}, tracking{};
    place.maximum = kTouchMax;
    slot.maximum = kFingers - 1;
    tracking.maximum = 65535;
    input_id id{};
    id.bustype = BUS_VIRTUAL;
    touch_ = create(kTouchName, id,
                    {{ABS_MT_SLOT, slot}, {ABS_MT_TRACKING_ID, tracking},
                     {ABS_MT_POSITION_X, place}, {ABS_MT_POSITION_Y, place}},
                    [](int fd) {
                      return ::ioctl(fd, UI_SET_KEYBIT, BTN_TOUCH) == 0 &&
                             ::ioctl(fd, UI_SET_PROPBIT, INPUT_PROP_DIRECT) == 0;
                    });
    return static_cast<bool>(touch_);
  }

  // The kernel's queue overflowed: ask where everything is now.
  void resync() {
    pending_.clear();
    std::vector<unsigned char> down(KEY_MAX / 8 + 1);
    if (::ioctl(pad_.fd.get(), EVIOCGKEY(down.size()), down.data()) >= 0)
      for (int k = 0; k <= KEY_MAX; ++k)
        if (bit(pad_.keys, k)) pending_.push_back({EV_KEY, static_cast<std::uint16_t>(k), bit(down, k) ? 1 : 0});
    for (const auto& entry : pad_.range) {
      input_absinfo info{};
      if (::ioctl(pad_.fd.get(), EVIOCGABS(entry.first), &info) >= 0)
        pending_.push_back({EV_ABS, static_cast<std::uint16_t>(entry.first), info.value});
    }
  }

  bool write(const InputMap::Output& out) {
    std::vector<input_event> events;
    for (const auto& e : out.pad)
      if (e.type == EV_KEY || e.type == EV_ABS) events.push_back(event(e.type, e.code, e.value));
    if (!emit(copy_.get(), events)) return false;
    events.clear();
    if (!touch_) return true;
    for (const auto& f : out.fingers) {
      const auto slot = static_cast<std::size_t>(f.slot);
      events.push_back(event(EV_ABS, ABS_MT_SLOT, f.slot));
      if (f.down != down_[slot]) {
        next_id_ = (next_id_ + 1) & 0xffff;
        events.push_back(event(EV_ABS, ABS_MT_TRACKING_ID, f.down ? next_id_ : -1));
        down_[slot] = f.down;
      }
      if (!f.down) continue;
      events.push_back(event(EV_ABS, ABS_MT_POSITION_X, f.x));
      events.push_back(event(EV_ABS, ABS_MT_POSITION_Y, f.y));
    }
    if (events.empty()) return true;
    const bool any = std::find(down_.begin(), down_.end(), true) != down_.end();
    if (any != touching_) events.push_back(event(EV_KEY, BTN_TOUCH, any ? 1 : 0));
    touching_ = any;
    return emit(touch_.get(), events);
  }

  Pad pad_;
  InputMap map_;
  Fd copy_, touch_;
  std::vector<PadEvent> pending_;
  std::array<bool, kFingers> down_{};
  int next_id_ = 0;
  bool touching_ = false;
};

std::string answer(bool active, const std::string& error = "") {
  if (!error.empty()) return "{\"ok\":false,\"error\":\"" + error + "\"}";
  return std::string("{\"ok\":true,\"active\":") + (active ? "true" : "false") + "}";
}
}  // namespace

int main(int argc, char** argv) {
  std::string packages = "/data/system/packages.list", socket_path;
  // `--plan "turbo=a hz=10"`: runs one plan without a socket, to try it from
  // adb on a system without the launcher. Ctrl+C ends it.
  std::string plan_text;
  for (int i = 1; i + 1 < argc; i += 2) {
    const std::string key = argv[i];
    if (key == "--packages") packages = argv[i + 1];
    else if (key == "--socket") socket_path = argv[i + 1];
    else if (key == "--plan") plan_text = argv[i + 1];
    else return 2;
  }
  struct sigaction stop{};
  stop.sa_handler = on_signal;
  ::sigaction(SIGTERM, &stop, nullptr);
  ::sigaction(SIGINT, &stop, nullptr);
  ::sigaction(SIGHUP, &stop, nullptr);
  ::signal(SIGPIPE, SIG_IGN);

  std::unique_ptr<Session> session;
  auto play = [&session](const std::string& args) {
    std::string why;
    const auto plan = InputPlan::parse(args, &why);
    if (!plan) return answer(session != nullptr, why);
    session.reset();  // the old plan gives the controller back first
    session = Session::start(*plan, &why);
    say(session ? "plano ativo" : why);
    return session ? answer(true) : answer(false, why);
  };

  int listener = -1;
  if (plan_text.empty()) {
    listener = open_socket("valhalla-input", socket_path);
    if (listener < 0 || ::listen(listener, 4) != 0) {
      say("sem socket; encerrando");
      return 1;
    }
  } else {
    play(plan_text);
    if (!session) return 1;
  }

  while (!g_stop) {
    if (!plan_text.empty() && !session) return 0;
    pollfd fds[2] = {{listener, POLLIN, 0}, {session ? session->fd() : -1, POLLIN, 0}};
    if (::poll(fds, 2, session ? session->wait() : -1) < 0) continue;
    if (session) {
      bool ok = (fds[1].revents == 0 || session->read()) && session->tick();
      if (ok && session->escape()) {
        say("SELECT e START segurados: controle devolvido");
        ok = false;
      }
      if (!ok) session.reset();
    }
    if (fds[0].revents & POLLIN) {
      serve_line(listener, 2048, 0.2, [&](const std::string& line, int uid) {
        const auto launcher = uid_of(packages, kLauncher);
        if (!launcher || uid != *launcher) return answer(false, "pedido recusado: não veio do launcher");
        if (line.rfind("play ", 0) == 0) return play(line.substr(5));
        if (line == "stop") session.reset();
        else if (line != "status") return answer(false, "pedido inválido");
        return answer(session != nullptr);
      });
    }
  }
  return 0;
}
