#!/usr/bin/env bash
# Consumo de tokens de los subagentes de una sesión de Claude Code y
# comprobación del presupuesto de spec-loop (salida + escritura de caché).
#
# Uso: scripts/spec-loop-usage.sh <id de sesión | carpeta> [--desde <ISO 8601>]
#                                 [--aviso <tokens>] [--parada <tokens>]
# Salida: 0 dentro del presupuesto, 10 supera el aviso, 20 supera la parada,
#         2 no se ha podido medir (error de uso o sin transcripts).
set -euo pipefail

exec python3 -I - "$@" <<'PYTHON'
import argparse, collections, datetime, glob, json, os, sys

CAMPOS = ("input_tokens", "output_tokens",
          "cache_read_input_tokens", "cache_creation_input_tokens")


def error(mensaje):
    print(f"ERROR: {mensaje}", file=sys.stderr)
    sys.exit(2)


def instante(texto):
    try:
        t = datetime.datetime.fromisoformat(texto.replace("Z", "+00:00"))
    except (ValueError, AttributeError):
        error(f"instante ISO 8601 no válido: {texto}")
    return t if t.tzinfo else t.replace(tzinfo=datetime.timezone.utc)


p = argparse.ArgumentParser(prog="scripts/spec-loop-usage.sh")
p.add_argument("sesion", help="id de sesión o carpeta con agent-*.jsonl")
p.add_argument("--desde", help="contar solo los mensajes desde este instante")
p.add_argument("--aviso", type=int)
p.add_argument("--parada", type=int)
a = p.parse_args()

# Si solo se fija la parada y queda por debajo del aviso por defecto,
# el aviso pasa a ser la mitad, la misma proporción que por defecto.
parada = 3_000_000 if a.parada is None else a.parada
aviso = min(1_500_000, parada // 2) if a.aviso is None else a.aviso
if aviso <= 0 or parada <= 0 or aviso > parada:
    error("el presupuesto exige 0 < aviso <= parada")
desde = instante(a.desde) if a.desde else None

if os.path.isdir(a.sesion):
    carpetas = [a.sesion]
else:
    base = os.environ.get("CLAUDE_CONFIG_DIR") or os.path.expanduser("~/.claude")
    carpetas = glob.glob(os.path.join(
        glob.escape(base), "projects", "*", glob.escape(a.sesion), "subagents"))
ficheros = sorted({f for c in carpetas for f in glob.glob(
    os.path.join(glob.escape(c), "**", "agent-*.jsonl"), recursive=True)})
if not ficheros:
    error(f"no hay transcripts de subagentes para «{a.sesion}»")

filas, ilegibles = [], 0
# Un mensaje se escribe en varias líneas (una por bloque) que repiten su
# consumo: se cuenta una vez por identificador, con el mayor valor visto.
vistos = set()
for fichero in ficheros:
    papel = None
    try:
        with open(fichero[: -len(".jsonl")] + ".meta.json", encoding="utf-8") as m:
            papel = json.load(m).get("agentType")
    except (OSError, ValueError, AttributeError):
        pass
    mensajes = {}
    with open(fichero, encoding="utf-8", errors="replace") as t:
        for n, linea in enumerate(t):
            try:
                d = json.loads(linea)
                papel = papel or d.get("attributionAgent")
                m = d.get("message")
                uso = m.get("usage") if isinstance(m, dict) else None
                if not uso:
                    continue
                if desde and instante(d["timestamp"]) < desde:
                    continue
                clave = m.get("id") or d.get("uuid") or (fichero, n)
                maximo = mensajes.setdefault(clave, dict.fromkeys(CAMPOS, 0))
                for c in CAMPOS:
                    maximo[c] = max(maximo[c], int(uso.get(c) or 0))
            except (ValueError, KeyError, TypeError, AttributeError):
                if linea.strip():
                    ilegibles += 1
    suma = collections.Counter()
    for clave, uso in mensajes.items():
        if clave not in vistos:
            vistos.add(clave)
            suma.update(uso)
    if mensajes:
        nombre = os.path.basename(fichero)[: -len(".jsonl")]
        filas.append((papel or "desconocido", nombre, suma))

formato = "{:<14} {:<26} {:>10} {:>10} {:>12} {:>12}"
print(formato.format("papel", "transcript", "input", "output",
                     "cache_read", "cache_creat"))
total = collections.Counter()
for papel, nombre, suma in filas:
    total.update(suma)
    print(formato.format(papel, nombre, *(suma[c] for c in CAMPOS)))
print(formato.format("TOTAL", "", *(total[c] for c in CAMPOS)))

gasto = total["output_tokens"] + total["cache_creation_input_tokens"]
print(f"Subagentes: {len(filas)}")
print(f"Salida + escritura de caché: {gasto} (aviso {aviso}, parada {parada})")
if ilegibles:
    print(f"ATENCIÓN: {ilegibles} línea(s) ilegibles; el total puede quedarse corto.")
if gasto > parada:
    print("PARADA: presupuesto superado.")
    sys.exit(20)
if gasto > aviso:
    print("AVISO: umbral de aviso superado.")
    sys.exit(10)
print("DENTRO del presupuesto.")
PYTHON
