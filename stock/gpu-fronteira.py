#!/usr/bin/env python3
"""EXPERIMENTO FEITO (27/12/2026: 700, 706 e 719 desabam; 692 funciona): em que ponto entre 692 e 719 MHz a GPU do Odin 2 Portal desaba?

  gpu-fronteira.py vendor_boot-original.img vendor_boot-fronteira.img

Níveis 0 a 3: 719, 706, 700 (tensão 224, a da Qualcomm para 719) e 680 MHz
(tensão 192, original). Saem 615, 550 e 475. O firmware da GPU (GMU) programa o
gerador com MHz * 2 / 19,2: 700 dá 72, 706 dá 73 e 719 dá 74; 692, que funciona,
também dá 72. Só lê e escreve arquivos: não toca no aparelho.
"""
import struct
import sys
from pathlib import Path

import gpu719 as g
from gpu692 import table

STEPS = [719000000, 706000000, 700000000]


def patch(original):
    ultra = g.patch(original)
    b = bytearray(ultra)
    levels = table(b)
    q719, q680 = ({n: ultra[a:a + 4] for n, (a, _) in lv.items()} for lv in levels[:2])
    for i, lv in enumerate(levels[:4]):
        g.need(set(lv) == set(q719) and all(s == 4 for _, s in lv.values()), "campos da GPU diferentes")
        for name, (at, _) in lv.items():
            value = (q719 if i < 3 else q680)[name]
            if name == "reg":
                value = struct.pack(">I", i)
            if name == "qcom,gpu-freq" and i < 3:
                value = struct.pack(">I", STEPS[i])
            b[at:at + 4] = value
    return bytes(b)


def main():
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    source, target = map(Path, sys.argv[1:])
    if target.exists():
        sys.exit(f"recusado: {target} já existe")
    original = source.read_bytes()
    try:
        new = patch(original)
    except g.Refused as e:
        sys.exit(f"recusado: {e}")
    target.write_bytes(new)
    for i, lv in enumerate(table(new)):
        print(i, g.cells(new, lv["qcom,gpu-freq"])[0] // 1000000, "MHz, tensão", g.cells(new, lv["qcom,level"])[0])
    print(sum(x != y for x, y in zip(new, original)), "bytes mudados, de", len(new))


if __name__ == "__main__":
    main()
