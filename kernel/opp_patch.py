#!/usr/bin/env python3
"""Gerador/validador de patch OPP (DTS + config fragment) — Valhalla OS v1.

Dry-run/offline: NÃO baixa kernel, NÃO escreve no aparelho, NÃO aplica patch.
A partir de um inventário JSON de OPPs reais (lido read-only do Portal),
gera para cada estágio OC um fragmento DTS overlay + config fragment +
patch unificado + manifesto, sempre:

- só CPU prime (Cortex-X3) e GPU (Adreno 740); demais clusters stock;
- estágios fixos OC1 3240/692, OC2 3280/704, OC3 3320/712, OC4 3360/719 MHz;
- teto duro 3360/719 MHz — qualquer clock acima é rejeitado;
- SEM overvolt: o OPP novo herda exatamente a voltagem/corner do OPP stock
  máximo (3200/680 MHz). Inventário com voltagem maior acima do stock, ou
  voltagem não monotônica, é rejeitado.

Honestidade de integração: labels DTS, voltagens e campos de bus da GPU vêm
do inventário (medido no aparelho/árvore real), nunca chutados aqui. Se o
inventário for de exemplo, ou faltar campo necessário, a saída sai marcada
DRAFT / NÃO APLICAR, com os bloqueios listados no manifesto. Mesmo um
inventário medido gera apenas candidato: compilar com dtc contra a árvore
real do kernel do Portal e revisar são gates humanos (ver kernel/README.md).
"""
import argparse
import difflib
import hashlib
import json
import re
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
TEMPLATES = HERE / "templates"

STOCK_MHZ = {"cpu_prime": 3200, "gpu": 680}
CEILING_MHZ = {"cpu_prime": 3360, "gpu": 719}
# Clusters que ficam stock na v1: teto = stock, sem exceção.
STOCK_ONLY_MHZ = {"cpu_performance": 2800, "cpu_efficiency": 2000}
STAGES = {
    "oc1": {"cpu_prime": 3240, "gpu": 692},
    "oc2": {"cpu_prime": 3280, "gpu": 704},
    "oc3": {"cpu_prime": 3320, "gpu": 712},
    "oc4-max": {"cpu_prime": 3360, "gpu": 719},
}
LABEL_RE = re.compile(r"^[A-Za-z_][A-Za-z0-9_]*$")
PLACEHOLDER_RE = re.compile(r"(TODO|XXX|REPLACE|CHANGEME|PLACEHOLDER)", re.I)


class ValidationError(ValueError):
    """Inventário/estágio inválido; .errors lista todos os motivos."""

    def __init__(self, errors):
        self.errors = list(errors)
        super().__init__("; ".join(self.errors))


def _is_int(v):
    return isinstance(v, int) and not isinstance(v, bool)


def validate_stage_pair(cpu_mhz, gpu_mhz):
    """Rejeita qualquer par fora dos estágios v1 ou acima do teto."""
    errors = []
    for domain, mhz in (("cpu_prime", cpu_mhz), ("gpu", gpu_mhz)):
        if not _is_int(mhz):
            errors.append(f"{domain}: clock não inteiro: {mhz!r}")
        elif mhz > CEILING_MHZ[domain]:
            errors.append(
                f"{domain}: {mhz} MHz acima do teto v1 {CEILING_MHZ[domain]} MHz")
        elif mhz <= STOCK_MHZ[domain]:
            errors.append(
                f"{domain}: {mhz} MHz não é estágio OC (stock {STOCK_MHZ[domain]})")
    if not errors and {"cpu_prime": cpu_mhz, "gpu": gpu_mhz} not in STAGES.values():
        errors.append(f"par {cpu_mhz}/{gpu_mhz} MHz fora dos estágios v1 "
                      f"{[(s['cpu_prime'], s['gpu']) for s in STAGES.values()]}")
    if errors:
        raise ValidationError(errors)
    return True


def _voltage_of(opp):
    """(tipo, valor) comparável da voltagem, ou (None, None)."""
    if _is_int(opp.get("voltage_uv")) and opp["voltage_uv"] > 0:
        return "voltage_uv", opp["voltage_uv"]
    if _is_int(opp.get("corner_rank")) and opp["corner_rank"] >= 0:
        return "corner_rank", opp["corner_rank"]
    return None, None


def _validate_domain(name, domain, errors):
    """Valida um domínio; devolve dict normalizado ou None."""
    if not isinstance(domain, dict):
        errors.append(f"{name}: domínio ausente ou não é objeto")
        return None
    stock = STOCK_MHZ.get(name, STOCK_ONLY_MHZ.get(name))
    ceiling = CEILING_MHZ.get(name, stock)
    if domain.get("stock_max_mhz") != stock:
        errors.append(f"{name}: stock_max_mhz={domain.get('stock_max_mhz')!r}, "
                      f"esperado {stock} (inventário de outro bin/aparelho?)")
    label = domain.get("dts_label", "")
    if not isinstance(label, str) or not LABEL_RE.match(label) \
            or PLACEHOLDER_RE.search(label):
        errors.append(f"{name}: dts_label inválido/placeholder: {label!r} "
                      "(copiar o label real da árvore do Portal)")
    opps = domain.get("opps")
    if not isinstance(opps, list) or not opps:
        errors.append(f"{name}: opps vazio/ausente")
        return None
    seen, prev_mhz, prev_volt, volt_kind = set(), None, None, None
    stock_opp = None
    for opp in opps:
        if not isinstance(opp, dict) or not _is_int(opp.get("mhz")):
            errors.append(f"{name}: OPP sem mhz inteiro: {opp!r}")
            continue
        mhz = opp["mhz"]
        if mhz in seen:
            errors.append(f"{name}: OPP duplicado {mhz} MHz")
        seen.add(mhz)
        if prev_mhz is not None and mhz <= prev_mhz:
            errors.append(f"{name}: OPPs fora de ordem crescente em {mhz} MHz")
        prev_mhz = mhz
        if mhz > ceiling:
            errors.append(f"{name}: OPP {mhz} MHz acima do teto v1 {ceiling} MHz")
        kind, volt = _voltage_of(opp)
        if kind is None:
            errors.append(f"{name} {mhz} MHz: sem voltage_uv nem corner_rank "
                          "(sem voltagem comparável não dá para provar 'sem overvolt')")
            continue
        if volt_kind is None:
            volt_kind = kind
        elif kind != volt_kind:
            errors.append(f"{name}: mistura voltage_uv e corner_rank; usar um só tipo")
        if prev_volt is not None and volt < prev_volt:
            errors.append(f"{name}: voltagem cai em {mhz} MHz (não monotônica)")
        prev_volt = volt
        if mhz == stock:
            stock_opp = opp
    if stock_opp is None:
        errors.append(f"{name}: falta o OPP stock máximo {stock} MHz no inventário")
        return None
    _, stock_volt = _voltage_of(stock_opp)
    for opp in opps:
        if not isinstance(opp, dict) or not _is_int(opp.get("mhz")):
            continue
        kind, volt = _voltage_of(opp)
        if volt is not None and opp["mhz"] > stock and volt > stock_volt:
            errors.append(
                f"{name}: OVERVOLT — {opp['mhz']} MHz pede {kind}={volt} > "
                f"stock máximo {stock_volt}; v1 é sem overvolt, estágio rejeitado")
    return {"label": label, "stock_opp": stock_opp, "volt_kind": volt_kind,
            "stock_voltage": stock_volt, "opps": opps,
            "gpu_bus": domain.get("stock_top_bus")}


def validate_inventory(inv, require_measured=False):
    """Valida o inventário inteiro; devolve resumo normalizado.

    Levanta ValidationError com todos os motivos. `require_measured=True`
    rejeita inventário de exemplo/sintético.
    """
    errors = []
    if not isinstance(inv, dict):
        raise ValidationError(["inventário não é um objeto JSON"])
    if inv.get("schema_version") != 1:
        errors.append(f"schema_version={inv.get('schema_version')!r}, esperado 1")
    device = str(inv.get("device", ""))
    if "Odin 2 Portal" not in device:
        errors.append(f"device={device!r}: esperado AYN Odin 2 Portal (Pro)")
    soc = str(inv.get("soc", ""))
    if soc not in ("SM8550", "Snapdragon 8 Gen 2"):
        errors.append(f"soc={soc!r}: esperado SM8550 / Snapdragon 8 Gen 2")
    prov = inv.get("provenance") or {}
    kind = prov.get("kind")
    if kind not in ("measured_readonly", "example"):
        errors.append("provenance.kind deve ser 'measured_readonly' ou 'example'")
    if not prov.get("source"):
        errors.append("provenance.source ausente (de onde vieram as OPPs?)")
    if require_measured and kind != "measured_readonly":
        errors.append("inventário não medido (example/sintético) com "
                      "--require-measured: recusado para uso real")
    domains_in = inv.get("domains") or {}
    domains = {}
    for name in ("cpu_prime", "gpu"):
        domains[name] = _validate_domain(name, domains_in.get(name), errors)
    for name in STOCK_ONLY_MHZ:  # se inventariados, têm de estar stock
        if name in domains_in:
            domains[name] = _validate_domain(name, domains_in[name], errors)
    unknown = set(domains_in) - {"cpu_prime", "gpu", *STOCK_ONLY_MHZ}
    if unknown:
        errors.append(f"domínios desconhecidos no inventário: {sorted(unknown)}")
    if errors:
        raise ValidationError(errors)
    return {"device": device, "soc": soc, "provenance": prov, "domains": domains}


def apply_blockers(summary):
    """Motivos pelos quais a saída ainda NÃO é candidata a aplicar."""
    blockers = []
    if summary["provenance"].get("kind") != "measured_readonly":
        blockers.append("inventário de exemplo/sintético, não medido no Portal")
    cpu = summary["domains"]["cpu_prime"]
    if cpu["volt_kind"] != "voltage_uv":
        blockers.append("cpu_prime sem voltage_uv (só corner_rank): opp-microvolt "
                        "não pode ser preenchido sem o valor real da árvore")
    gpu = summary["domains"]["gpu"]
    bus = gpu.get("gpu_bus") or {}
    for field in ("bus_freq", "bus_min", "bus_max"):
        if not _is_int(bus.get(field)):
            blockers.append(f"gpu.stock_top_bus.{field} ausente: copiar do "
                            "pwrlevel stock máximo real (nunca chutar)")
    return blockers


def _render(template_name, values):
    text = (TEMPLATES / template_name).read_text(encoding="utf-8")
    for key, value in values.items():
        text = text.replace("{{" + key + "}}", str(value))
    left = re.findall(r"\{\{[A-Z_]+\}\}", text)
    if left:
        raise ValidationError([f"template {template_name}: placeholders sem "
                               f"preencher: {sorted(set(left))}"])
    return text


def _volt_comment(domain_summary):
    kind, volt = domain_summary["volt_kind"], domain_summary["stock_voltage"]
    if kind == "voltage_uv":
        return f"{volt} uV (herdado do OPP stock máximo, sem overvolt)"
    return f"corner_rank={volt} (mesmo corner do stock máximo, sem overvolt)"


def generate_stage(inv, stage_id, require_measured=False):
    """Gera os artefatos de um estágio. Devolve dict nome->conteúdo + manifesto."""
    if stage_id not in STAGES:
        raise ValidationError([f"estágio desconhecido: {stage_id!r} "
                               f"(válidos: {sorted(STAGES)})"])
    stage = STAGES[stage_id]
    validate_stage_pair(stage["cpu_prime"], stage["gpu"])
    summary = validate_inventory(inv, require_measured=require_measured)
    blockers = apply_blockers(summary)
    draft = bool(blockers)
    cpu, gpu = summary["domains"]["cpu_prime"], summary["domains"]["gpu"]
    banner = ("DRAFT — NÃO APLICAR / NÃO FLASHAR" if draft else
              "CANDIDATO — ainda exige dtc contra a árvore real + revisão + gates")
    common = {
        "STAGE_ID": stage_id,
        "BANNER": banner,
        "DEVICE": summary["device"],
        "SOC": summary["soc"],
        "PROVENANCE_KIND": summary["provenance"].get("kind", "?"),
        "PROVENANCE_SOURCE": summary["provenance"].get("source", "?"),
        "CPU_STOCK_MHZ": STOCK_MHZ["cpu_prime"],
        "GPU_STOCK_MHZ": STOCK_MHZ["gpu"],
        "CPU_MHZ": stage["cpu_prime"],
        "GPU_MHZ": stage["gpu"],
        "CPU_HZ": stage["cpu_prime"] * 1_000_000,
        "GPU_HZ": stage["gpu"] * 1_000_000,
        "CPU_LABEL": cpu["label"],
        "GPU_LABEL": gpu["label"],
        "CPU_VOLTAGE_COMMENT": _volt_comment(cpu),
        "GPU_VOLTAGE_COMMENT": _volt_comment(gpu),
        "CPU_OPP_MICROVOLT_LINE": (
            f"\t\topp-microvolt = <{cpu['stock_voltage']}>;"
            if cpu["volt_kind"] == "voltage_uv" else
            "\t\t/* BLOQUEIO: inventário só tem corner_rank; preencher "
            "opp-microvolt com o valor real do OPP stock máximo. */"),
        "BLOCKERS_COMMENT": "\n".join(f" * - {b}" for b in blockers)
                            or " * - (nenhum bloqueio de inventário)",
        "BLOCKERS_COMMENT_CONFIG": "\n".join(f"# - {b}" for b in blockers)
                            or "# - (nenhum bloqueio de inventário)",
    }
    bus = gpu.get("gpu_bus") or {}
    for field, key in (("bus_freq", "GPU_BUS_FREQ"), ("bus_min", "GPU_BUS_MIN"),
                       ("bus_max", "GPU_BUS_MAX")):
        common[key] = bus.get(field, "/*BLOQUEIO:ausente*/ 0")
    dtsi = _render("valhallaos-opp-overlay.dtsi.in", common)
    config = _render("valhallaos-opp.config.in", common)
    rel_path = f"arch/arm64/boot/dts/qcom/valhallaos-odin2portal-opp-{stage_id}.dtsi"
    patch = "".join(difflib.unified_diff(
        [], dtsi.splitlines(keepends=True),
        fromfile="/dev/null", tofile=f"b/{rel_path}"))
    patch = (f"# Valhalla OS OPP {stage_id} ({stage['cpu_prime']}/{stage['gpu']} MHz, "
             f"sem overvolt) — {banner}\n"
             f"# Caminho AJUSTAR para a árvore real do kernel do Portal antes de aplicar.\n"
             + patch)
    manifest = {
        "stage": stage_id,
        "clocks_mhz": {"cpu_prime": stage["cpu_prime"], "gpu": stage["gpu"]},
        "stock_mhz": dict(STOCK_MHZ),
        "ceiling_mhz": dict(CEILING_MHZ),
        "voltage_policy": "stock_no_overvolt_v1",
        "inherited_voltage": {
            "cpu_prime": {cpu["volt_kind"]: cpu["stock_voltage"]},
            "gpu": {gpu["volt_kind"]: gpu["stock_voltage"]},
        },
        "provenance_kind": summary["provenance"].get("kind"),
        "apply_ready": not draft,
        "blockers": blockers,
        "inventory_sha256": hashlib.sha256(
            json.dumps(inv, sort_keys=True).encode()).hexdigest(),
        "files": [f"valhallaos-odin2portal-opp-{stage_id}.dtsi",
                  f"valhallaos-opp-{stage_id}.config",
                  f"valhallaos-opp-{stage_id}.patch",
                  f"valhallaos-opp-{stage_id}.manifest.json"],
        "gates": ["backup + firmware stock AYN confirmados",
                  "dtc compila contra a árvore real do Portal",
                  "revisão do binding CPU (cpufreq-hw?) e KGSL na árvore real",
                  "validação térmica sustentada do estágio anterior",
                  "rollback stock testado"],
    }
    return {
        manifest["files"][0]: dtsi,
        manifest["files"][1]: config,
        manifest["files"][2]: patch,
        manifest["files"][3]: json.dumps(manifest, ensure_ascii=False, indent=2) + "\n",
        "_manifest": manifest,
    }


def load_inventory(path):
    return json.loads(Path(path).read_text(encoding="utf-8"))


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    sub = ap.add_subparsers(dest="cmd", required=True)
    for name in ("validate", "generate"):
        p = sub.add_parser(name)
        p.add_argument("inventory", help="inventário JSON de OPPs")
        p.add_argument("--require-measured", action="store_true",
                       help="recusa inventário de exemplo/sintético")
        if name == "generate":
            p.add_argument("--stage", default="all",
                           choices=["all", *STAGES])
            p.add_argument("--out-dir", required=True)
            p.add_argument("--force", action="store_true",
                           help="sobrescreve arquivos existentes")
    a = ap.parse_args(argv)
    try:
        inv = load_inventory(a.inventory)
        summary = validate_inventory(inv, require_measured=a.require_measured)
        if a.cmd == "validate":
            print(json.dumps({
                "ok": True, "device": summary["device"],
                "provenance_kind": summary["provenance"].get("kind"),
                "apply_blockers": apply_blockers(summary),
                "stages": {k: v for k, v in STAGES.items()},
            }, ensure_ascii=False, indent=2))
            return 0
        stages = list(STAGES) if a.stage == "all" else [a.stage]
        out = Path(a.out_dir)
        for stage_id in stages:
            artifacts = generate_stage(inv, stage_id,
                                       require_measured=a.require_measured)
            manifest = artifacts.pop("_manifest")
            dest = out / stage_id
            dest.mkdir(parents=True, exist_ok=True)
            for fname, content in artifacts.items():
                target = dest / fname
                if target.exists() and not a.force:
                    raise ValidationError(
                        [f"{target} já existe (use --force para sobrescrever)"])
                target.write_text(content, encoding="utf-8")
            print(f"{stage_id}: {manifest['clocks_mhz']['cpu_prime']}/"
                  f"{manifest['clocks_mhz']['gpu']} MHz sem overvolt -> {dest} "
                  f"({'CANDIDATO' if manifest['apply_ready'] else 'DRAFT'})")
        return 0
    except (ValidationError, OSError, json.JSONDecodeError) as exc:
        errors = exc.errors if isinstance(exc, ValidationError) else [str(exc)]
        for e in errors:
            print(f"ERRO: {e}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
