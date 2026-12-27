#!/usr/bin/env python3
"""Ultra no firmware ORIGINAL da AYN: GPU a 719 MHz, só no Odin 2 Portal.

NAO USAR: testado em 26/12/2026, a GPU desabou para ~1 FPS em 719 MHz nas duas
tentativas, e o original foi regravado. Fica só como registro.

  gpu719.py vendor_boot-original.img vendor_boot-ultra.img

Troca, no lugar, os dois primeiros níveis da GPU (680 e 615 MHz) por 719 e
680 MHz, com os valores que a Qualcomm usa para chips AC e que já estão na
própria imagem. O nível de 615 MHz sai. Os outros sete ficam no mesmo número,
então os limites de calor e bateria (dtbo) e os modos da AYN não mudam de
lugar. Nenhum byte se desloca. Só lê e escreve arquivos: não toca no aparelho.
"""
import struct
import sys
from pathlib import Path

PORTAL = (603, 0x20000)     # QCS8550 (KalamaP QCS), o único alterado
REFERENCE = (536, 0x20000)  # KalamaP v2: a tabela da Qualcomm, só lida
AC = 3                      # código do chip AC em qcom,sku-codes
STOCK = [680000000, 615000000, 550000000, 475000000, 401000000, 348000000, 295000000, 220000000, 124800000]
ULTRA = [719000000, 680000000] + STOCK[2:]
GPU = "/soc/qcom,kgsl-3d0@3d00000/"


class Refused(Exception):
    pass


def need(ok, why):
    if not ok:
        raise Refused(why)


def trees(b, start, end):
    """Device trees one after the other, exactly as the bootloader reads them."""
    at = start
    while at < end:
        need(b[at:at + 4] == b"\xd0\x0d\xfe\xed", "device tree inesperado")
        size, = struct.unpack(">I", b[at + 4:at + 8])
        need(0 < size <= end - at, "device tree cortado")
        yield at, size
        at += size


def properties(b, base):
    """(node, name) -> (offset in b, length)"""
    struct_at, strings = struct.unpack(">II", b[base + 8:base + 16])
    p, path, out = base + struct_at, [], {}
    while True:
        token, = struct.unpack(">I", b[p:p + 4])
        p += 4
        if token == 1:
            end = b.index(b"\0", p)
            path.append(b[p:end].decode())
            p = base + ((end + 1 - base + 3) & ~3)
        elif token == 2:
            path.pop()
        elif token == 3:
            size, name = struct.unpack(">II", b[p:p + 8])
            name = b[base + strings + name:b.index(b"\0", base + strings + name)].decode()
            out["/".join(path), name] = (p + 8, size)
            p = base + ((p + 8 + size - base + 3) & ~3)
        elif token == 9:
            return out


def cells(b, where):
    at, size = where
    return struct.unpack(f">{size // 4}I", b[at:at + size])


def levels(b, props, table):
    out = []
    while (f"{table}/qcom,gpu-pwrlevel@{len(out)}", "reg") in props:
        node = f"{table}/qcom,gpu-pwrlevel@{len(out)}"
        out.append({name: where for (n, name), where in props.items() if n == node})
    return out


def patch(original: bytes) -> bytes:
    b = bytearray(original)
    need(b[:8] == b"VNDRBOOT" and struct.unpack("<II", b[8:16]) == (4, 4096), "vendor_boot de formato inesperado")
    page = lambda n: (n + 4095) & ~4095
    ramdisk, = struct.unpack("<I", b[24:28])
    header, dtb = struct.unpack("<II", b[2096:2104])
    start = page(header) + page(ramdisk)
    found = {}
    for at, _ in trees(b, start, start + dtb):
        props = properties(b, at)
        ids = cells(b, props["", "qcom,msm-id"])
        for pair in zip(ids[::2], ids[1::2]):
            need(pair not in found, f"chip repetido: {pair}")
            found[pair] = props
    need(PORTAL in found and REFERENCE in found, "tabela do Portal não encontrada")

    portal = levels(b, found[PORTAL], GPU + "qcom,gpu-pwrlevels")
    clock = lambda level: cells(b, level["qcom,gpu-freq"])[0]
    need([clock(lv) for lv in portal] == STOCK, "níveis da GPU diferentes dos originais")
    bins = GPU + "qcom,gpu-pwrlevel-bins/qcom,gpu-pwrlevels-0"
    need(AC in cells(b, found[REFERENCE][bins, "qcom,sku-codes"]), "a Qualcomm não prevê 719 MHz para este chip")
    qualcomm = levels(b, found[REFERENCE], bins)
    need([clock(lv) for lv in qualcomm[:2]] == ULTRA[:2], "tabela da Qualcomm inesperada")

    for target, source in zip(portal[:2], qualcomm[:2]):
        need(set(target) == set(source), "campos da GPU diferentes")
        for name, (at, size) in target.items():
            origin, length = source[name]
            need(size == length == 4, f"{name}: tamanho inesperado")
            b[at:at + 4] = original[origin:origin + 4]
    need([clock(lv) for lv in portal] == ULTRA, "resultado inesperado")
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
    except Refused as e:
        sys.exit(f"recusado: {e}")
    target.write_bytes(new)
    changed = [i for i in range(len(new)) if new[i] != original[i]]
    print(f"Pronto: {len(changed)} bytes mudados entre {changed[0]} e {changed[-1]}, de {len(new)}.")


if __name__ == "__main__":
    main()
