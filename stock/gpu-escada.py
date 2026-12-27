#!/usr/bin/env python3
"""EXPERIMENTO ENCERRADO: por que o Odin 2 Portal desaba em 719 MHz?

Testado em 27/12/2026: 719 na tensão 256 desaba igual (1 FPS); 692 na 224 funciona,
mas rende só 0,3 FPS em 49. O original foi regravado. Fica só como registro.

  gpu-escada.py vendor_boot-original.img vendor_boot-escada.img

Põe três degraus no topo da tabela da GPU, para testar os três com uma gravação:
  0: 719 MHz na tensão 256 (um nível acima da que falhou, 224)
  1: 692 MHz na tensão 224
  2: 680 MHz na tensão 192, igual ao original
Saem 615 e 550 MHz. Os níveis 3 a 8 não mudam. Só lê e escreve arquivos.
Os níveis 224 e 256 existem na lista do próprio chip (cmd-db, gfx.lvl).
"""
import struct
import sys
from pathlib import Path

import gpu719 as g

STEPS = [(719000000, 256), (692000000, 224), (680000000, 192)]


def patch(original):
    ultra = g.patch(original)  # confere tudo e traz 719 e 680 da Qualcomm
    b = bytearray(ultra)
    page = lambda n: (n + 4095) & ~4095
    ramdisk, = struct.unpack("<I", b[24:28])
    header, dtb = struct.unpack("<II", b[2096:2104])
    start = page(header) + page(ramdisk)
    for at, _ in g.trees(b, start, start + dtb):
        props = g.properties(b, at)
        ids = g.cells(b, props["", "qcom,msm-id"])
        if g.PORTAL in zip(ids[::2], ids[1::2]):
            table = g.levels(b, props, g.GPU + "qcom,gpu-pwrlevels")
    names = set(table[0])
    g.need(all(set(lv) == names for lv in table[:3]), "campos da GPU diferentes")
    q719, q680 = ({n: ultra[a:a + 4] for n, (a, _) in lv.items()} for lv in table[:2])
    for i, ((freq, volt), source) in enumerate(zip(STEPS, (q719, q719, q680))):
        for name, (at, size) in table[i].items():
            g.need(size == 4, f"{name}: tamanho inesperado")
            value = {"qcom,gpu-freq": struct.pack(">I", freq), "qcom,level": struct.pack(">I", volt),
                     "reg": struct.pack(">I", i)}.get(name, source[name])
            b[at:at + 4] = value
    return bytes(b), table


def main():
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    source, target = map(Path, sys.argv[1:])
    if target.exists():
        sys.exit(f"recusado: {target} já existe")
    original = source.read_bytes()
    try:
        new, table = patch(original)
    except g.Refused as e:
        sys.exit(f"recusado: {e}")
    target.write_bytes(new)
    for i, lv in enumerate(table):
        print(i, {n.replace("qcom,", ""): (hex if "acd" in n else int)(g.cells(new, w)[0]) for n, w in lv.items()})
    changed = [i for i in range(len(new)) if new[i] != original[i]]
    print(f"{len(changed)} bytes mudados entre {changed[0]} e {changed[-1]}, de {len(new)}.")


if __name__ == "__main__":
    main()
