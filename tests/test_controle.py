import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "rom/package"))
import controle

OLD, NEW = bytes.fromhex("09e0e0f2"), bytes.fromhex("0920e0f2")
KO = b"\x7fELF moorechip_joystick " + OLD + b"meio" + OLD + b"fim"


class Controle(unittest.TestCase):
    def test_changes_only_the_two_numbers(self):
        self.assertEqual((controle.movk(7), controle.movk(1)), (OLD, NEW))
        image = b"antes" * 9 + KO + b"depois" * 9
        new = controle.patch(image, KO)
        self.assertEqual(new, image.replace(OLD, NEW))
        self.assertEqual(sum(a != b for a, b in zip(image, new)), 2)

    def test_refuses_what_it_does_not_know(self):
        for image, ko in ((KO, KO.replace(OLD, NEW)), (KO + KO, KO), (b"vazia", KO), (b"x", b"x"), (KO, KO + OLD)):
            with self.assertRaises(controle.Refused):
                controle.patch(image, ko)


if __name__ == "__main__":
    unittest.main()
