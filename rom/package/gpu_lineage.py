"""GPU a 692 MHz na LineageOS oficial do Odin 2 Portal: só a tabela, na vendor_boot.

Nível 0: 692 MHz, cópia do 680 de fábrica mudando só clock e tensão (224), igual ao
que foi medido neste Odin em 29/12/2026 no firmware da AYN (691,99 MHz reais, +1,76%).
Nível 1: 680 MHz com todos os valores de fábrica. Sai só o de 615. Os níveis 2 a 8 não
mudam de lugar, então os limites de calor do kernel continuam nos mesmos clocks.
700 MHz ou mais não entra: a GPU cai para 19,2 MHz (docs/odin2portal/overclock.md).
"""
import struct
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "stock"))
import gpu719 as g  # noqa: E402  leitor de device tree
import gpu692 as ayn  # noqa: E402

TOP, TOP_LEVEL = 692000000, 224
FACTORY = {"qcom,gpu-freq": 680000000, "qcom,level": 192, "qcom,bus-freq": 9, "qcom,bus-min": 9,
           "qcom,bus-max": 9, "qcom,acd-level": 0x882E5FFD}


def values(image, level):
    return {name: g.cells(image, where)[0] for name, where in level.items()}


def patch(original: bytes) -> bytes:
    g.need(original[:8] == b"VNDRBOOT" and struct.unpack("<II", original[8:16]) == (4, 4096), "vendor_boot de formato inesperado")
    old = ayn.table(original)
    g.need(bool(old), "tabela do Portal não encontrada")
    before = [values(original, lv) for lv in old]
    g.need([lv["qcom,gpu-freq"] for lv in before] == g.STOCK, "níveis da GPU diferentes dos originais")
    g.need(before[0] == {**FACTORY, "reg": 0}, "nível de 680 MHz diferente do de fábrica")
    g.need(set(old[1]) == set(old[0]) and all(size == 4 for lv in old[:2] for _, size in lv.values()), "campos da GPU diferentes")
    wanted = [{**FACTORY, "reg": 0, "qcom,gpu-freq": TOP, "qcom,level": TOP_LEVEL}, {**FACTORY, "reg": 1}, *before[2:]]
    b = bytearray(original)
    for level, new in zip(old[:2], wanted):
        for name, (at, _) in level.items():
            b[at:at + 4] = struct.pack(">I", new[name])
    out = bytes(b)
    g.need([values(out, lv) for lv in ayn.table(out)] == wanted, "resultado inesperado")
    return out
