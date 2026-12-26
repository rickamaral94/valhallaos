import unittest
from tools.portal_resources import parse


class ResourceTest(unittest.TestCase):
    def test_load_and_pressure(self):
        _, prev = parse("@/proc/stat\ncpu7 10 0 0 30 0 0 0 0 10 0", {})
        row, _ = parse("""@/proc/stat
cpu7 16 0 0 33 1 0 0 0 16 0
@/proc/meminfo
MemAvailable: 2048 kB
SwapTotal: 8192 kB
SwapFree: 5120 kB
@/proc/pressure/memory
some avg10=2.31 avg60=1.00
full avg10=0.01
@/sys/devices/system/cpu/cpufreq/policy7/scaling_cur_freq
2400000
@/sys/class/kgsl/kgsl-3d0/gpuclk
680000000
""", prev)
        self.assertEqual(row, dict(cpu7_pct=60, ram_disponivel_mib=2, swap_usada_mib=3,
                                   espera_ram_10s_pct=2.31, policy7_mhz=2400, gpu_mhz=680))

    def test_missing_and_reset(self):
        row, _ = parse("@/proc/stat\ncpu 1 0 0 1 0\n@/proc/meminfo\n@/gpuclk\n0\n"
                       "@/devfreq/cur_freq\n401000000", {"cpu": (100, 50)})
        self.assertEqual(row, {"gpu_mhz": 401})
