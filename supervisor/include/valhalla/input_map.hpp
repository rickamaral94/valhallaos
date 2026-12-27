#pragma once
#include <array>
#include <cstdint>
#include <map>
#include <optional>
#include <string>
#include <vector>

namespace valhalla {

// Turbo and buttons that touch the screen. Plain logic, no device access, so
// every rule can be tested on any computer. valhalla_input.cpp feeds it with
// the controller's events and hands the result to two virtual devices.

struct PadEvent {
  std::uint16_t type;
  std::uint16_t code;
  std::int32_t value;
};

// One finger. Coordinates go from 0 to kTouchMax on both axes, in the frame of
// the screen's natural orientation.
struct Finger {
  int slot;
  bool down;
  int x;
  int y;
};

constexpr int kTouchMax = 10000;

struct InputPlan {
  struct Point { int x, y; };
  struct Stick { int x, y, radius; };

  int rotation = 0;  // Android's Surface.ROTATION_*, 0 to 3
  int turbo_hz = 12;
  std::vector<int> turbo;      // button numbers
  std::map<int, Point> touch;  // button number -> place, as the person sees it
  std::optional<Stick> move;   // left stick: a finger held inside a circle
  std::optional<Stick> look;   // right stick: a finger that keeps dragging

  // "rot=1 hz=12 turbo=a,rb touch=x@5000:7000,y@6000:7000 move=1500:7500:900"
  // Anything unknown, repeated or out of range makes the whole request invalid.
  static std::optional<InputPlan> parse(const std::string& args, std::string* why);
  bool empty() const { return turbo.empty() && touch.empty() && !move && !look; }
};

// Axis numbers and ranges of the controller in front of us. LineageOS and the
// AYN system number the right stick and the triggers differently.
struct PadLayout {
  int right_x, right_y, left_trigger, right_trigger;
  std::map<int, std::pair<int, int>> range;  // axis -> minimum, maximum
  static PadLayout lineage();
  static PadLayout stock();
};

class InputMap {
 public:
  InputMap(InputPlan plan, PadLayout layout);

  struct Output {
    std::vector<PadEvent> pad;    // what the game's controller does
    std::vector<Finger> fingers;  // what the virtual touchscreen does
  };

  // Everything up to a SYN_REPORT. `now` in milliseconds, any origin.
  Output feed(const std::vector<PadEvent>& events, std::int64_t now);
  Output tick(std::int64_t now);
  // How long tick() can wait, -1 when nothing is moving.
  int next_tick_ms(std::int64_t now) const;
  // Lifts every finger and every held turbo button.
  Output release();
  // SELECT and START held for two seconds: the way out if the launcher died.
  bool escape(std::int64_t now) const;

 private:
  struct Button {
    bool held = false;
    std::int64_t since = 0;
    bool out = false;  // last state sent
  };
  struct Drag {
    bool down = false;
    double x = 0, y = 0;
  };
  bool turbo(int button) const;
  void press(int button, bool held, std::int64_t now);
  void settle(std::int64_t now, Output& out);
  void sticks(std::int64_t now, Output& out);
  void finger(Output& out, int slot, bool down, double x, double y) const;
  double axis(int code) const;
  bool pointing(int x_code, int y_code) const;

  InputPlan plan_;
  PadLayout layout_;
  std::map<int, Button> buttons_;
  std::map<int, int> axes_;
  std::map<int, bool> trigger_key_, trigger_deep_;
  Drag move_, look_;
  std::int64_t last_ = 0;
};

// Button numbers used in a plan, by the names the launcher sends.
std::optional<int> button_by_name(const std::string& name);

}  // namespace valhalla
