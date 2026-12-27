"""The real valhallad process, through its socket, on a fake Portal."""
import hashlib
import json
import os
import signal
import socket
import subprocess
import sys
import tempfile
import time
from pathlib import Path


def put(root: Path, path: str, value) -> None:
    f = root / path
    f.parent.mkdir(parents=True, exist_ok=True)
    f.write_text(f"{value}\n")


def ask(sock: Path, line: str, end: bytes = b"\n") -> str:
    with socket.socket(socket.AF_UNIX) as s:
        s.settimeout(3)
        s.connect(str(sock))
        s.sendall(line.encode() + end)
        return s.makefile().readline()


def main(binary: str) -> None:
    with tempfile.TemporaryDirectory() as tmp:
        root, data, sock = Path(tmp, "root"), Path(tmp, "data"), Path(tmp, "s")
        data.mkdir()
        for n, khz in ((0, 2016000), (3, 2803200), (7, 3187200)):
            put(root, f"sys/devices/system/cpu/cpufreq/policy{n}/scaling_max_freq", khz)
        put(root, "sys/class/kgsl/kgsl-3d0/freq_table_mhz", "719 680 550 401")
        put(root, "sys/class/kgsl/kgsl-3d0/max_clock_mhz", 719)
        for n, kind in enumerate(("cpu-1-9", "gpuss-0", "usb-therm")):
            put(root, f"sys/class/thermal/thermal_zone{n}/type", kind)
            put(root, f"sys/class/thermal/thermal_zone{n}/temp", 40000)
        for name, value in (("type", "pwm-fan"), ("max_state", 8), ("cur_state", 0)):
            put(root, f"sys/class/thermal/cooling_device3/{name}", value)
        for name, value in (("capacity", 80), ("temp", 300), ("status", "Charging")):
            put(root, f"sys/class/power_supply/battery/{name}", value)
        packages = Path(tmp, "packages.list")
        packages.write_text(f"org.valhallaos.launcher2 1 0\norg.valhallaos.launcher {os.getuid()} 0 /data\n")
        gpu = root / "sys/class/kgsl/kgsl-3d0/max_clock_mhz"

        def start():
            sock.unlink(missing_ok=True)
            p = subprocess.Popen([binary, "--root", root, "--data", data, "--packages", packages, "--socket", sock])
            for _ in range(100):
                if sock.exists():
                    break
                time.sleep(0.02)
            time.sleep(0.1)
            return p

        p = start()
        try:
            reply = json.loads(ask(sock, "global mode=performance hz=120"))
            assert reply["ok"] and reply["verified"] and reply["charging"], reply
            assert gpu.read_text() == "680", gpu.read_text()

            # A silent client neither hangs nor kills the daemon.
            with socket.socket(socket.AF_UNIX) as quiet:
                quiet.connect(str(sock))
                assert json.loads(ask(sock, "status"))["ok"]
            try:  # endless line: cut off, never answered
                assert ask(sock, "x" * 4000, b"") == ""
            except ConnectionResetError:
                pass
            assert not json.loads(ask(sock, "global mode=eco hz=60 path=/sys/x"))["ok"]

            # Fan curve, live numbers and the built-in screen.
            assert json.loads(ask(sock, "fan curve=35:60"))["fan_level"] >= 4
            assert json.loads(ask(sock, "meters"))["cpu_c"] == 40
            assert not json.loads(ask(sock, "screen panel=off"))["ok"]  # no TV

            packages.write_text("org.valhallaos.launcher 99999 0\n")  # someone else
            assert not json.loads(ask(sock, "status"))["ok"]
            packages.write_text(f"org.valhallaos.launcher {os.getuid()} 0\n")

            p.send_signal(signal.SIGKILL)  # crash: the choice is still there
            p.wait()
            p = start()
            assert json.loads(ask(sock, "status"))["global"] == "performance"
            assert json.loads(ask(sock, "status"))["fan_curve"] == "35:60"
            p.terminate()  # clean stop: back to Balanced
            assert p.wait(5) == 0
            assert gpu.read_text() == "550", gpu.read_text()
        finally:
            p.kill()
            p.wait()

        # The audit chain is continuous across the restart.
        previous = "0" * 64
        entries = [json.loads(line) for line in (data / "audit.jsonl").read_text().splitlines()]
        assert len(entries) >= 15
        for i, e in enumerate(entries):
            assert e["seq"] == i and e["prev_hash"] == previous, e
            fields = [e[k] for k in ("seq", "timestamp", "package", "uid", "operation", "game_id",
                                     "old_value", "new_value", "result", "reason", "prev_hash")]
            canon = b"".join(b"%d:%s;" % (len(b), b) for b in (str(f).encode() for f in fields))
            assert hashlib.sha256(canon).hexdigest() == e["hash"], e
            previous = e["hash"]
        assert (data / "settings").stat().st_mode & 0o077 == 0
    print(f"OK: {len(entries)} registros de auditoria encadeados")


if __name__ == "__main__":
    main(sys.argv[1])
