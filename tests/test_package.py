"""Instalador com adb/fastboot de mentira, e regras SELinux do pacote."""
import hashlib
import os
import re
import shutil
import subprocess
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
  *capacity) echo "${BATTERY:-80}";;
esac
"""
FASTBOOT = """#!/bin/sh
echo "fastboot $*" >> "$LOG"
case "$*" in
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
            (self.dir / name).write_text(text)
            (self.dir / name).chmod(0o755)
        sums = ""
        for name in ("system_ext", "vendor_boot", "dtbo", "vendor_boot-original", "dtbo-original"):
            (self.dir / f"{name}.img").write_text(name)
            sums += f"{hashlib.sha256(name.encode()).hexdigest()}  {name}.img\n"
        (self.dir / "SHA256SUMS").write_text(sums)
        (self.dir / "build.txt").write_text("abc\n")

    def install(self, what, **env):
        log = self.dir / "log"
        log.write_text("")
        env = {"PATH": f"{self.dir}:{os.environ['PATH']}", "LOG": str(log),
               "VALHALLA_RESTORE_CONFIRMED": "true", **env}
        r = subprocess.run(["bash", self.dir / "instalar.sh", what], env=env, capture_output=True, text=True)
        return r, [line for line in log.read_text().splitlines() if " flash " in line]

    def test_each_step_writes_only_its_partitions(self):
        for what, want in (("sistema", ["system_ext system_ext.img"]),
                           ("gpu", ["vendor_boot vendor_boot.img", "dtbo dtbo.img"]),
                           ("gpu-original", ["vendor_boot vendor_boot-original.img", "dtbo dtbo-original.img"])):
            r, flashed = self.install(what)
            self.assertEqual(r.returncode, 0, r.stderr)
            self.assertEqual(flashed, [f"fastboot flash {w}" for w in want])

    def test_refuses_without_writing(self):
        for env in ({"VALHALLA_RESTORE_CONFIRMED": ""}, {"DEVICE": "odin2"}, {"BUILD": "outra"},
                    {"BATTERY": "20"}, {"SNAPSHOT": "merging"}):
            r, flashed = self.install("sistema", **env)
            self.assertNotEqual(r.returncode, 0, env)
            self.assertIn("PAROU", r.stderr)
            self.assertEqual(flashed, [], env)
        (self.dir / "system_ext.img").write_text("corrompido")
        r, flashed = self.install("sistema")
        self.assertNotEqual(r.returncode, 0)
        self.assertEqual(flashed, [])


class PolicyTest(unittest.TestCase):
    def test_package_policy_follows_the_rom_policy(self):
        """Same types and same targets as rom/sepolicy; regenerate the CIL if this fails."""
        te = (ROOT / "rom/sepolicy/private/valhallad.te").read_text()
        cil = (ROOT / "rom/package/valhalla.cil").read_text()
        for name, attributes in re.findall(r"^type (\w+), (.+);", te, re.M):
            self.assertIn(f"(type {name})", cil)
            for attribute in attributes.split(", "):
                self.assertIn(f"(typeattributeset {attribute} ({name}))", cil)
        targets = set(re.findall(r"^allow valhallad (\w+):", te, re.M)) | \
            set(re.findall(r"r_dir_file\(valhallad, (\w+)\)", te))
        self.assertEqual(targets | {"valhallad_exec"}, set(re.findall(r"^\(allow valhallad (\w+)", cil, re.M)))


if __name__ == "__main__":
    unittest.main()
