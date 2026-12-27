#include "valhalla/input_map.hpp"

#include <algorithm>
#include <cmath>
#include <cstdlib>
#include <sstream>

namespace valhalla {
namespace {

// linux/input-event-codes.h, repeated so this file builds anywhere.
constexpr int kSyn = 0, kKey = 1, kAbs = 3;
constexpr int kAbsX = 0x00, kAbsY = 0x01, kAbsZ = 0x02, kAbsRx = 0x03, kAbsRy = 0x04, kAbsRz = 0x05;
constexpr int kAbsGas = 0x09, kAbsBrake = 0x0a, kHatX = 0x10, kHatY = 0x11;
constexpr int kSelect = 0x13a, kStart = 0x13b, kTl2 = 0x138, kTr2 = 0x139;
constexpr int kUp = 0x220, kDown = 0x221, kLeft = 0x222, kRight = 0x223;

constexpr int kTurboMinHz = 5, kTurboMaxHz = 30;
constexpr int kStickTickMs = 8;
constexpr double kDeadZone = 0.15;
constexpr double kLookPerSecond = 9000;  // full stick crosses the screen in about a second
constexpr std::int64_t kEscapeMs = 2000;

const std::map<std::string, int>& names() {
  static const std::map<std::string, int> kNames = {
      {"a", 0x130}, {"b", 0x131}, {"x", 0x133}, {"y", 0x134}, {"lb", 0x136}, {"rb", 0x137},
      {"lt", kTl2}, {"rt", kTr2}, {"select", kSelect}, {"start", kStart},
      {"l3", 0x13d}, {"r3", 0x13e}, {"up", kUp}, {"down", kDown}, {"left", kLeft}, {"right", kRight}};
  return kNames;
}

bool dpad(int button) { return button >= kUp && button <= kRight; }

std::optional<int> number(const std::string& s, int low, int high) {
  if (s.empty() || s.size() > 5 || !std::all_of(s.begin(), s.end(), [](char c) { return c >= '0' && c <= '9'; }))
    return std::nullopt;
  const int v = std::atoi(s.c_str());
  return v < low || v > high ? std::nullopt : std::optional<int>(v);
}

std::vector<std::string> split(const std::string& text, char by) {
  std::vector<std::string> out(1);
  for (char c : text) {
    if (c == by) out.emplace_back();
    else out.back() += c;
  }
  return out;
}

std::optional<InputPlan::Stick> stick(const std::string& text) {
  const auto parts = split(text, ':');
  if (parts.size() != 3) return std::nullopt;
  const auto x = number(parts[0], 0, kTouchMax), y = number(parts[1], 0, kTouchMax);
  const auto r = number(parts[2], 200, kTouchMax / 2);
  if (!x || !y || !r) return std::nullopt;
  return InputPlan::Stick{*x, *y, *r};
}

// Fingers: 0 and 1 are the sticks, the buttons follow in the plan's order.
constexpr int kMoveSlot = 0, kLookSlot = 1, kFirstButtonSlot = 2;
}  // namespace

std::optional<int> button_by_name(const std::string& name) {
  const auto it = names().find(name);
  return it == names().end() ? std::nullopt : std::optional<int>(it->second);
}

std::optional<InputPlan> InputPlan::parse(const std::string& args, std::string* why) {
  InputPlan plan;
  std::istringstream words(args);
  std::vector<std::string> seen;
  auto refuse = [why](const std::string& text) {
    *why = text;
    return std::nullopt;
  };
  for (std::string word; words >> word;) {
    const auto eq = word.find('=');
    const std::string key = word.substr(0, eq);
    if (eq == std::string::npos || std::find(seen.begin(), seen.end(), key) != seen.end())
      return refuse("pedido inválido");
    seen.push_back(key);
    const std::string value = word.substr(eq + 1);
    if (key == "rot") {
      const auto r = number(value, 0, 3);
      if (!r) return refuse("rotação inválida");
      plan.rotation = *r;
    } else if (key == "hz") {
      const auto hz = number(value, kTurboMinHz, kTurboMaxHz);
      if (!hz) return refuse("velocidade do turbo inválida");
      plan.turbo_hz = *hz;
    } else if (key == "turbo") {
      for (const auto& name : split(value, ',')) {
        const auto button = button_by_name(name);
        // The d-pad is an axis to games; SELECT and START are the way out.
        if (!button || dpad(*button) || *button == kSelect || *button == kStart ||
            std::find(plan.turbo.begin(), plan.turbo.end(), *button) != plan.turbo.end())
          return refuse("turbo inválido: " + name);
        plan.turbo.push_back(*button);
      }
    } else if (key == "touch") {
      for (const auto& entry : split(value, ',')) {
        const auto parts = split(entry, '@');
        const auto place = parts.size() == 2 ? split(parts[1], ':') : std::vector<std::string>();
        const auto button = button_by_name(parts[0]);
        const auto x = place.size() == 2 ? number(place[0], 0, kTouchMax) : std::nullopt;
        const auto y = place.size() == 2 ? number(place[1], 0, kTouchMax) : std::nullopt;
        if (!button || !x || !y || !plan.touch.emplace(*button, Point{*x, *y}).second)
          return refuse("toque inválido");
      }
    } else if (key == "move" || key == "look") {
      const auto s = stick(value);
      if (!s) return refuse("analógico inválido");
      (key == "move" ? plan.move : plan.look) = s;
    } else {
      return refuse("pedido inválido");
    }
  }
  if (plan.empty()) return refuse("nada para fazer");
  return plan;
}

PadLayout PadLayout::lineage() {
  return {kAbsRx, kAbsRy, kAbsZ, kAbsRz, {}};
}
PadLayout PadLayout::stock() {
  return {kAbsZ, kAbsRz, kAbsBrake, kAbsGas, {}};
}

InputMap::InputMap(InputPlan plan, PadLayout layout) : plan_(std::move(plan)), layout_(std::move(layout)) {}

bool InputMap::turbo(int button) const {
  return std::find(plan_.turbo.begin(), plan_.turbo.end(), button) != plan_.turbo.end();
}

// -1 to 1 from the middle for sticks, 0 to 1 for triggers (their minimum is 0).
double InputMap::axis(int code) const {
  const auto value = axes_.find(code);
  const auto range = layout_.range.find(code);
  if (value == axes_.end() || range == layout_.range.end()) return 0;
  const double low = range->second.first, high = range->second.second;
  if (high <= low) return 0;
  if (low >= 0) return (value->second - low) / (high - low);
  return std::clamp((value->second - (low + high) / 2) / ((high - low) / 2), -1.0, 1.0);
}

bool InputMap::pointing(int x_code, int y_code) const {
  return std::hypot(axis(x_code), axis(y_code)) > kDeadZone;
}

void InputMap::press(int button, bool held, std::int64_t now) {
  Button& b = buttons_[button];
  if (b.held != held) b.since = now;
  b.held = held;
}

// Rotates what the person sees back to the screen's natural frame, the inverse
// of what Android does with a touchscreen.
void InputMap::finger(Output& out, int slot, bool down, double x, double y) const {
  const int px = std::clamp(static_cast<int>(std::lround(x)), 0, kTouchMax);
  const int py = std::clamp(static_cast<int>(std::lround(y)), 0, kTouchMax);
  switch (plan_.rotation) {
    case 1: out.fingers.push_back({slot, down, kTouchMax - py, px}); break;
    case 2: out.fingers.push_back({slot, down, kTouchMax - px, kTouchMax - py}); break;
    case 3: out.fingers.push_back({slot, down, py, kTouchMax - px}); break;
    default: out.fingers.push_back({slot, down, px, py});
  }
}

// Sends what changed in every button this plan takes over.
void InputMap::settle(std::int64_t now, Output& out) {
  int slot = kFirstButtonSlot;
  std::map<int, int> slots;
  for (const auto& entry : plan_.touch) slots[entry.first] = slot++;
  for (auto& [button, b] : buttons_) {
    const bool rapid = turbo(button);
    const std::int64_t half = std::max(1, 500 / plan_.turbo_hz);
    const bool on = b.held && (!rapid || ((now - b.since) / half) % 2 == 0);
    if (on == b.out) continue;
    b.out = on;
    const auto place = plan_.touch.find(button);
    if (place != plan_.touch.end()) {
      finger(out, slots[button], on, place->second.x, place->second.y);
    } else if (button == kTl2 || button == kTr2) {
      const int code = button == kTl2 ? layout_.left_trigger : layout_.right_trigger;
      const auto range = layout_.range.find(code);
      if (range != layout_.range.end())
        out.pad.push_back({kAbs, static_cast<std::uint16_t>(code), on ? range->second.second : range->second.first});
      out.pad.push_back({kKey, static_cast<std::uint16_t>(button), on ? 1 : 0});
    } else {
      out.pad.push_back({kKey, static_cast<std::uint16_t>(button), on ? 1 : 0});
    }
  }
}

void InputMap::sticks(std::int64_t now, Output& out) {
  const double seconds = std::clamp<std::int64_t>(now - last_, 0, 50) / 1000.0;
  last_ = now;
  if (plan_.move) {
    const auto& s = *plan_.move;
    const bool on = pointing(kAbsX, kAbsY);
    double dx = axis(kAbsX), dy = axis(kAbsY);
    const double length = std::max(1.0, std::hypot(dx, dy));
    dx /= length;
    dy /= length;
    if (on && !move_.down) {
      // The game takes the first contact as the middle of its own stick.
      move_ = {true, static_cast<double>(s.x), static_cast<double>(s.y)};
      finger(out, kMoveSlot, true, move_.x, move_.y);
    } else if (on) {
      const double x = s.x + dx * s.radius, y = s.y + dy * s.radius;
      if (std::lround(x) != std::lround(move_.x) || std::lround(y) != std::lround(move_.y)) {
        move_.x = x;
        move_.y = y;
        finger(out, kMoveSlot, true, x, y);
      }
    } else if (move_.down) {
      move_.down = false;
      finger(out, kMoveSlot, false, move_.x, move_.y);
    }
  }
  if (plan_.look) {
    const auto& s = *plan_.look;
    const bool on = pointing(layout_.right_x, layout_.right_y);
    if (on && !look_.down) {
      look_ = {true, static_cast<double>(s.x), static_cast<double>(s.y)};
      finger(out, kLookSlot, true, look_.x, look_.y);
    } else if (on) {
      const double x = look_.x + axis(layout_.right_x) * kLookPerSecond * seconds;
      const double y = look_.y + axis(layout_.right_y) * kLookPerSecond * seconds;
      // Out of room: lift the finger and start again from the middle.
      if (std::hypot(x - s.x, y - s.y) > s.radius || x < 0 || y < 0 || x > kTouchMax || y > kTouchMax) {
        look_.down = false;
        finger(out, kLookSlot, false, look_.x, look_.y);
      } else {
        look_.x = x;
        look_.y = y;
        finger(out, kLookSlot, true, x, y);
      }
    } else if (look_.down) {
      look_.down = false;
      finger(out, kLookSlot, false, look_.x, look_.y);
    }
  }
}

InputMap::Output InputMap::feed(const std::vector<PadEvent>& events, std::int64_t now) {
  Output out;
  auto taken = [this](int button) { return turbo(button) || plan_.touch.count(button) != 0; };
  for (const auto& e : events) {
    if (e.type == kSyn) continue;
    bool forward = true;
    if (e.type == kKey) {
      if (e.value == 2) continue;  // autorepeat
      const int button = e.code;
      const bool trigger = button == kTl2 || button == kTr2;
      forward = !taken(button);
      if (trigger) trigger_key_[button] = e.value != 0;
      if (!forward || button == kSelect || button == kStart) {
        // The console can switch triggers between axis and key at any moment:
        // either one counts.
        press(button, e.value != 0 || (trigger && trigger_deep_[button]), now);
        if (forward) buttons_[button].out = e.value != 0;
      }
    } else if (e.type == kAbs) {
      axes_[e.code] = e.value;
      if (e.code == layout_.left_trigger || e.code == layout_.right_trigger) {
        const int button = e.code == layout_.left_trigger ? kTl2 : kTr2;
        if (taken(button)) {
          forward = false;
          // Two thresholds, so a finger resting at one of them does not chatter.
          const double depth = axis(e.code);
          bool& deep = trigger_deep_[button];
          deep = depth > (deep ? 0.25 : 0.4);
          press(button, deep || trigger_key_[button], now);
        }
      } else if (e.code == kHatX || e.code == kHatY) {
        const int low = e.code == kHatX ? kLeft : kUp, high = e.code == kHatX ? kRight : kDown;
        const bool low_taken = taken(low), high_taken = taken(high);
        if (low_taken) press(low, e.value < 0, now);
        if (high_taken) press(high, e.value > 0, now);
        // Half of the axis may still belong to the game.
        if ((e.value < 0 && low_taken) || (e.value > 0 && high_taken)) {
          out.pad.push_back({kAbs, e.code, 0});
          forward = false;
        }
      } else if (((e.code == kAbsX || e.code == kAbsY) && plan_.move) ||
                 ((e.code == layout_.right_x || e.code == layout_.right_y) && plan_.look)) {
        forward = false;
      }
    }
    if (forward) out.pad.push_back(e);
  }
  settle(now, out);
  if (!move_.down && !look_.down) sticks(now, out);  // moving fingers follow the clock instead
  return out;
}

InputMap::Output InputMap::tick(std::int64_t now) {
  Output out;
  settle(now, out);
  sticks(now, out);
  return out;
}

int InputMap::next_tick_ms(std::int64_t now) const {
  if (move_.down || look_.down || (plan_.look && pointing(layout_.right_x, layout_.right_y))) return kStickTickMs;
  int wait = -1;
  auto sooner = [&wait](std::int64_t ms) { wait = wait < 0 ? static_cast<int>(ms) : std::min<int>(wait, static_cast<int>(ms)); };
  for (const auto& [button, b] : buttons_) {
    if (!b.held) continue;
    if (turbo(button)) {
      const std::int64_t half = std::max(1, 500 / plan_.turbo_hz);
      sooner(half - (now - b.since) % half);
    } else if (button == kSelect || button == kStart) {
      sooner(std::max<std::int64_t>(1, std::min<std::int64_t>(100, kEscapeMs - (now - b.since))));
    }
  }
  return wait;
}

InputMap::Output InputMap::release() {
  Output out;
  for (auto& entry : buttons_) entry.second.held = false;
  settle(last_, out);
  if (move_.down) finger(out, kMoveSlot, false, move_.x, move_.y);
  if (look_.down) finger(out, kLookSlot, false, look_.x, look_.y);
  move_.down = look_.down = false;
  return out;
}

bool InputMap::escape(std::int64_t now) const {
  const auto select = buttons_.find(kSelect), start = buttons_.find(kStart);
  return select != buttons_.end() && start != buttons_.end() && select->second.held && start->second.held &&
         now - std::max(select->second.since, start->second.since) >= kEscapeMs;
}

}  // namespace valhalla
