"""rom/setup.sh em árvores de mentira: aplica uma vez, repete sem efeito e
não deixa nada pela metade quando recusa."""
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PATCHES = {
    "device/ayn/odin2portal": ROOT / "rom/patches/device_ayn_odin2portal.patch",
    "kernel/ayn/qcs8550-devicetrees": ROOT / "kernel/for-galaxy/0001-gpu-719mhz-for-galaxy.patch",
}


def before(patch: Path) -> dict:
    """The files a patch expects, rebuilt from its own context lines."""
    files, name, out = {}, None, []
    for line in patch.read_text().splitlines():
        if line.startswith("--- a/"):
            name = line[6:]
            files[name] = out = []
        elif line.startswith("@@"):
            start = int(line.split()[1][1:].split(",")[0])
            out += [f"// {n}" for n in range(len(out) + 1, start)]
            inside = True
        elif line.startswith("diff "):
            inside = False
        elif name and inside and line[:1] in (" ", "-"):
            out.append(line[1:])
    return {n: "\n".join(ls) + "\n" for n, ls in files.items()}


class SetupTest(unittest.TestCase):
    def setUp(self):
        self.top = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.top)
        (self.top / "build").mkdir()
        (self.top / "build/envsetup.sh").touch()
        (self.top / "vendor").mkdir()
        self.valhalla = self.top / "vendor/valhalla"
        for part in ("rom", "kernel/for-galaxy"):
            shutil.copytree(ROOT / part, self.valhalla / part)
        self.apk = self.top / "launcher.apk"
        self.apk.write_text("apk")
        for repo, patch in PATCHES.items():
            for name, text in before(patch).items():
                f = self.top / repo / name
                f.parent.mkdir(parents=True, exist_ok=True)
                f.write_text(text)
            subprocess.run(["git", "init", "-q", str(self.top / repo)], check=True)

    def setup_sh(self):
        return subprocess.run([self.valhalla / "rom/setup.sh", self.top, self.apk],
                              capture_output=True, text=True)

    def tree(self):
        return {f: f.read_text() for repo in PATCHES for f in (self.top / repo).rglob("*")
                if f.is_file() and ".git" not in f.parts}

    def test_applies_once_and_can_be_repeated(self):
        first = self.setup_sh()
        self.assertEqual(first.returncode, 0, first.stderr)
        self.assertIn("vendor/valhalla/rom/valhalla.mk", (self.top / "device/ayn/odin2portal/device.mk").read_text())
        self.assertTrue(any("719000000" in t for t in self.tree().values()))
        self.assertEqual((self.valhalla / "android/launcher/prebuilt/ValhallaLauncher.apk").read_text(), "apk")
        applied = self.tree()
        self.assertEqual(self.setup_sh().returncode, 0)
        self.assertEqual(self.tree(), applied)

    def test_refusal_changes_nothing(self):
        dts = next(f for f in self.tree() if f.name == "kalama-iot-gpu-pwrlevels.dtsi")
        dts.write_text("outra versão\n")
        untouched = self.tree()
        refused = self.setup_sh()
        self.assertNotEqual(refused.returncode, 0)
        self.assertIn("nada foi mudado", refused.stderr)
        self.assertEqual(self.tree(), untouched)

    def test_needs_the_launcher(self):
        self.apk.unlink()
        self.assertIn("falta o APK", self.setup_sh().stderr)


if __name__ == "__main__":
    unittest.main()
