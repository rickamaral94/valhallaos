# Valhalla OS on the AYN Odin 2 Portal

Status report, 30 December 2026. Valhalla OS is an independent hobby project. It is not
affiliated with or endorsed by AYN, Qualcomm or LineageOS.

It turns the Odin 2 Portal into a console: a gamepad-first home screen and a small power
service on top of the official LineageOS 24 (Android 17) build for `odin2portal`.
**Version 0.41.0 runs on one Odin 2 Portal Pro.** Every number below comes from that single unit.

| Lock screen | Controller test |
|---|---|
| ![Lock screen](imagens/lock-screen.png) | ![Controller test](imagens/controller-test.png) |

## What we built

- **Launcher** (Kotlin, Compose): game library, settings, Wi-Fi and Bluetooth pages, power menu,
  volume bar and lock screen, all usable with the controller.
- **Four power modes**, chosen globally or per game: Eco (GPU up to 401 MHz), Balanced (550),
  Performance (680, the stock maximum) and Ultra (692, per game only). Modes set a ceiling, not a
  fixed clock.
- **Fan**: automatic, or a custom curve that can only add cooling to the kernel's own.
- **In-game tools**: performance panel, side menu, turbo and touch mapping.
- **Controller test**: 22 buttons, both sticks and the triggers, including M1 and M2.
- **Stick lights, OLED burn-in protection and a streaming mode** (120 Hz and low-latency Wi-Fi).
- **Power service** (`valhallad`, C++): the launcher asks for a mode and the service writes only to an
  allow-list of CPU, GPU, fan, light and sensor files. SELinux stays enforcing.
- **Installer** that adds Valhalla to the unmodified LineageOS image and checks device, build,
  checksums and battery before writing.

## GPU clock findings

Measured on the stock AYN firmware, except where noted. "Collapse" means about 1 FPS in a scene
that normally runs at 48 to 50 FPS.

| GPU clock | Result |
|---|---|
| 680 MHz (stock) | 49.3 to 49.9 FPS |
| 692 MHz | Works: 49.8 to 50.1 FPS, about 1% more; +1.76% in a pure compute test |
| 700 and 706 MHz | Collapse |
| 719 MHz | Collapse, also with one extra voltage level |

- The collapse happened with the GPU as cool as 41 to 46 °C, so heat does not explain it.
- The GPU clock generator was locked at the right frequency each time. In a later 700 MHz test the
  cycle counter showed about 19.2 MHz, the reference clock.
- Turning off the GPU's adaptive clocking (ACD) did not help at 700 MHz.
- Our reading, **not proven**: a limit in the chip between 692 and 700 MHz.
- 692 MHz also runs on LineageOS 24, where it is limited to Ultra.

The gain is small. In most games it will not be noticeable. We do not recommend raising the voltage.

## Other observations on the stock firmware

- In a scene capped near 40 FPS, High Performance used about 6% more power than Performance
  (8.11 W against 7.68 W) with the same frame rate.
- Selecting the top performance mode also moved the fan to its fastest setting, even with the chip at 25 °C.
- During a 6-minute Ultra run the hottest CPU sensor peaked at 93.9 °C and the GPU at 71.4 °C.

## Working on Android 17

- Boots to the launcher, with no launcher crash logged after the 0.41.0 update.
- Lock screen after a restart and after waking the screen, controller test page, fan and power modes.
- The owner confirmed sound and buttons on plain LineageOS.
- Moonlight started from the launcher switched the screen to 120 Hz and back to 60 Hz on exit.
- 160 automated launcher tests: 154 passed, 6 skipped, none failed.

## Not tested yet

- Battery life per hour and long sessions under heat.
- Every physical button in the new controller test; TV output over USB-C.
- Streaming latency.
- Full restoration with AYN's firmware package. We have not needed it.
- Any second unit. Another Odin 2 Portal may behave differently.

## Questions for AYN

1. Is there a factory limit on the QCS8550 GPU above 680 MHz in the Portal?
2. Is there a recommended fan curve and a safe temperature limit for long sessions?
3. Can you share documentation for the fan, stick lights and stick calibration, so that
   community systems can match the stock behaviour?

## Source

- `android/launcher`: launcher. `supervisor`: power service. `rom/package`: installer and SELinux rules.
- `docs/odin2portal`: measurement logs, in Portuguese.

No AYN firmware image, key or device identifier is included in this repository.
