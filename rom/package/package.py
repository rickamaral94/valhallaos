#!/usr/bin/env python3
"""Monta o Valhalla OS sobre a imagem oficial da LineageOS, sem compilar o Android.

  package.py lineage-24.0-...-odin2portal-signed.zip valhallad valhalla-input launcher.apk saida/

Gera system_ext.img (serviço, launcher e regras SELinux). O kernel e os clocks
ficam os da LineageOS. Só cria arquivos em saida/; não fala com o aparelho.
Qualquer diferença do que foi verificado na imagem oficial interrompe tudo.
Precisa de Linux com e2fsprogs e cerca de 3 GB livres.
"""
import bz2
import hashlib
import lzma
import os
import re
import shutil
import struct
import subprocess
import sys
import tempfile
import zipfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
VENDOR_API = "202604"


class Refused(Exception):
    pass


def need(ok, why):
    if not ok:
        raise Refused(why)


def run(*cmd, **kw):
    r = subprocess.run([str(c) for c in cmd], capture_output=True, **kw)
    need(r.returncode == 0, f"{cmd[0]}: {r.stderr.decode(errors='replace').strip()[-400:]}")
    return r.stdout


# --- OTA payload -----------------------------------------------------------

def protobuf(b):
    """[(field, value)] of one message."""
    out, i = [], 0

    def varint():
        nonlocal i
        value = shift = 0
        while True:
            c = b[i]
            i += 1
            value |= (c & 127) << shift
            shift += 7
            if c < 128:
                return value
    while i < len(b):
        key = varint()
        if key & 7 == 0:
            value = varint()
        else:
            size = varint() if key & 7 == 2 else {1: 8, 5: 4}[key & 7]
            value, i = b[i:i + size], i + size
        out.append((key >> 3, value))
    return out


def field(message, number, default=None):
    return next((v for n, v in message if n == number), default)


def extract(ota: Path, wanted, out: Path):
    """Partitions of a full OTA, each checked against the hash in the payload."""
    info = zipfile.ZipFile(ota).getinfo("payload.bin")
    need(info.compress_type == 0, "payload comprimido")
    with ota.open("rb") as f:
        f.seek(info.header_offset + 26)
        base = info.header_offset + 30 + sum(struct.unpack("<HH", f.read(4)))
        f.seek(base)
        magic, _, manifest_size, sig_size = struct.unpack(">4sQQI", f.read(24))
        need(magic == b"CrAU", "payload.bin inválido")
        manifest = protobuf(f.read(manifest_size))
        data = base + 24 + manifest_size + sig_size
        block = field(manifest, 3, 4096)
        found = set()
        for part in (protobuf(v) for n, v in manifest if n == 13):
            name = field(part, 1).decode()
            if name not in wanted:
                continue
            found.add(name)
            target = protobuf(field(part, 7))
            with (out / f"{name}.img").open("w+b") as img:
                img.truncate(field(target, 1))

                def apply(raw):
                    op = protobuf(raw)
                    kind = field(op, 1, 0)
                    if kind in (6, 7):  # zero, discard
                        return
                    need(kind in (0, 1, 8), f"{name}: não é um OTA completo (operação {kind})")
                    blob = os.pread(f.fileno(), field(op, 3), data + field(op, 2, 0))
                    blob = {0: bytes, 1: bz2.decompress, 8: lzma.decompress}[kind](blob)
                    at = 0
                    for extent in (protobuf(v) for n, v in op if n == 6):
                        size = field(extent, 2) * block
                        os.pwrite(img.fileno(), blob[at:at + size], field(extent, 1, 0) * block)
                        at += size
                with ThreadPoolExecutor() as pool:
                    list(pool.map(apply, [v for n, v in part if n == 8]))
                img.seek(0)
                need(hashlib.file_digest(img, "sha256").digest() == field(target, 2), f"{name}: soma não confere")
    need(found == set(wanted), f"faltam partições: {set(wanted) - found}")


# --- ext4 ------------------------------------------------------------------

class Ext4:
    """Edits an image in place with debugfs; the partition keeps its size."""

    def __init__(self, image: Path):
        self.image = image

    def _debugfs(self, command, *flags):
        r = subprocess.run(["debugfs", *flags, "-R", command, str(self.image)], capture_output=True)
        errors = [e for e in r.stderr.decode().splitlines() if not e.startswith("debugfs 1.")]
        need(not errors, f"{command}: {errors}")
        return r.stdout

    def read(self, path) -> bytes:
        return self._debugfs(f"cat {path}")

    def exists(self, path) -> bool:
        r = subprocess.run(["debugfs", "-R", f"stat {path}", str(self.image)], capture_output=True)
        return b"Inode:" in r.stdout

    def label(self, path) -> str:
        return re.search(r'= "([^"\\]+)', self._debugfs(f"ea_get {path} security.selinux").decode())[1] \
            if self.exists(path) else ""

    def _finish(self, path, mode, group, label):
        for what, value in (("mode", oct(mode).replace("0o", "0")), ("uid", 0), ("gid", group)):
            self._debugfs(f"sif {path} {what} {value}", "-w")
        with tempfile.NamedTemporaryFile() as t:
            t.write(label.encode() + b"\0")
            t.flush()
            self._debugfs(f"ea_set -f {t.name} {path} security.selinux", "-w")

    def mkdir(self, path):
        self._debugfs(f"mkdir {path}", "-w")
        self._finish(path, 0o40755, 0, "u:object_r:system_file:s0")

    def write(self, path, content: bytes, mode=0o644, group=0, label="u:object_r:system_file:s0"):
        if self.exists(path):
            self._debugfs(f"rm {path}", "-w")
        with tempfile.NamedTemporaryFile() as t:
            t.write(content)
            t.flush()
            self._debugfs(f"write {t.name} {path}", "-w")
        self._finish(path, 0o100000 | mode, group, label)
        need(self.read(path) == content, f"{path}: gravação não confere")

    def check(self):
        r = subprocess.run(["e2fsck", "-fn", str(self.image)], capture_output=True, text=True)
        need(r.returncode == 0, f"e2fsck: {r.stdout[-600:]}")


def add_valhalla(work: Path, daemon: bytes, controls: bytes, apk: bytes):
    fs = Ext4(work / "system_ext.img")
    odm = Ext4(work / "odm.img")
    se = "/etc/selinux"
    policy = fs.read(f"{se}/system_ext_sepolicy.cil")
    mapping = fs.read(f"{se}/mapping/{VENDOR_API}.cil")
    recorded = fs.read(f"{se}/system_ext_sepolicy_and_mapping.sha256")
    need(b"valhalla" not in policy, "esta imagem já tem o Valhalla")
    need(hashlib.sha256(policy + mapping).hexdigest().encode() == recorded.strip(), "política com soma inesperada")
    # init only uses the precompiled policy while these two agree. Ours differs,
    # so the device compiles the policy at boot, as it is designed to do.
    need(odm.read(f"{se}/precompiled_sepolicy.system_ext_sepolicy_and_mapping.sha256") == recorded,
         "a política pré-compilada não é a desta imagem")

    policy += (ROOT / "rom/package/valhalla.cil").read_bytes()
    contexts = fs.read(f"{se}/system_ext_file_contexts") + (ROOT / "rom/sepolicy/private/file_contexts").read_bytes()
    for name, content in (("system_ext_sepolicy.cil", policy), ("system_ext_file_contexts", contexts),
                          ("system_ext_sepolicy_and_mapping.sha256",
                           hashlib.sha256(policy + mapping).hexdigest().encode() + b"\n")):
        fs.write(f"{se}/{name}", content, label=fs.label(f"{se}/{name}"))

    fs.write("/bin/valhallad", daemon, 0o755, 2000, "u:object_r:valhallad_exec:s0")
    fs.write("/etc/init/valhallad.rc", (ROOT / "supervisor/valhallad.rc").read_bytes())
    fs.write("/bin/valhalla-input", controls, 0o755, 2000, "u:object_r:valhalla_input_exec:s0")
    fs.write("/etc/init/valhalla-input.rc", (ROOT / "supervisor/valhalla-input.rc").read_bytes())
    for folder in ("/usr", "/usr/idc"):
        if not fs.exists(folder):
            fs.mkdir(folder)
    fs.write("/usr/idc/Valhalla_Touch.idc", (ROOT / "supervisor/Valhalla_Touch.idc").read_bytes())
    feature = "org.valhallaos.supervisor.xml"
    fs.write(f"/etc/permissions/{feature}", (ROOT / "android/launcher" / feature).read_bytes())
    fs.mkdir("/priv-app/ValhallaLauncher")
    fs.write("/priv-app/ValhallaLauncher/ValhallaLauncher.apk", apk)
    fs.check()


def main():
    if len(sys.argv) != 6:
        sys.exit(__doc__)
    ota, daemon, controls, apk, out = map(Path, sys.argv[1:])
    out.mkdir(parents=True, exist_ok=True)
    for binary in (daemon, controls):
        need(binary.read_bytes()[:4] == b"\x7fELF" and binary.read_bytes()[18] == 183, f"{binary.name} não é arm64")
    need(zipfile.is_zipfile(apk), "launcher.apk inválido")
    with tempfile.TemporaryDirectory(dir=out) as d:
        work = Path(d)
        extract(ota, ["system_ext", "odm", "vbmeta"], work)
        flags, = struct.unpack(">I", (work / "vbmeta.img").read_bytes()[120:124])
        need(flags == 3, "a verificação de partições está ligada: imagem modificada não iniciaria")
        build = re.search(r"^ro\.system_ext\.build\.version\.incremental=(\w+)$",
                          Ext4(work / "system_ext.img").read("/etc/build.prop").decode(), re.M)[1]
        add_valhalla(work, daemon.read_bytes(), controls.read_bytes(), apk.read_bytes())
        os.replace(work / "system_ext.img", out / "system_ext.img")
    (out / "build.txt").write_text(build + "\n")
    for name in ("instalar.sh", "instalar.bat", "instalar.ps1", "LEIA-ME.md"):
        shutil.copy(ROOT / "rom/package" / name, out)
    sums = "".join(f"{hashlib.sha256(f.read_bytes()).hexdigest()}  {f.name}\n" for f in sorted(out.glob("*.img")))
    (out / "SHA256SUMS").write_text(sums)
    print(sums + f"Pronto, sobre a LineageOS {build}.")


if __name__ == "__main__":
    try:
        main()
    except Refused as e:
        sys.exit(f"recusado: {e}")
