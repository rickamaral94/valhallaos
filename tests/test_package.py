"""Instalador com adb/fastboot de mentira, e regras SELinux do pacote."""
import hashlib
import os
import re
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ADB = """#!/bin/sh
echo "adb $*" >> "$LOG"
case "$*" in
  get-state) echo device;;
  *ro.product.device) echo "${DEVICE:-odin2portal}";;
  *incremental) echo "${BUILD:-abc}";;
  *com.google.android.gsf) [ -z "$GOOGLE" ] || echo "package:/system_ext/x.apk";;
  *"list features") [ -n "$NO_SERVICE" ] || echo "feature:org.valhallaos.supervisor";;
  *capacity) echo "${BATTERY:-80}";;
  *"dumpsys battery") echo "  level: ${BATTERY:-80}";;
esac
"""
FASTBOOT = r"""#!/bin/sh
echo "fastboot $*" >> "$LOG"
case "$*" in
  devices) [ -n "$NO_DRIVER" ] || printf "123\tfastboot\n";;
  flash*) [ -z "$FLASH_FAILS" ];;
  "getvar is-userspace") echo "is-userspace: yes" >&2;;
  "getvar product") echo "product: odin2portal" >&2;;
  "getvar snapshot-update-status") echo "snapshot-update-status: ${SNAPSHOT:-none}" >&2;;
esac
"""


class InstallerTest(unittest.TestCase):
    def setUp(self):
        self.dir = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.dir)
        shutil.copy(ROOT / "rom/package/instalar.sh", self.dir)
        for name, text in (("adb", ADB), ("fastboot", FASTBOOT)):
            (self.dir / name).write_text(text, newline="\n")
            (self.dir / name).chmod(0o755)
        sums = ""
        for name in ("system_ext", "vendor_boot-692", "vendor_boot-original"):
            (self.dir / f"{name}.img").write_text(name)
            sums += f"{hashlib.sha256(name.encode()).hexdigest()}  {name}.img\n"
        (self.dir / "SHA256SUMS").write_text(sums, newline="\n")
        (self.dir / "build.txt").write_text("abc\n", newline="\n")
        (self.dir / "google.txt").write_text("nao\n", newline="\n")

    def install(self, what, **env):
        log = self.dir / "log"
        log.write_text("")
        env = {"PATH": f"{self.dir}:{os.environ['PATH']}", "LOG": str(log),
               "VALHALLA_RESTORE_CONFIRMED": "true", **env}
        r = subprocess.run(["bash", self.dir / "instalar.sh", what], env=env, capture_output=True, text=True)
        return r, [line for line in log.read_text().splitlines() if " flash " in line]

    def test_each_step_writes_only_its_partitions(self):
        r, flashed = self.install("sistema")
        self.assertEqual(r.returncode, 0, r.stderr)
        self.assertEqual(flashed, ["fastboot flash system_ext system_ext.img"])

    def test_gpu_692_comes_after_the_system_and_goes_back(self):
        self.assertEqual(self.install("gpu")[1], ["fastboot flash vendor_boot vendor_boot-692.img"])
        self.assertEqual(self.install("gpu-volta", NO_SERVICE="1")[1], ["fastboot flash vendor_boot vendor_boot-original.img"])
        r, flashed = self.install("gpu", NO_SERVICE="1")
        self.assertIn("PAROU", r.stderr)
        self.assertEqual(flashed, [])
        self.assertEqual(self.install("gpu719")[1], [])

    def test_refuses_without_writing(self):
        for env in ({"VALHALLA_RESTORE_CONFIRMED": ""}, {"DEVICE": "odin2"}, {"BUILD": "outra"},
                    {"BATTERY": "20"}, {"GOOGLE": "1"}, {"SNAPSHOT": "merging"}):
            r, flashed = self.install("sistema", **env)
            self.assertNotEqual(r.returncode, 0, env)
            self.assertIn("PAROU", r.stderr)
            self.assertEqual(flashed, [], env)
        (self.dir / "google.txt").write_text("sim\n", newline="\n")
        self.assertEqual(self.install("sistema")[1], [])
        self.assertEqual(len(self.install("sistema", GOOGLE="1")[1]), 1)
        (self.dir / "system_ext.img").write_text("corrompido")
        r, flashed = self.install("sistema")
        self.assertNotEqual(r.returncode, 0)
        self.assertEqual(flashed, [])


PWSH = os.environ.get("PWSH") or shutil.which("pwsh")


@unittest.skipUnless(PWSH, "PowerShell não instalado (variável PWSH)")
class WindowsInstallerTest(InstallerTest):
    """The same rules for instalar.ps1, with a stand-in for cmd.exe."""

    def setUp(self):
        super().setUp()
        shutil.copy(ROOT / "rom/package/instalar.ps1", self.dir)
        (self.dir / "cmd").write_text('#!/bin/sh\nexec sh -c "$2"\n')
        (self.dir / "cmd").chmod(0o755)

    def install(self, what, **env):
        log = self.dir / "log"
        log.write_text("")
        answer = "TENHO\n" if env.pop("VALHALLA_RESTORE_CONFIRMED", "true") == "true" else "sim\n"
        env = {"PATH": f"/:{self.dir}:{os.environ['PATH']}", "LOG": str(log), "HOME": str(self.dir),
               "DOTNET_SYSTEM_GLOBALIZATION_INVARIANT": "1", "VALHALLA_ESPERA": "1", **env}
        r = subprocess.run([PWSH, "-NoProfile", "-File", self.dir / "instalar.ps1", *([what] if what else [])],
                           input=env.pop("MENU", "") + answer, env=env, capture_output=True, text=True, timeout=60)
        r.stderr += r.stdout  # Write-Host
        return r, [line for line in log.read_text().splitlines() if " flash " in line]

    def test_menu(self):
        r, flashed = self.install("", MENU="1\n")
        self.assertEqual((r.returncode, flashed), (0, ["fastboot flash system_ext system_ext.img"]), r.stderr)
        r, flashed = self.install("", MENU="9\n")
        self.assertEqual((r.returncode, flashed), (1, []))

    def test_missing_driver_and_failed_write_are_explained(self):
        r, flashed = self.install("sistema", NO_DRIVER="1")
        self.assertEqual((r.returncode, flashed), (1, []))
        self.assertIn("driver", r.stderr)
        r, flashed = self.install("sistema", FLASH_FAILS="1")
        self.assertEqual((r.returncode, len(flashed)), (1, 1))
        self.assertIn("NÃO reinicie", r.stderr)

    def test_files_open_in_windows_powershell(self):
        """5.1 needs the BOM to read accents; cmd needs CRLF."""
        ps1, bat = ((ROOT / "rom/package" / n).read_bytes() for n in ("instalar.ps1", "instalar.bat"))
        self.assertTrue(ps1.startswith(b"\xef\xbb\xbf"))
        for data in (ps1, bat):
            self.assertEqual(data.count(b"\n"), data.count(b"\r\n"))


class ScreenTimingTest(unittest.TestCase):
    def test_all_six_are_set_before_the_display_service(self):
        """One left at the original value and the phases would disagree; later than early-init, nobody reads them."""
        trigger, found = None, {}
        for line in (ROOT / "rom/package/valhalla.rc").read_text(encoding="utf-8").splitlines():
            if line.startswith("on "):
                trigger = line[3:]
            elif m := re.fullmatch(r"    setprop (debug\.sf\.\S+) (\d+)", line):
                found[m[1]] = (trigger, int(m[2]))
        self.assertEqual(found, {f"debug.sf.{kind}.{who}.duration": ("early-init", ns)
                                 for kind in ("early", "earlyGl", "late")
                                 for who, ns in (("app", 9000000), ("sf", 10000000))})


class Gpu692Test(unittest.TestCase):
    """On the real image when it is around: C:\\valhalla\\lineage, never in the repository."""
    def setUp(self):
        sys.path.insert(0, str(ROOT / "rom/package"))
        import gpu_lineage
        self.m = gpu_lineage

    def test_only_two_levels_change(self):
        image = ROOT.parent / "lineage/20261228/vendor_boot.img"
        if not image.exists():
            self.skipTest("sem a imagem da LineageOS")
        old = image.read_bytes()
        new = self.m.patch(old)
        before, after = ([self.m.values(b, lv) for lv in self.m.ayn.table(b)] for b in (old, new))
        self.assertEqual([lv["qcom,gpu-freq"] // 10**6 for lv in after], [692, 680, 550, 475, 401, 348, 295, 220, 124])
        self.assertEqual(after[1], {**before[0], "reg": 1})
        self.assertEqual({k for k in after[0] if after[0][k] != before[0][k]}, {"qcom,gpu-freq", "qcom,level"})
        self.assertEqual(after[2:], before[2:])
        self.assertLess(sum(x != y for i in range(0, len(old), 1 << 20) if old[i:i + (1 << 20)] != new[i:i + (1 << 20)]
                            for x, y in zip(old[i:i + (1 << 20)], new[i:i + (1 << 20)])), 64)
        with self.assertRaises(self.m.g.Refused):
            self.m.patch(new)  # twice

    def test_refuses_anything_else(self):
        with self.assertRaises(self.m.g.Refused):
            self.m.patch(b"ANDROID!" + bytes(8192))


class PolicyTest(unittest.TestCase):
    def test_privileged_permissions_are_declared(self):
        """ro.control_privapp_permissions=enforce: one missing and the device never boots."""
        # signature|privileged in frameworks/base; the others the launcher asks for are not.
        privileged = {"DUMP", "PACKAGE_USAGE_STATS", "WRITE_SECURE_SETTINGS", "READ_LOGS",
                      "DEVICE_POWER", "REAL_GET_TASKS", "FORCE_STOP_PACKAGES", "STATUS_BAR",
                      "INTERACT_ACROSS_USERS", "MEDIA_CONTENT_CONTROL", "BLUETOOTH_PRIVILEGED", "REBOOT", "MODIFY_AUDIO_ROUTING", "SET_TIME_ZONE"}
        manifest = (ROOT / "android/launcher/app/src/main/AndroidManifest.xml").read_text(encoding="utf-8")
        asked = set(re.findall(r'uses-permission android:name="android\.permission\.(\w+)"', manifest))
        declared = set(re.findall(r'<permission name="android\.permission\.(\w+)"',
                                  (ROOT / "android/launcher/org.valhallaos.supervisor.xml").read_text()))
        self.assertEqual(asked & privileged, declared)

    def test_package_policy_follows_the_rom_policy(self):
        """Same types and same targets as rom/sepolicy; regenerate the CIL if this fails."""
        cil = (ROOT / "rom/package/valhalla.cil").read_text()
        for domain in ("valhallad", "valhalla_input"):
            te = (ROOT / f"rom/sepolicy/private/{domain}.te").read_text()
            for name, attributes in re.findall(r"^type (\w+), (.+);", te, re.M):
                self.assertIn(f"(type {name})", cil)
                for attribute in attributes.split(", "):
                    self.assertIn(f"(typeattributeset {attribute} ({name}))", cil)
            targets = set(re.findall(rf"^allow {domain} (\w+):", te, re.M)) | \
                set(re.findall(rf"r_dir_file\({domain}, (\w+)\)", te))
            self.assertEqual(targets | {f"{domain}_exec"}, set(re.findall(rf"^\(allow {domain} (\w+)", cil, re.M)))
        for path, label in re.findall(r"^genfscon sysfs (\S+) u:object_r:(\w+):s0",
                                      (ROOT / "rom/sepolicy/private/genfs_contexts").read_text(), re.M):
            self.assertIn(f'(genfscon sysfs "{path}" (u object_r {label} ((s0) (s0))))', cil)
        for attribute, member in ((a, t) for t, a in re.findall(
                r"^typeattribute (\w+) (\w+);", (ROOT / "rom/sepolicy/vendor/valhallad.te").read_text(), re.M)):
            self.assertIn(f"(typeattributeset {attribute} ({member} ))", cil)
        self.assertEqual(cil.count("("), cil.count(")"))


if __name__ == "__main__":
    unittest.main()
