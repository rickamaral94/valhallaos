import sys, unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
import root_plan


class RootPolicyTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.policy = root_plan.load_policy()

    def test_config_valida(self):
        self.assertEqual(root_plan.validate(self.policy), [])

    def test_gate_bloqueia_antes_de_backup_e_stock(self):
        d = root_plan.grant_decision(self.policy, "org.valhallaos.supervisor",
                                     "gpu_ceiling_set", False, True)
        self.assertEqual(d["decision"], "deny")

    def test_supervisor_allowlist(self):
        d = root_plan.grant_decision(self.policy, "org.valhallaos.supervisor",
                                     "fan_curve_set", True, True)
        self.assertEqual(d["decision"], "allow")

    def test_jogo_sem_concessao_negado(self):
        d = root_plan.grant_decision(self.policy, "com.exemplo.jogo",
                                     "gpu_ceiling_set", True, True)
        self.assertEqual(d["decision"], "deny")

    def test_jogo_com_escopo_via_supervisor_sem_su(self):
        d = root_plan.grant_decision(self.policy, "com.exemplo.jogo",
                                     "turnip_bind_mount_per_app", True, True,
                                     game_scope="turnip_only", user_confirmed=True)
        self.assertEqual(d["decision"], "allow_via_supervisor")

    def test_escopo_nao_cobre_outra_operacao(self):
        d = root_plan.grant_decision(self.policy, "com.exemplo.jogo",
                                     "gpu_ceiling_set", True, True,
                                     game_scope="turnip_only", user_confirmed=True)
        self.assertEqual(d["decision"], "deny")

    def test_denylist_shell_e_voltagem(self):
        for op in ("arbitrary_shell", "voltage_write_v1", "selinux_permissive"):
            d = root_plan.grant_decision(self.policy, "org.valhallaos.supervisor",
                                         op, True, True)
            self.assertEqual(d["decision"], "deny", op)


if __name__ == "__main__":
    unittest.main()
