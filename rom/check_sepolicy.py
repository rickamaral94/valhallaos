#!/usr/bin/env python3
"""Compila a política SELinux do Portal com as regras do Valhalla, sem a árvore
completa do Android. Precisa de m4, checkpolicy 3.8 ou mais novo e dos repositórios LineageOS:

  check_sepolicy.py <pasta com android_system_sepolicy, android_hardware_ayn,
                     android_device_qcom_sepolicy(_vndr), ...>

checkpolicy recusa a política se uma regra violar um neverallow do Android.
"""
import re
import subprocess
import sys
import tempfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

ORDER = ["flagging_macros", "security_classes", "initial_sids", "access_vectors", "global_macros",
         "neverallow_macros", "mls_macros", "mls_decl", "mls", "policy_capabilities", "te_macros",
         "ioctl_defines", "ioctl_macros", "nlmsg_defines", "nlmsg_macros", None, "roles_decl", "roles",
         "users", "initial_sid_contexts", "fs_use", "genfs_contexts", "port_contexts"]
# From device/lineage/sepolicy, used by hardware/ayn.
LINEAGE = "define(`rw_dir_file', `r_dir_file($1, $2)\nallow $1 $2:file w_file_perms;')\n"
MIDDLE = ORDER.index(None)
DEFS = dict(mls_num_sens=1, mls_num_cats=1024, target_arch="arm64", target_with_asan="false",
            target_with_dexpreopt="true", target_with_native_coverage="false",
            target_full_treble="true", target_compatible_property="true",
            target_treble_sysprop_neverallow="true", target_enforce_sysprop_owner="true",
            target_exclude_build_test="false", target_requires_insecure_execmem_for_swiftshader="false",
            target_enforce_debugfs_restriction="true", target_recovery="false",
            target_restricts_ashmem_usage="true", target_board_api_level=33)


def rank(f: Path):
    if f.name in ORDER:
        return ORDER.index(f.name)
    return MIDDLE if f.name == "attributes" or f.suffix == ".te" else None


def compile_policy(dirs, variant: str, out: Path) -> subprocess.CompletedProcess:
    files = []
    for d in dirs:
        if not d.is_dir():
            if "qcom_sepolicy/" in str(d):
                continue  # listed by SEPolicy.mk, empty in this branch
            sys.exit(f"faltando: {d}")
        files += [f for f in sorted(d.iterdir()) if f.is_file() and rank(f) is not None]
    files.sort(key=lambda f: (rank(f), f.name != "attributes"))
    nl = out / "nl"
    nl.write_text("\n")
    lineage = out / "lineage_te_macros"
    lineage.write_text(LINEAGE)
    files.insert(next(i for i, f in enumerate(files) if rank(f) >= MIDDLE), lineage)
    args = [str(a) for f in files for a in (f, nl)]
    flags = {m for f in files for m in re.findall(r"RELEASE_\w+", f.read_text())}
    defs = [f"-Dtarget_flag_{name}=true" for name in sorted(flags)]
    defs += [f"-D{k}={v}" for k, v in {**DEFS, "target_build_variant": variant}.items()]
    conf = out / f"{variant}.conf"
    with conf.open("w") as sink:
        m4 = subprocess.run(["m4", *defs, "-s", *args], stdout=sink, stderr=subprocess.PIPE, text=True)
    if m4.returncode:
        sys.exit("m4: " + m4.stderr[-500:])
    # The kernel compares 16 bits of an ioctl; Android's checkpolicy cuts the
    # rest off, the upstream one refuses it.
    conf.write_text(re.sub(r"\b0x[0-9a-fA-F]{4}([0-9a-fA-F]{4})\b", r"0x\1", conf.read_text()))
    return subprocess.run(["checkpolicy", "-M", "-c", "30", "-o", str(out / f"{variant}.bin"), str(conf)],
                          capture_output=True, text=True)


def main() -> None:
    src, ours = Path(sys.argv[1]), Path(__file__).resolve().parent / "sepolicy"
    plat, qcom = src / "android_system_sepolicy", src / "android_device_qcom_sepolicy" / "generic"
    vndr, ayn = src / "android_device_qcom_sepolicy_vndr", src / "android_hardware_ayn/sepolicy/qti"
    # Same order as the SEPolicy.mk files: a type must come before its uses.
    base = [plat / "flagging", plat / "public", plat / "private",
            qcom / "public", qcom / "public/attribute", ayn / "public", qcom / "private", ayn / "private",
            qcom / "product/public", qcom / "product/private", plat / "vendor",
            vndr / "generic/vendor/common", vndr / "generic/vendor/common/attribute",
            vndr / "qva/vendor/common", vndr / "generic/vendor/kalama", vndr / "qva/vendor/kalama",
            ayn / "vendor", src / "android_device_ayn_qcs8550-common/sepolicy/vendor"]
    if not qcom.is_dir():
        sys.exit(f"faltando: {qcom}")
    ours_added = (base[:6] + [ours / "public"] + base[6:8] + [ours / "private"] + base[8:] + [ours / "vendor"])
    jobs = [(v, label, dirs) for v in ("user", "userdebug")
            for label, dirs in (("sem Valhalla", base), ("com Valhalla", ours_added))]

    def run(job):
        variant, _, dirs = job
        if variant == "userdebug":
            at = dirs.index(ayn / "vendor")
            dirs = [*dirs[:at], vndr / "generic/vendor/test", vndr / "qva/vendor/test",
                    vndr / "qva/vendor/test/sysmonapp", *dirs[at:]]
        with tempfile.TemporaryDirectory() as tmp:
            return compile_policy(dirs, variant, Path(tmp))

    with ThreadPoolExecutor(4) as pool:
        results = list(pool.map(run, jobs))
    for (variant, label, _), r in zip(jobs, results):
        print(f"{variant:9} {label}: {'OK' if r.returncode == 0 else 'FALHOU'}")
        if r.returncode:
            print("\n".join(x for x in (r.stderr + r.stdout).splitlines() if "WARNING" not in x)[:3000])
    sys.exit(any(r.returncode for r in results))


if __name__ == "__main__":
    main()
