// Turbo and touch, with made-up time and a made-up controller.
#include <iostream>
#include <string>

#include "valhalla/input_map.hpp"

using namespace valhalla;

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

constexpr int kA = 0x130, kB = 0x131, kX = 0x133, kSelect = 0x13a, kStart = 0x13b;

static PadLayout pad() {
  PadLayout l = PadLayout::lineage();
  for (int a : {0, 1, 3, 4}) l.range[a] = {-1000, 1000};
  for (int a : {2, 5}) l.range[a] = {0, 1000};
  for (int a : {0x10, 0x11}) l.range[a] = {-1, 1};
  return l;
}
static InputMap map(const std::string& args, PadLayout layout = pad()) {
  std::string why;
  auto plan = InputPlan::parse(args, &why);
  if (!plan) {
    std::cerr << "plano recusado: " << args << ": " << why << "\n";
    ++g_failures;
    plan = InputPlan{};
  }
  return InputMap(*plan, layout);
}
static PadEvent key(int code, int value) { return {1, static_cast<std::uint16_t>(code), value}; }
static PadEvent axis(int code, int value) { return {3, static_cast<std::uint16_t>(code), value}; }

static void turbo_repeats_only_while_held() {
  InputMap m = map("turbo=a hz=10");
  auto out = m.feed({key(kA, 1), key(kB, 1)}, 1000);
  CHECK(out.pad.size() == 2);  // B passes, A is pressed at once
  int presses = 1, state = 1;
  for (int t = 1001; t < 2000; ++t)
    for (const auto& e : m.tick(t).pad) {
      CHECK(e.code == kA && e.value != state);
      state = e.value;
      presses += e.value;
    }
  CHECK(presses == 10);
  CHECK(m.next_tick_ms(2000) > 0 && m.next_tick_ms(2000) <= 50);
  out = m.feed({key(kA, 0)}, 2010);
  CHECK(out.pad.size() == 1 && out.pad[0].value == 0);
  CHECK(m.tick(2500).pad.empty() && m.next_tick_ms(2500) == -1);
}

static void a_mapped_button_touches_and_the_game_does_not_see_it() {
  InputMap m = map("rot=0 touch=x@5000:7000,rt@9000:8000");
  auto out = m.feed({key(kX, 1)}, 10);
  CHECK(out.pad.empty() && out.fingers.size() == 1);
  CHECK(out.fingers[0].down && out.fingers[0].x == 5000 && out.fingers[0].y == 7000);
  out = m.feed({axis(5, 900), key(0x139, 1)}, 20);  // the trigger has an axis and a key
  CHECK(out.pad.empty() && out.fingers.size() == 1 && out.fingers[0].x == 9000);
  const int second = out.fingers[0].slot;
  CHECK(m.feed({axis(5, 300)}, 25).fingers.empty());  // still past the lower threshold
  CHECK(m.feed({key(0x139, 0)}, 28).fingers.empty());  // the axis still holds it
  out = m.feed({axis(5, 100)}, 30);
  CHECK(out.fingers.size() == 1 && !out.fingers[0].down && out.fingers[0].slot == second);
  CHECK(m.feed({key(0x139, 1)}, 40).fingers.size() == 1);  // triggers switched to digital
  CHECK(m.feed({key(0x139, 0)}, 50).fingers.size() == 1);
  out = m.release();
  CHECK(out.fingers.size() == 1 && !out.fingers[0].down);
  CHECK(m.release().fingers.empty());
}

static void turbo_works_on_touches_and_triggers() {
  InputMap m = map("turbo=x hz=10 touch=x@1:2");
  CHECK(m.feed({key(kX, 1)}, 0).fingers.size() == 1);
  auto out = m.tick(50);
  CHECK(out.fingers.size() == 1 && !out.fingers[0].down);
  InputMap t = map("turbo=rt hz=10");
  out = t.feed({axis(5, 1000)}, 0);
  CHECK(out.pad.size() == 2 && out.pad[0].code == 5 && out.pad[0].value == 1000);
  out = t.tick(50);
  CHECK(out.pad.size() == 2 && out.pad[0].value == 0);
}

static void touches_follow_the_rotation() {
  // Android turns a natural (x, y) into (y, max - x) at 90° and so on; what
  // comes out here must land back on 2000:3000.
  struct { int rot, x, y; } want[] = {{0, 2000, 3000}, {1, 7000, 2000}, {2, 8000, 7000}, {3, 3000, 8000}};
  for (const auto& w : want) {
    InputMap m = map("rot=" + std::to_string(w.rot) + " touch=a@2000:3000");
    const auto f = m.feed({key(kA, 1)}, 0).fingers.at(0);
    CHECK(f.x == w.x && f.y == w.y);
    int x = f.x, y = f.y;
    if (w.rot == 1) { x = f.y; y = kTouchMax - f.x; }
    if (w.rot == 2) { x = kTouchMax - f.x; y = kTouchMax - f.y; }
    if (w.rot == 3) { x = kTouchMax - f.y; y = f.x; }
    CHECK(x == 2000 && y == 3000);
  }
}

static void the_left_stick_is_a_finger_in_a_circle() {
  InputMap m = map("move=2000:7000:1000");
  auto out = m.feed({axis(0, 100)}, 0);  // resting stick
  CHECK(out.fingers.empty() && out.pad.empty());
  out = m.feed({axis(0, 1000), axis(1, 1000)}, 10);
  CHECK(out.fingers.size() == 1 && out.fingers[0].x == 2000 && out.fingers[0].y == 7000);  // middle first
  out = m.tick(18);
  CHECK(out.fingers.size() == 1 && out.fingers[0].x == 2707 && out.fingers[0].y == 7707);  // on the edge
  CHECK(m.tick(26).fingers.empty());  // not moving: nothing to say
  m.feed({axis(0, 0), axis(1, 0)}, 30);
  out = m.tick(34);
  CHECK(out.fingers.size() == 1 && !out.fingers[0].down);
  CHECK(m.next_tick_ms(40) == -1);
  CHECK(m.feed({axis(3, 500)}, 50).pad.size() == 1);  // the other stick is the game's
}

static void the_right_stick_keeps_dragging() {
  InputMap m = map("look=7000:5000:1500");
  m.feed({axis(3, 1000)}, 0);
  int downs = 1, ups = 0, last = 7000;
  for (int t = 8; t <= 2000; t += 8)
    for (const auto& f : m.tick(t).fingers) {
      if (f.down && last < 0) ++downs;
      if (f.down) {
        CHECK(f.x >= 7000 && f.x <= 8500 && f.y == 5000);
        CHECK(last < 0 || f.x > last);
      } else {
        ++ups;
      }
      last = f.down ? f.x : -1;
    }
  CHECK(ups >= 8 && downs >= ups);
  // The AYN system numbers the same stick 2 and 5.
  PadLayout stock = PadLayout::stock();
  for (int a : {0, 1, 2, 5}) stock.range[a] = {-1000, 1000};
  InputMap s = map("look=7000:5000:1500", stock);
  CHECK(s.feed({axis(2, 1000)}, 0).fingers.size() == 1);
}

static void half_of_the_dpad_can_be_mapped() {
  InputMap m = map("touch=left@100:100");
  auto out = m.feed({axis(0x10, -1)}, 0);
  CHECK(out.fingers.size() == 1 && out.pad.size() == 1 && out.pad[0].value == 0);
  out = m.feed({axis(0x10, 1)}, 10);
  CHECK(out.fingers.size() == 1 && !out.fingers[0].down && out.pad.size() == 1 && out.pad[0].value == 1);
  out = m.feed({axis(0x10, 0)}, 20);
  CHECK(out.fingers.empty() && out.pad.size() == 1 && out.pad[0].value == 0);
}

static void select_and_start_give_the_controller_back() {
  InputMap m = map("turbo=a");
  CHECK(m.feed({key(kSelect, 1), key(kStart, 1)}, 0).pad.size() == 2);  // the game sees them once
  CHECK(!m.escape(1900) && m.next_tick_ms(1000) > 0 && m.escape(2000));
  CHECK(m.feed({key(kStart, 0)}, 2100).pad.size() == 1 && !m.escape(9000));
}

static void nonsense_is_refused() {
  for (const char* bad :
       {"", "rot=1", "turbo=", "turbo=z", "turbo=a,a", "turbo=up", "turbo=start", "turbo=a hz=31", "turbo=a hz=4",
        "turbo=a rot=4", "touch=a", "touch=a@1", "touch=a@1:10001", "touch=a@-1:1", "touch=a@1:1,a@2:2",
        "move=1:1", "move=1:1:100", "move=1:1:5001", "turbo=a turbo=b", "turbo=a path=/dev/x", "turbo"}) {
    std::string why;
    CHECK(!InputPlan::parse(bad, &why) && !why.empty());
  }
}

int main() {
  turbo_repeats_only_while_held();
  a_mapped_button_touches_and_the_game_does_not_see_it();
  turbo_works_on_touches_and_triggers();
  touches_follow_the_rotation();
  the_left_stick_is_a_finger_in_a_circle();
  the_right_stick_keeps_dragging();
  half_of_the_dpad_can_be_mapped();
  select_and_start_give_the_controller_back();
  nonsense_is_refused();
  std::cout << (g_failures == 0 ? "PASS" : "FAIL") << ": " << (g_checks - g_failures) << "/" << g_checks
            << " checks\n";
  return g_failures == 0 ? 0 : 1;
}
