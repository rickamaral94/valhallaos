#!/usr/bin/env python3
"""Ultra Performance do Odin 2 Portal no firmware original da AYN: GPU a 692 MHz.

  gpu692.py vendor_boot-original.img vendor_boot-692.img

Põe 692 MHz (tensão 224) no topo da tabela da GPU e mantém 680 MHz (tensão 192,
igual ao original) logo abaixo. Sai só o nível de 615 MHz; os níveis 2 a 8 não
mudam de lugar. Medido em 27/12/2026: 692 funciona e rende menos de 1% no BOTW;
719 desaba, por isso não entra. Só lê e escreve arquivos: não toca no aparelho.
"""
import struct
import sys
from pathlib import Path

import gpu719 as g

TOP = 692000000


def table(b):
    """Os níveis da GPU do Portal dentro da imagem."""
    page = lambda n: (n + 4095) & ~4095
    ramdisk, = struct.unpack("<I", b[24:28])
    header, dtb = struct.unpack("<II", b[2096:2104])
    start = page(header) + page(ramdisk)
    for at, _ in g.trees(b, start, start + dtb):
        props = g.properties(b, at)
        ids = g.cells(b, props["", "qcom,msm-id"])
        if g.PORTAL in zip(ids[::2], ids[1::2]):
            return g.levels(b, props, g.GPU + "qcom,gpu-pwrlevels")


def patch(original):
    b = bytearray(g.patch(original))  # confere tudo; traz 719 na 224 e 680 na 192
    at, size = table(b)[0]["qcom,gpu-freq"]
    g.need(size == 4 and b[at:at + 4] == struct.pack(">I", 719000000), "nível 0 inesperado")
    b[at:at + 4] = struct.pack(">I", TOP)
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
