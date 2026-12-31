#!/usr/bin/env python3
"""Monta o Valhalla OS sobre a imagem oficial da LineageOS, sem compilar o Android.

  package.py lineage-24.0-...-odin2portal-signed.zip valhallad valhalla-input launcher.apk saida/ [MindTheGapps.zip]

Gera system_ext.img (serviço, launcher e regras SELinux) e, à parte, vendor_boot-692.img
(só a tabela da GPU, para o Ultra) com a original para voltar. O kernel fica o da LineageOS. Com o pacote do Google que já está no aparelho, leva
também os arquivos que ele pôs nesta partição, que a gravação apagaria. Só cria arquivos em saida/; não fala com o aparelho.
Qualquer diferença do que foi verificado na imagem oficial interrompe tudo.
Precisa de debugfs e e2fsck (e2fsprogs; no Windows, os do Cygwin) no PATH e de
cerca de 3 GB livres.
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
import threading
import zipfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(Path(__file__).resolve().parent))
VENDOR_API = "202604"


PRIVILEGED = {"android.permission.DUMP", "android.permission.BLUETOOTH_PRIVILEGED",
              "android.permission.STATUS_BAR", "android.permission.REBOOT",
              "android.permission.WRITE_SECURE_SETTINGS", "android.permission.MODIFY_AUDIO_ROUTING",
              "android.permission.SET_TIME_ZONE"}  # what the launcher asks for, see its manifest

# LineageOS's updater would replace this partition, and Valhalla with it. The
# rest is a phone's: emergency card, wallet, wallpapers and phone backups.
NOT_HERE = ("/priv-app/LineageSetupWizard", "/priv-app/Updater", "/priv-app/EmergencyInfo", "/priv-app/QuickAccessWallet",
            "/priv-app/ThemePicker", "/priv-app/Seedvault", "/app/LocalContactsBackup")


class Refused(Exception):
    pass


def need(ok, why):
    if not ok:
        raise Refused(why)


def run(*cmd, **kw):
    r = subprocess.run([str(c) for c in cmd], capture_output=True, **kw)
    need(r.returncode == 0, f"{cmd[0]}: {r.stderr.decode(errors='replace').strip()[-400:]}")
    return r.stdout


def text(path: Path) -> bytes:
    """A file of ours for the device: a Windows checkout may have CRLF, init refuses it."""
    return path.read_bytes().replace(b"\r\n", b"\n")


_seek = threading.Lock()


def read_at(f, size, at):
    if hasattr(os, "pread"):
        return os.pread(f.fileno(), size, at)
    with _seek:
        f.seek(at)
        return f.read(size)


def write_at(f, data, at):
    with _seek:
        f.seek(at)
        f.write(data)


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
                    blob = read_at(f, field(op, 3), data + field(op, 2, 0))
                    blob = {0: bytes, 1: bz2.decompress, 8: lzma.decompress}[kind](blob)
                    at = 0
                    for extent in (protobuf(v) for n, v in op if n == 6):
                        size = field(extent, 2) * block
                        write_at(img, blob[at:at + size], field(extent, 1, 0) * block)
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
        self.scratch = image.with_name("debugfs.tmp")

    def _feed(self, command, content: bytes):
        """`command` with {} replaced by a file holding content."""
        self.scratch.write_bytes(content)
        self._debugfs(command.format(self.scratch.as_posix()), "-w")
        self.scratch.unlink()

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
        self._feed(f"ea_set -f {{}} {path} security.selinux", label.encode() + b"\0")

    def mkdir(self, path):
        self._debugfs(f"mkdir {path}", "-w")
        self._finish(path, 0o40755, 0, "u:object_r:system_file:s0")

    def write(self, path, content: bytes, mode=0o644, group=0, label="u:object_r:system_file:s0"):
        if self.exists(path):
            self._debugfs(f"rm {path}", "-w")
        # Older debugfs only writes into its current folder, and takes one command per -R.
        folder, name = path.rsplit("/", 1)
        script = self.image.with_name("debugfs.cmd")
        self.scratch.write_bytes(content)
        script.write_bytes(f"cd {folder}\nwrite {self.scratch.as_posix()} {name}\n".encode())
        r = subprocess.run(["debugfs", "-w", "-f", script.as_posix(), str(self.image)], capture_output=True)
        errors = [e for e in r.stderr.decode().splitlines() if not e.startswith("debugfs 1.")]
        need(not errors, f"write {path}: {errors}")
        self.scratch.unlink()
        script.unlink()
        self._finish(path, 0o100000 | mode, group, label)
        need(self.read(path) == content, f"{path}: gravação não confere")

    def remove(self, folder):
        """A folder and all that is in it."""
        for line in self._debugfs(f"ls -p {folder}").decode().splitlines():
            field = line.split("/")
            if len(field) < 6 or field[5] in ("", ".", ".."):
                continue
            path = f"{folder}/{field[5]}"
            if field[2].startswith("04"):
                self.remove(path)
            else:
                self._debugfs(f"rm {path}", "-w")
        self._debugfs(f"rmdir {folder}", "-w")
        need(not self.exists(folder), f"{folder}: não saiu")

    def check(self):
        r = subprocess.run(["e2fsck", "-fn", str(self.image)], capture_output=True, text=True)
        need(r.returncode == 0, f"e2fsck: {r.stdout[-600:]}")


def google_files(package: Path, sdk: str) -> dict[str, bytes]:
    """What the Google package puts in system_ext, as its own installer does."""
    prefix = "system/system_ext/"
    with zipfile.ZipFile(package) as z:
        need(z.testzip() is None, "pacote do Google corrompido")
        need(f"version={sdk}" in z.read("build.prop").decode().split(), "pacote do Google para outro Android")
        files = {"/" + n[len(prefix):]: z.read(n) for n in z.namelist() if n.startswith(prefix) and n[-1] != "/"}
    need(any("GoogleServicesFramework" in f for f in files), "pacote do Google inesperado")
    # The launcher welcomes the person itself (console/FirstRun.kt).
    files = {f: content for f, content in files.items() if not f.startswith("/priv-app/SetupWizard/")}
    need(all(re.fullmatch(r"/[\w./-]+", f) and ".." not in f for f in files), "nome estranho no pacote do Google")
    return files


def add_valhalla(work: Path, daemon: bytes, controls: bytes, apk: bytes, google: dict[str, bytes]):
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

    policy += text(ROOT / "rom/package/valhalla.cil")
    contexts = fs.read(f"{se}/system_ext_file_contexts") + text(ROOT / "rom/sepolicy/private/file_contexts")
    for name, content in (("system_ext_sepolicy.cil", policy), ("system_ext_file_contexts", contexts),
                          ("system_ext_sepolicy_and_mapping.sha256",
                           hashlib.sha256(policy + mapping).hexdigest().encode() + b"\n")):
        fs.write(f"{se}/{name}", content, label=fs.label(f"{se}/{name}"))

    fs.write("/bin/valhallad", daemon, 0o755, 2000, "u:object_r:valhallad_exec:s0")
    fs.write("/etc/init/valhallad.rc", text(ROOT / "supervisor/valhallad.rc"))
    fs.write("/bin/valhalla-input", controls, 0o755, 2000, "u:object_r:valhalla_input_exec:s0")
    fs.write("/etc/init/valhalla-input.rc", text(ROOT / "supervisor/valhalla-input.rc"))
    for folder in ("/usr", "/usr/idc"):
        if not fs.exists(folder):
            fs.mkdir(folder)
    fs.write("/usr/idc/Valhalla_Touch.idc", text(ROOT / "supervisor/Valhalla_Touch.idc"))
    feature = "org.valhallaos.supervisor.xml"
    allowed = text(ROOT / "android/launcher" / feature)
    need(all(f'<permission name="{p}"'.encode() in allowed for p in PRIVILEGED),
         "o launcher pede permissão privilegiada sem declaração: o aparelho não terminaria de ligar")
    fs.write(f"/etc/permissions/{feature}", allowed)
    for folder, source in (("/etc/default-permissions", "default-permissions.xml"), ("/etc/sysconfig", "sysconfig.xml")):
        if not fs.exists(folder):
            fs.mkdir(folder)
        fs.write(f"{folder}/org.valhallaos.launcher.xml", text(ROOT / "rom/package" / source))
    fs.write("/etc/init/valhalla.rc", text(ROOT / "rom/package/valhalla.rc"))
    if not fs.exists("/media"):
        fs.mkdir("/media")
    fs.write("/media/bootanimation.zip", (ROOT / "rom/package/bootanimation.zip").read_bytes())
    if not fs.exists("/overlay"):
        fs.mkdir("/overlay")
    for overlay in ("ValhallaFramework.apk", "ValhallaSystemUI.apk", "ValhallaPermission.apk"):
        fs.write(f"/overlay/{overlay}", (ROOT / "rom/package" / overlay).read_bytes())
    for app in NOT_HERE:
        fs.remove(app)
    fs.mkdir("/etc/valhalla")
    fs.write("/etc/valhalla/enxuto.sh", text(ROOT / "rom/package/enxuto.sh"))
    fs.mkdir("/priv-app/ValhallaLauncher")
    fs.write("/priv-app/ValhallaLauncher/ValhallaLauncher.apk", apk)
    for path, content in google.items():
        folder = path.rsplit("/", 1)[0]
        if not fs.exists(folder):
            fs.mkdir(folder)
        fs.write(path, content)
    fs.check()


def main():
    if len(sys.argv) not in (6, 7):
        sys.exit(__doc__)
    ota, daemon, controls, apk, out, *google = map(Path, sys.argv[1:])
    out.mkdir(parents=True, exist_ok=True)
    for binary in (daemon, controls):
        need(binary.read_bytes()[:4] == b"\x7fELF" and binary.read_bytes()[18] == 183, f"{binary.name} não é arm64")
    need(zipfile.is_zipfile(apk), "launcher.apk inválido")
    with tempfile.TemporaryDirectory(dir=out) as d:
        work = Path(d)
        extract(ota, ["system_ext", "odm", "vbmeta", "vendor_boot", "vendor_dlkm"], work)
        flags, = struct.unpack(">I", (work / "vbmeta.img").read_bytes()[120:124])
        need(flags == 3, "a verificação de partições está ligada: imagem modificada não iniciaria")
        props = dict(re.findall(r"^ro\.system_ext\.build\.version\.(\w+)=(\w+)$",
                                Ext4(work / "system_ext.img").read("/etc/build.prop").decode(), re.M))
        build = props["incremental"]
        extra = google_files(google[0], props["sdk"]) if google else {}
        add_valhalla(work, daemon.read_bytes(), controls.read_bytes(), apk.read_bytes(), extra)
        os.replace(work / "system_ext.img", out / "system_ext.img")
        import gpu_lineage
        try:
            (out / "vendor_boot-692.img").write_bytes(gpu_lineage.patch((work / "vendor_boot.img").read_bytes()))
        except gpu_lineage.g.Refused as e:
            raise Refused(f"GPU: {e}")
        os.replace(work / "vendor_boot.img", out / "vendor_boot-original.img")
        import controle
        dlkm = work / "vendor_dlkm.img"
        try:
            (out / "vendor_dlkm-controle.img").write_bytes(controle.patch(dlkm.read_bytes(), Ext4(dlkm).read(controle.MODULE)))
        except controle.Refused as e:
            raise Refused(f"controle: {e}")
        os.replace(dlkm, out / "vendor_dlkm-original.img")
    (out / "build.txt").write_text(build + "\n", newline="\n")
    (out / "google.txt").write_text(("sim" if google else "nao") + "\n", newline="\n")
    (out / "instalar.sh").write_bytes(text(ROOT / "rom/package/instalar.sh"))
    for name in ("instalar.bat", "instalar.ps1", "LEIA-ME.md"):
        shutil.copy(ROOT / "rom/package" / name, out)
    sums = "".join(f"{hashlib.sha256(f.read_bytes()).hexdigest()}  {f.name}\n" for f in sorted(out.glob("*.img")))
    (out / "SHA256SUMS").write_text(sums, newline="\n")
    print(sums + f"Pronto, sobre a LineageOS {build}.")


if __name__ == "__main__":
    try:
        main()
    except Refused as e:
        sys.exit(f"recusado: {e}")
