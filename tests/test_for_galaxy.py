import re, unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PATCH = (ROOT / "kernel/for-galaxy/0001-gpu-719mhz-for-galaxy.patch").read_text(encoding="utf-8")


def side(text, drop):
    return "\n".join(l[1:] for l in text.splitlines()
                     if l[:1] in (" ", "+", "-") and l[0] != drop and l[:3] not in ("+++", "---"))


class ForGalaxyPatchTest(unittest.TestCase):
    def setUp(self):
        self.gpu, self.thermal = (PATCH.split("diff --git ")[i] for i in (1, 2))

    def test_719_uses_qualcomm_corner(self):
        level0 = side(self.gpu, "-").split("gpu-pwrlevel@0 {")[1].split("gpu-pwrlevel@1 {")[0]
        self.assertIn("qcom,gpu-freq = <719000000>", level0)
        self.assertIn("<RPMH_REGULATOR_LEVEL_SVS_L2>", level0)

    def test_nothing_above_galaxy(self):
        freqs = [int(x) for x in re.findall(r"^\+.*gpu-freq = <(\d+)>", self.gpu, re.M)]
        self.assertEqual(max(freqs), 719000000)
        corners = re.findall(r"^\+.*<RPMH_REGULATOR_LEVEL_(\w+)>", self.gpu, re.M)
        self.assertTrue(set(corners) <= {"SVS_L2", "SVS_L1"})

    def test_indexes_shift_together(self):
        self.assertIn("+	qcom,initial-pwrlevel = <8>;", self.gpu)
        self.assertEqual([int(x) for x in re.findall(r"reg = <(\d+)>", side(self.gpu, "-"))],
                         list(range(10)))
        pat = r"<&msm_gpu (\d+) (\w+)>"
        old, new = (re.findall(pat, side(self.thermal, d)) for d in "+-")
        self.assertEqual(len(old), 9)
        for (a, b), (c, d) in zip(old, new):
            self.assertEqual(int(c), int(a) + 1)
            self.assertEqual(d, str(int(b) + 1) if b.isdigit() else b)

    def test_check_script_is_read_only(self):
        script = (ROOT / "tools/portal_check.sh").read_text(encoding="utf-8")
        code = "\n".join(l for l in script.splitlines() if not l.startswith("#"))
        self.assertNotRegex(code.replace("2>/dev/null", ""), r">|\b(su|tee|setprop|chmod)\b")


if __name__ == "__main__":
    unittest.main()
