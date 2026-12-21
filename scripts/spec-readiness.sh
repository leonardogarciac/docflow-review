#!/usr/bin/env bash
# Comprobación determinista de que un documento puede declararse listo.
# Uso: scripts/spec-readiness.sh [especificación] <especificación.md>
#      scripts/spec-readiness.sh diseño <diseño.md> <especificación.md>
# Salida: 0 pasa, 1 falla, 2 error de uso.
set -euo pipefail

uso() {
    echo "Uso: $0 [especificación] <especificación.md>" >&2
    echo "     $0 diseño <diseño.md> <especificación.md>" >&2
    exit 2
}

modo=especificación
case ${1-} in
    especificación) shift ;;
    diseño) modo=diseño; shift ;;
esac
if [[ $modo == diseño ]]; then
    [[ $# -eq 2 && -f $2 && -r $2 && ! $1 -ef $2 ]] || uso
    funcional=$2
else
    [[ $# -eq 1 ]] || uso
fi
[[ -f $1 && -r $1 ]] || uso
spec=$1
fallos=0

falla() {
    echo "FALLA [$1] $2"
    fallos=$((fallos + 1))
}

# Preguntas abiertas: los PA-nn de la sección «### Preguntas abiertas».
if ! grep -q '^### Preguntas abiertas' "$spec"; then
    falla preguntas "Falta la sección «### Preguntas abiertas»."
fi
abiertas=$(awk '/^##/ { dentro = /^### Preguntas abiertas/; next } dentro' "$spec" |
    { grep -oE '^(\||-) *(\*\*)?PA-[0-9]+' || true; } |
    { grep -oE 'PA-[0-9]+' || true; } | sort -u)

# 1. Marcadores de pendiente sin pregunta abierta asociada.
# La explicación de la convención («PA-nn» literal) no es un marcador.
n=0
while IFS= read -r linea || [[ -n $linea ]]; do
    n=$((n + 1))
    resto=${linea//'**⏳ Pendiente de PA-nn**'/}
    marcado=0
    [[ $resto == *⏳* ]] && marcado=1
    shopt -s nocasematch
    [[ $resto =~ \|[[:space:]]*pendiente([[:space:]]*\([^|]*\))?[[:space:]]*\|[[:space:]]*$ ]] && marcado=1
    shopt -u nocasematch
    ((marcado)) || continue

    ids=$(grep -oiE '(⏳[[:space:]]*Pendiente de |pendiente \()PA-[0-9]+((, | y )PA-[0-9]+)*' <<<"$resto" |
        grep -oE 'PA-[0-9]+' || true)
    total=$({ grep -o '⏳' <<<"$resto" || true; } | wc -l)
    con_id=$({ grep -oE '⏳[[:space:]]*Pendiente de PA-[0-9]+' <<<"$resto" || true; } | wc -l)
    if [[ -z $ids ]] || ((con_id < total)); then
        falla pendiente "Línea $n: marcador de pendiente que no indica su pregunta (PA-nn)."
    fi
    for id in $ids; do
        grep -qx "$id" <<<"$abiertas" ||
            falla pendiente "Línea $n: marcador de pendiente de $id, que no está en las preguntas abiertas."
    done
done <"$spec"

if [[ $modo == especificación ]]; then

# 2. Requisitos duplicados o sin fila en la trazabilidad.
# Las definiciones y las filas se conservan con repeticiones para detectarlas.
definiciones=$({ grep -oE '^- \*\*RF-[0-9]+\*\*' "$spec" || true; } |
    { grep -oE 'RF-[0-9]+' || true; })
filas=$(awk '/^## / { dentro = /Trazabilidad/; next } dentro' "$spec" |
    { grep -oE '^\| *RF-[0-9]+ *\|' || true; } |
    { grep -oE 'RF-[0-9]+' || true; })
for id in $(sort <<<"$definiciones" | uniq -d); do
    falla duplicado "$id está definido más de una vez como requisito."
done
for id in $(sort <<<"$filas" | uniq -d); do
    falla duplicado "$id tiene más de una fila en la trazabilidad."
done
requisitos=$(sort -u -V <<<"$definiciones")
if [[ -z $requisitos ]]; then
    falla trazabilidad "No se ha encontrado ningún requisito («- **RF-nn**»)."
fi
for id in $requisitos; do
    grep -qx "$id" <<<"$filas" || falla trazabilidad "$id no tiene fila en la trazabilidad."
done

else

# 2. Cada requisito de la especificación funcional, citado uno a uno.
requisitos=$({ grep -oE '^- \*\*RF-[0-9]+\*\*' "$funcional" || true; } |
    { grep -oE 'RF-[0-9]+' || true; } | sort -u -V)
if [[ -z $requisitos ]]; then
    falla cobertura "No se ha encontrado ningún requisito en $funcional."
fi
citados=$({ grep -owE 'RF-[0-9]+' "$spec" || true; })
for id in $requisitos; do
    grep -qx "$id" <<<"$citados" || falla cobertura "$id no se cita en el diseño."
done

# En un diseño listo no quedan preguntas abiertas: la sección dice solo «Ninguna.».
resto=$(awk '/^#{1,3} / { dentro = /^### Preguntas abiertas/; next } dentro && NF' "$spec")
if grep -q '^### Preguntas abiertas' "$spec" && [[ $resto != 'Ninguna.' ]]; then
    falla preguntas "Quedan preguntas abiertas: la sección debe decir solo «Ninguna.»."
fi

fi

# 3. Cabecera «aprobada» con preguntas abiertas.
cabecera=$(grep -m1 -E '^> *\*\*Estado:\*\*' "$spec" || true)
if [[ -z $cabecera ]]; then
    falla cabecera "Falta la línea «> **Estado:** …»."
elif [[ $modo == diseño ]] && ! grep -qE '\*\*Estado:\*\* *(borrador para revisión|aprobad[oa])\.' <<<"$cabecera"; then
    falla cabecera "El estado debe ser «borrador para revisión.» o «aprobada.»."
elif grep -qiE '\*\*Estado:\*\* *aprobada' <<<"$cabecera" && [[ -n $abiertas ]]; then
    falla cabecera "La cabecera dice «aprobada» con preguntas abiertas: $(echo $abiertas)."
fi

# 4. Terminología.
while IFS=: read -r num _; do
    [[ -n $num ]] && falla terminología "Línea $num: dice «conjunto dorado»; debe decir «golden dataset»."
done < <(grep -niE 'conjuntos? +dorados?' "$spec" || true)

if ((fallos)); then
    echo "NO LISTA: $fallos fallo(s) en $spec"
    exit 1
fi
detalle="requisitos"
[[ $modo == diseño ]] && detalle="requisitos cubiertos"
echo "LISTA: $spec ($(wc -w <<<"$requisitos") $detalle, sin fallos)"
