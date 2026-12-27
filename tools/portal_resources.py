"""Amostras do sistema via ADB. Só lê contadores, sem root ou lista de apps."""
import argparse
import csv
import subprocess
import time

READ = """
for f in /proc/meminfo /proc/pressure/memory /proc/stat \
 /sys/devices/system/cpu/cpufreq/policy*/scaling_cur_freq \
 /sys/class/kgsl/kgsl-3d0/gpuclk /sys/class/kgsl/kgsl-3d0/devfreq/cur_freq; do
  echo "@$f"
  cat "$f" 2>/dev/null
done
exit 0
"""
FIELDS = ["segundos", "ram_disponivel_mib", "swap_usada_mib", "espera_ram_10s_pct",
          "cpu_pct"] + [f"cpu{i}_pct" for i in range(8)] + [
              f"policy{i}_mhz" for i in range(8)] + ["gpu_mhz"]


def parse(data, previous):
    row, ticks, mem = {}, {}, {}
    for block in data.split("@")[1:]:
        path, _, body = block.partition("\n")
        body = body.strip()
        for line in body.splitlines():
            parts = line.split()
            if not parts:
                continue
            name = parts[0]
            if path == "/proc/meminfo" and len(parts) == 3 and parts[1].isdigit():
                mem[name] = int(parts[1])
            if path == "/proc/pressure/memory" and name == "some":
                for field in parts:
                    if field.startswith("avg10="):
                        try:
                            value = float(field[6:])
                        except ValueError:
                            continue
                        if 0 <= value <= 100:
                            row["espera_ram_10s_pct"] = value
            if path == "/proc/stat" and name + "_pct" in FIELDS and name.startswith("cpu"):
                values = parts[1:9]  # guest já está em user e nice
                if len(values) < 5 or not all(x.isdigit() for x in values):
                    continue
                nums = list(map(int, values))
                total, idle = sum(nums), nums[3] + nums[4]
                ticks[name] = total, idle
                if name in previous:
                    dt, di = total - previous[name][0], idle - previous[name][1]
                    if dt > 0 and 0 <= di <= dt:
                        row[name + "_pct"] = round(100 * (dt - di) / dt, 1)
        if body.isdigit() and int(body) > 0:
            if path.endswith("/scaling_cur_freq"):
                key = path.split("/")[-2] + "_mhz"
                if key in FIELDS:
                    row[key] = round(int(body) / 1000, 1)
            elif path.endswith(("/gpuclk", "/devfreq/cur_freq")):
                row.setdefault("gpu_mhz", round(int(body) / 1000000, 1))
    if "MemAvailable:" in mem:
        row["ram_disponivel_mib"] = round(mem["MemAvailable:"] / 1024, 1)
    if "SwapTotal:" in mem and "SwapFree:" in mem and mem["SwapTotal:"] >= mem["SwapFree:"]:
        row["swap_usada_mib"] = round((mem["SwapTotal:"] - mem["SwapFree:"]) / 1024, 1)
    return row, ticks


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("csv")
    parser.add_argument("--amostras", type=int, default=300)
    args = parser.parse_args()
    if args.amostras < 1:
        parser.error("Use pelo menos uma amostra.")
    start = time.monotonic()
    ticks = {}
    with open(args.csv, "x", newline="", encoding="utf-8") as output:
        writer = csv.DictWriter(output, FIELDS)
        writer.writeheader()
        for i in range(args.amostras):
            if i:
                time.sleep(2)
            data = subprocess.check_output(["adb", "shell", READ], text=True, timeout=10)
            row, ticks = parse(data, ticks)
            if not row and not ticks:
                raise SystemExit("Nenhum contador disponível via ADB.")
            writer.writerow(dict(row, segundos=round(time.monotonic() - start, 2)))
            output.flush()


if __name__ == "__main__":
    main()
