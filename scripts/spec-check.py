#!/usr/bin/env python3
"""Análisis lógico determinista del modelo formal de una especificación.

Uso: scripts/spec-check.py <modelo.json> <especificación.md>
Salida: 0 sin fallos, 1 con fallos, 2 si no se ha podido comprobar
(uso incorrecto, fichero ilegible o modelo mal formado).

Las líneas «AVISO» (dudas declaradas en el modelo) y «EXENTO» (elementos sin
RF-nn, con su motivo) no cambian el código de salida, pero hay que trasladarlas
a la persona.
"""

import itertools
import json
import re
import sys

# Claves de cada elemento: (obligatorias, opcionales). Una clave desconocida es
# un error: una errata en «guarda» no puede convertirse en una guarda vacía.
# «rf» es opcional en la forma porque un elemento puede constar en «exentos»;
# que falte sin constar allí es un fallo de trazabilidad.
FORMAS = {
    "estados": ({"id"}, {"rf", "inicial", "final", "en_cola", "duda"}),
    "eventos": ({"id", "ocurre_en", "no_ocurre_en"}, {"rf", "descripcion", "variables", "duda"}),
    "transiciones": ({"id", "origen", "evento", "destino"},
                     {"rf", "guarda", "actor", "efectos", "duda"}),
    "respuestas": ({"id", "estados", "evento", "http", "codigo"},
                   {"rf", "guarda", "efectos", "duda"}),
    "codigos_error": ({"codigo"}, {"rf", "duda"}),
    "codigos_problema": ({"codigo"}, {"rf", "duda"}),
    "condiciones": ({"emite", "cuando"}, {"rf", "duda"}),
    "reglas_decision": ({"id", "dominio", "reglas"}, {"rf", "duda"}),
    "dudas": ({"id", "texto"}, {"rf"}),
    "exentos": ({"elemento", "motivo"}, set()),
}
FORMA_REGLA = ({"cuando", "resultado", "emite"}, {"rf", "duda"})
# Solo estas secciones pueden estar vacías.
PUEDEN_ESTAR_VACIAS = {"respuestas", "dudas", "exentos"}


class ModeloIlegible(Exception):
    pass


def sin_claves_repetidas(pares):
    claves = [clave for clave, _ in pares]
    repetidas = sorted({c for c in claves if claves.count(c) > 1})
    if repetidas:
        raise ModeloIlegible(f"clave repetida en un objeto: {', '.join(repetidas)}")
    return dict(pares)


def exige(condicion, mensaje):
    if not condicion:
        raise ModeloIlegible(mensaje)


def es_lista_de_textos(valor):
    return isinstance(valor, list) and all(isinstance(v, str) for v in valor)


def comprueba_dominio(dominio, donde):
    exige(isinstance(dominio, dict), f"{donde}: debe ser un objeto variable → valores")
    for variable, valores in dominio.items():
        exige(es_lista_de_textos(valores) and valores and len(set(valores)) == len(valores),
              f"{donde}.{variable}: debe ser una lista de valores sin repetir y no vacía")


def comprueba_guarda(guarda, donde):
    exige(isinstance(guarda, dict) and all(es_lista_de_textos(v) and v for v in guarda.values()),
          f"{donde}: debe ser un objeto variable → lista no vacía de valores")


def comprueba_elemento(elemento, forma, donde):
    obligatorias, opcionales = forma
    exige(isinstance(elemento, dict), f"{donde}: no es un objeto")
    faltan = obligatorias - elemento.keys()
    sobran = elemento.keys() - obligatorias - opcionales
    exige(not faltan, f"{donde}: faltan las claves {', '.join(sorted(faltan))}")
    exige(not sobran, f"{donde}: claves desconocidas {', '.join(sorted(sobran))}")
    exige(es_lista_de_textos(elemento.get("rf", [])), f"{donde}.rf: debe ser una lista de textos")
    for clave in ("id", "origen", "destino", "evento", "emite", "duda", "elemento", "motivo"):
        if clave in elemento and not (clave == "emite" and donde.startswith("reglas_decision")):
            exige(isinstance(elemento[clave], str), f"{donde}.{clave}: debe ser un texto")


def comprueba_particion(evento, estados, donde):
    """Cada estado, exactamente una vez entre «ocurre_en» y «no_ocurre_en».

    Así un estado nuevo no queda sin comprobar contra un evento ya existente.
    """
    for clave in ("ocurre_en", "no_ocurre_en"):
        exige(es_lista_de_textos(evento[clave]), f"{donde}.{clave}: debe ser una lista de estados")
    exige(evento["ocurre_en"], f"{donde}.ocurre_en: está vacía")
    clasificados = evento["ocurre_en"] + evento["no_ocurre_en"]
    for problema, nombres in (
            ("estados sin clasificar", estados - set(clasificados)),
            ("estados clasificados más de una vez", {e for e in clasificados if clasificados.count(e) > 1}),
            ("estados que no existen", set(clasificados) - estados)):
        exige(not nombres, f"{donde}: {problema}: {', '.join(sorted(nombres))}")


def carga(ruta):
    try:
        with open(ruta, encoding="utf-8") as fichero:
            modelo = json.load(fichero, object_pairs_hook=sin_claves_repetidas)
    except OSError as error:
        raise ModeloIlegible(f"no se puede leer {ruta}: {error.strerror}") from error
    except (ValueError, RecursionError) as error:
        raise ModeloIlegible(f"{ruta} no es JSON válido: {error}") from error

    exige(isinstance(modelo, dict), "la raíz no es un objeto")
    faltan = FORMAS.keys() - modelo.keys()
    sobran = modelo.keys() - FORMAS.keys() - {"especificacion"}
    exige(not faltan, f"faltan las secciones {', '.join(sorted(faltan))}")
    exige(not sobran, f"secciones desconocidas {', '.join(sorted(sobran))}")

    for seccion, forma in FORMAS.items():
        elementos = modelo[seccion]
        exige(isinstance(elementos, list), f"{seccion}: no es una lista")
        exige(elementos or seccion in PUEDEN_ESTAR_VACIAS, f"{seccion}: está vacía")
        for i, elemento in enumerate(elementos):
            donde = f"{seccion}[{i}]"
            comprueba_elemento(elemento, forma, donde)
            if "guarda" in elemento:
                comprueba_guarda(elemento["guarda"], f"{donde}.guarda")

    estados = {estado["id"] for estado in modelo["estados"]}
    for i, evento in enumerate(modelo["eventos"]):
        comprueba_dominio(evento.get("variables", {}), f"eventos[{i}].variables")
        comprueba_particion(evento, estados, f"evento {evento['id']}")
    for i, respuesta in enumerate(modelo["respuestas"]):
        exige(es_lista_de_textos(respuesta["estados"]) and respuesta["estados"],
              f"respuestas[{i}].estados: debe ser una lista no vacía")
        exige(respuesta["codigo"] is None or isinstance(respuesta["codigo"], str),
              f"respuestas[{i}].codigo: debe ser un texto o null")
    for seccion in ("codigos_error", "codigos_problema"):
        for i, codigo in enumerate(modelo[seccion]):
            exige(isinstance(codigo["codigo"], str), f"{seccion}[{i}].codigo: debe ser un texto")
    for i, tabla in enumerate(modelo["reglas_decision"]):
        donde = f"reglas_decision[{i}]"
        comprueba_dominio(tabla["dominio"], f"{donde}.dominio")
        exige(tabla["dominio"], f"{donde}.dominio: está vacío")
        exige(isinstance(tabla["reglas"], list) and tabla["reglas"], f"{donde}.reglas: debe ser una lista no vacía")
        for j, regla in enumerate(tabla["reglas"]):
            comprueba_elemento(regla, FORMA_REGLA, f"{donde}.reglas[{j}]")
            comprueba_guarda(regla["cuando"], f"{donde}.reglas[{j}].cuando")
            exige(es_lista_de_textos(regla["emite"]), f"{donde}.reglas[{j}].emite: debe ser una lista")
    return modelo


def requisitos_de(ruta):
    try:
        with open(ruta, encoding="utf-8") as fichero:
            texto = fichero.read()
    except (OSError, UnicodeError) as error:
        raise ModeloIlegible(f"no se puede leer la especificación {ruta}: {error}") from error
    requisitos = set(re.findall(r"^- \*\*(RF-\d+)\*\*", texto, re.MULTILINE))
    exige(requisitos, f"{ruta} no define ningún requisito («- **RF-nn**»)")
    return requisitos


def combinaciones(dominio):
    """Todas las asignaciones del dominio; una sola, vacía, si no hay variables."""
    for valores in itertools.product(*dominio.values()):
        yield dict(zip(dominio.keys(), valores))


def cumple(asignacion, guarda):
    return all(asignacion.get(variable) in valores for variable, valores in guarda.items())


def describe(asignacion):
    if not asignacion:
        return "sin condiciones"
    return ", ".join(f"{k}={v}" for k, v in asignacion.items())


def referencias(modelo):
    """Cada elemento del modelo con el nombre con el que se le puede eximir."""
    vistos = {}
    for seccion in FORMAS:
        if seccion == "exentos":
            continue
        for elemento in modelo[seccion]:
            clave = elemento.get("id") or elemento.get("codigo") or elemento.get("emite")
            nombre = f"{seccion}/{clave}"
            vistos[nombre] = vistos.get(nombre, 0) + 1
            # Varias condiciones del mismo código: la segunda es «…/CODIGO/2».
            if vistos[nombre] > 1:
                nombre = f"{nombre}/{vistos[nombre]}"
            yield nombre, elemento
            for i, regla in enumerate(elemento.get("reglas", []), 1):
                yield f"{nombre}/{i}", regla


def comprueba(modelo, requisitos):
    fallos = []

    def falla(categoria, mensaje):
        fallos.append(f"FALLA [{categoria}] {mensaje}")

    def repetidos(nombres, que):
        for nombre in sorted({n for n in nombres if nombres.count(n) > 1}):
            falla("duplicado", f"{que} «{nombre}» está definido más de una vez.")

    def guarda_valida(guarda, dominio, donde):
        for variable, valores in guarda.items():
            if variable not in dominio:
                falla("referencia", f"{donde}: la variable «{variable}» no está declarada.")
                continue
            for valor in valores:
                if valor not in dominio[variable]:
                    falla("referencia", f"{donde}: «{valor}» no está en el dominio de «{variable}».")

    estados = [e["id"] for e in modelo["estados"]]
    eventos = {e["id"]: e for e in modelo["eventos"]}
    codigos_error = [c["codigo"] for c in modelo["codigos_error"]]
    codigos_problema = [c["codigo"] for c in modelo["codigos_problema"]]
    codigos = set(codigos_error) | set(codigos_problema)

    repetidos(estados, "El estado")
    repetidos([e["id"] for e in modelo["eventos"]], "El evento")
    repetidos([t["id"] for t in modelo["transiciones"]] + [r["id"] for r in modelo["respuestas"]],
              "La transición o respuesta")
    repetidos(codigos_error + codigos_problema, "El código")
    repetidos([t["id"] for t in modelo["reglas_decision"]], "La regla de decisión")
    repetidos([d["id"] for d in modelo["dudas"]], "La duda")

    # 1. Estado × evento × valores de las variables: exactamente un resultado.
    salidas = {}
    for t in modelo["transiciones"]:
        donde = f"transición {t['id']}"
        for estado in (t["origen"], t["destino"]):
            if estado not in estados:
                falla("referencia", f"{donde}: el estado «{estado}» no existe.")
        if t["evento"] not in eventos:
            falla("referencia", f"{donde}: el evento «{t['evento']}» no existe.")
        salidas.setdefault((t["origen"], t["evento"]), []).append(
            (t["id"], f"destino {t['destino']}", t.get("guarda", {})))
    for r in modelo["respuestas"]:
        donde = f"respuesta {r['id']}"
        if r["evento"] not in eventos:
            falla("referencia", f"{donde}: el evento «{r['evento']}» no existe.")
        if r["codigo"] is not None and r["codigo"] not in codigos_error:
            falla("código", f"{donde}: emite «{r['codigo']}», que no es un código de error definido.")
        for estado in r["estados"]:
            if estado not in estados:
                falla("referencia", f"{donde}: el estado «{estado}» no existe.")
            salidas.setdefault((estado, r["evento"]), []).append(
                (r["id"], f"respuesta {r['http']} {r['codigo']}", r.get("guarda", {})))

    for id_evento, evento in eventos.items():
        variables = evento.get("variables", {})
        ocurre_en = evento["ocurre_en"]
        for estado in estados:
            definidas = salidas.get((estado, id_evento), [])
            for nombre, _, guarda in definidas:
                guarda_valida(guarda, variables, nombre)
            if estado not in ocurre_en:
                for nombre, _, _ in definidas:
                    falla("evento", f"{nombre}: «{id_evento}» no ocurre en {estado} según «ocurre_en».")
                continue
            for asignacion in combinaciones(variables):
                aplican = [(n, s) for n, s, g in definidas if cumple(asignacion, g)]
                caso = f"{estado} × {id_evento} ({describe(asignacion)})"
                if not aplican:
                    falla("hueco", f"{caso}: sin destino ni respuesta.")
                elif len(aplican) > 1:
                    distintos = "distintos" if len({s for _, s in aplican}) > 1 else "iguales"
                    detalle = "; ".join(f"{n} → {s}" for n, s in aplican)
                    falla("solape", f"{caso}: {len(aplican)} definiciones con resultados {distintos}: {detalle}.")

    # 2. Alcanzabilidad y salidas.
    iniciales = [e["id"] for e in modelo["estados"] if e.get("inicial")]
    finales = {e["id"] for e in modelo["estados"] if e.get("final")}
    if len(iniciales) != 1:
        falla("estado", f"Debe haber exactamente un estado inicial; hay {len(iniciales)}.")
    if not finales:
        falla("estado", "No hay ningún estado final declarado.")
    alcanzados = set(iniciales)
    pendientes = list(iniciales)
    while pendientes:
        origen = pendientes.pop()
        for t in modelo["transiciones"]:
            if t["origen"] == origen and t["destino"] not in alcanzados:
                alcanzados.add(t["destino"])
                pendientes.append(t["destino"])
    for estado in estados:
        sale = any(t["origen"] == estado and t["destino"] != estado for t in modelo["transiciones"])
        if estado not in alcanzados:
            falla("estado", f"{estado} es inalcanzable desde el estado inicial.")
        if estado in finales and sale:
            falla("estado", f"{estado} está declarado final pero tiene transiciones de salida.")
        if estado not in finales and not sale:
            falla("estado", f"{estado} no tiene salida y no está declarado final.")

    # 3. Códigos y condiciones.
    con_condicion = {c["emite"] for c in modelo["condiciones"]}
    for codigo in codigos_error + codigos_problema:
        if codigo not in con_condicion:
            falla("código", f"«{codigo}» está definido pero ninguna condición lo emite.")
    for i, condicion in enumerate(modelo["condiciones"]):
        if condicion["emite"] not in codigos:
            falla("código", f"condiciones[{i}]: emite «{condicion['emite']}», que no está definido.")

    # 4. Reglas de decisión: cada combinación del dominio, exactamente una regla.
    for tabla in modelo["reglas_decision"]:
        for i, regla in enumerate(tabla["reglas"], 1):
            donde = f"{tabla['id']} regla {i}"
            guarda_valida(regla["cuando"], tabla["dominio"], donde)
            for codigo in regla["emite"]:
                if codigo not in codigos:
                    falla("código", f"{donde}: emite «{codigo}», que no está definido.")
        for asignacion in combinaciones(tabla["dominio"]):
            aplican = [i for i, r in enumerate(tabla["reglas"], 1) if cumple(asignacion, r["cuando"])]
            caso = f"{tabla['id']} ({describe(asignacion)})"
            if not aplican:
                falla("hueco", f"{caso}: ninguna regla lo cubre.")
            elif len(aplican) > 1:
                falla("solape", f"{caso}: lo cubren las reglas {', '.join(map(str, aplican))}.")

    # 5. Trazabilidad y dudas.
    dudas = {d["id"] for d in modelo["dudas"]}

    elementos = dict(referencias(modelo))
    exentos = [e["elemento"] for e in modelo["exentos"]]
    repetidos(exentos, "La exención")
    for exento in modelo["exentos"]:
        nombre = exento["elemento"]
        if nombre not in elementos:
            falla("exento", f"«{nombre}» no es un elemento del modelo.")
        elif elementos[nombre].get("rf"):
            falla("exento", f"«{nombre}» está exento pero cita requisitos.")
        if not exento["motivo"].strip():
            falla("exento", f"«{nombre}»: falta el motivo.")
    for nombre, elemento in elementos.items():
        if not elemento.get("rf") and nombre not in exentos:
            falla("requisito", f"{nombre}: no cita ningún RF-nn ni consta en «exentos».")

    def recorre(valor, donde):
        if isinstance(valor, dict):
            for rf in valor.get("rf", []):
                if rf not in requisitos:
                    falla("requisito", f"{donde}: cita «{rf}», que no existe en la especificación.")
            if "duda" in valor and valor["duda"] not in dudas:
                falla("referencia", f"{donde}: la duda «{valor['duda']}» no está declarada.")
            for clave, hijo in valor.items():
                if clave != "rf":
                    recorre(hijo, f"{donde}.{clave}")
        elif isinstance(valor, list):
            for i, hijo in enumerate(valor):
                nombre = hijo.get("id") if isinstance(hijo, dict) else None
                recorre(hijo, f"{donde}[{nombre or i}]")
        elif isinstance(valor, str):
            for rf in re.findall(r"\bRF-\d+\b", valor):
                if rf not in requisitos:
                    falla("requisito", f"{donde}: menciona «{rf}», que no existe en la especificación.")

    recorre(modelo, "modelo")
    return fallos


def main(argumentos):
    if len(argumentos) != 2:
        print(f"Uso: {sys.argv[0]} <modelo.json> <especificación.md>", file=sys.stderr)
        return 2
    ruta_modelo, ruta_spec = argumentos
    try:
        modelo = carga(ruta_modelo)
        fallos = comprueba(modelo, requisitos_de(ruta_spec))
    except ModeloIlegible as error:
        print(f"ERROR: no se ha podido comprobar: {error}", file=sys.stderr)
        return 2
    except Exception as error:  # Un fallo del propio script tampoco es «sin fallos».
        print(f"ERROR: no se ha podido comprobar: {type(error).__name__}: {error}", file=sys.stderr)
        return 2

    for duda in modelo["dudas"]:
        print(f"AVISO [{duda['id']}] {duda['texto']}")
    for exento in modelo["exentos"]:
        print(f"EXENTO [{exento['elemento']}] {exento['motivo']}")
    for fallo in fallos:
        print(fallo)
    if fallos:
        print(f"NO COHERENTE: {len(fallos)} fallo(s) en {ruta_modelo}")
        return 1
    casos = len(modelo["transiciones"]) + len(modelo["respuestas"])
    print(f"COHERENTE: {ruta_modelo} ({len(modelo['estados'])} estados, {len(modelo['eventos'])} eventos, "
          f"{casos} transiciones y respuestas, {len(modelo['reglas_decision'])} reglas de decisión, "
          f"sin fallos; {len(modelo['dudas'])} aviso(s), {len(modelo['exentos'])} exento(s))")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
