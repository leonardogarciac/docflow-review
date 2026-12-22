#!/usr/bin/env python3
"""Pruebas de scripts/spec-check.py por mutaciones.

Uso: python3 scripts/test_spec_check.py

Parten de un modelo mínimo propio, no del modelo de un corte: así un cambio en
una especificación no las rompe. Cada prueba introduce un defecto y exige el
código de salida y el mensaje que lo localiza.
"""

import copy
import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

CHECKER = Path(__file__).resolve().with_name("spec-check.py")
ESPECIFICACION = "- **RF-01** *(Evento)* Uno.\n- **RF-02** *(Ubicuo)* Dos.\n"
RF = ["RF-01"]
MODELO = {
    "estados": [
        {"id": "INICIO", "inicial": True, "rf": RF},
        {"id": "ABIERTO", "rf": RF},
        {"id": "CERRADO", "final": True, "rf": RF},
    ],
    "eventos": [
        {"id": "crear", "ocurre_en": ["INICIO"], "no_ocurre_en": ["ABIERTO", "CERRADO"], "rf": RF},
        {"id": "cerrar", "ocurre_en": ["ABIERTO", "CERRADO"], "no_ocurre_en": ["INICIO"],
         "variables": {"motivo": ["ausente", "valido", "largo"]}, "rf": RF},
    ],
    "transiciones": [
        {"id": "T-01", "origen": "INICIO", "evento": "crear", "destino": "ABIERTO", "rf": RF},
        {"id": "T-02", "origen": "ABIERTO", "evento": "cerrar", "guarda": {"motivo": ["valido"]},
         "destino": "CERRADO", "rf": RF},
    ],
    "respuestas": [
        {"id": "E-01", "estados": ["ABIERTO"], "evento": "cerrar", "guarda": {"motivo": ["ausente", "largo"]},
         "http": 400, "codigo": "MOTIVO", "rf": RF},
        {"id": "E-02", "estados": ["CERRADO"], "evento": "cerrar", "http": 409, "codigo": "YA_CERRADO", "rf": RF},
    ],
    "codigos_error": [{"codigo": "MOTIVO", "rf": RF}, {"codigo": "YA_CERRADO", "rf": RF}],
    "codigos_problema": [{"codigo": "DESCUADRE", "rf": RF}],
    "condiciones": [
        {"emite": "MOTIVO", "cuando": "Falta el motivo", "rf": RF},
        {"emite": "YA_CERRADO", "cuando": "Ya está cerrado", "rf": RF},
        {"emite": "DESCUADRE", "cuando": "No cuadra", "rf": RF},
    ],
    "reglas_decision": [
        {"id": "RD-1", "rf": RF, "dominio": {"operandos": ["si", "no"], "cuadra": ["si", "no"]}, "reglas": [
            {"cuando": {"operandos": ["no"]}, "resultado": "no se ejecuta", "emite": [], "rf": RF},
            {"cuando": {"operandos": ["si"], "cuadra": ["si"]}, "resultado": "bien", "emite": [], "rf": RF},
            {"cuando": {"operandos": ["si"], "cuadra": ["no"]}, "resultado": "mal", "emite": ["DESCUADRE"], "rf": RF},
        ]},
    ],
    "dudas": [],
    "exentos": [],
}


class PruebasSpecCheck(unittest.TestCase):

    def setUp(self):
        temporal = tempfile.TemporaryDirectory()
        self.addCleanup(temporal.cleanup)
        self.carpeta = Path(temporal.name)
        self.spec = self.carpeta / "spec.md"
        self.spec.write_text(ESPECIFICACION, encoding="utf-8")
        self.modelo = copy.deepcopy(MODELO)

    def ejecuta(self, texto=None, spec=None):
        ruta = self.carpeta / "modelo.json"
        ruta.write_text(json.dumps(self.modelo) if texto is None else texto, encoding="utf-8")
        return subprocess.run([sys.executable, str(CHECKER), str(ruta), str(spec or self.spec)],
                              capture_output=True, text=True, timeout=60)

    def espera(self, codigo, *fragmentos, **argumentos):
        resultado = self.ejecuta(**argumentos)
        salida = resultado.stdout + resultado.stderr
        self.assertEqual(codigo, resultado.returncode, salida)
        for fragmento in fragmentos:
            self.assertIn(fragmento, salida)
        if codigo:
            self.assertNotIn("sin fallos", salida)

    def test_modelo_valido_pasa(self):
        self.espera(0, "COHERENTE")

    # Máquina de estados

    def test_transicion_eliminada_deja_un_hueco(self):
        del self.modelo["transiciones"][1]
        self.espera(1, "FALLA [hueco] ABIERTO × cerrar (motivo=valido)")

    def test_transicion_duplicada_con_otro_destino(self):
        self.modelo["transiciones"].append(dict(self.modelo["transiciones"][1], id="T-03", destino="ABIERTO"))
        self.espera(1, "FALLA [solape] ABIERTO × cerrar (motivo=valido)", "resultados distintos")

    def test_guardas_distintas_que_se_solapan(self):
        # Ni iguales ni contenidas: comparten solo «largo».
        self.modelo["transiciones"][1]["guarda"] = {"motivo": ["valido", "largo"]}
        self.espera(1, "FALLA [solape] ABIERTO × cerrar (motivo=largo)", "T-02", "E-01",
                    "NO COHERENTE: 1 fallo(s)")

    def test_guarda_con_valor_fuera_del_dominio(self):
        self.modelo["transiciones"][1]["guarda"] = {"motivo": ["valido", "otro"]}
        self.espera(1, "«otro» no está en el dominio de «motivo»")

    def test_guarda_con_variable_no_declarada(self):
        self.modelo["transiciones"][1]["guarda"] = {"cuerpo": ["valido"]}
        self.espera(1, "la variable «cuerpo» no está declarada")

    def test_guarda_en_texto_libre_es_modelo_mal_formado(self):
        self.modelo["transiciones"][1]["guarda"] = "con motivo válido"
        self.espera(2, "ERROR", "guarda")

    def test_estado_inalcanzable_y_sin_salida(self):
        self.modelo["estados"].append({"id": "SUELTO", "rf": RF})
        for evento in self.modelo["eventos"]:
            evento["no_ocurre_en"].append("SUELTO")
        self.espera(1, "SUELTO es inalcanzable", "SUELTO no tiene salida")

    # Cada estado, clasificado por cada evento

    def test_estado_nuevo_sin_clasificar(self):
        # Alcanzable y con salida: lo único mal es que «cerrar» y «crear» no lo clasifican.
        self.modelo["estados"].append({"id": "ANULADO", "final": True, "rf": RF})
        self.modelo["eventos"].append(
            {"id": "anular", "ocurre_en": ["ABIERTO"], "no_ocurre_en": ["INICIO", "CERRADO", "ANULADO"], "rf": RF})
        self.modelo["transiciones"].append(
            {"id": "T-03", "origen": "ABIERTO", "evento": "anular", "destino": "ANULADO", "rf": RF})
        self.espera(2, "evento crear: estados sin clasificar: ANULADO")
        self.modelo["eventos"][0]["no_ocurre_en"].append("ANULADO")
        self.espera(2, "evento cerrar: estados sin clasificar: ANULADO")
        self.modelo["eventos"][1]["no_ocurre_en"].append("ANULADO")
        self.espera(0, "COHERENTE")

    def test_estado_en_las_dos_listas(self):
        self.modelo["eventos"][1]["no_ocurre_en"].append("ABIERTO")
        self.espera(2, "clasificados más de una vez: ABIERTO")

    def test_estado_repetido_en_una_lista(self):
        self.modelo["eventos"][0]["no_ocurre_en"].append("CERRADO")
        self.espera(2, "clasificados más de una vez: CERRADO")

    def test_estado_desconocido_en_cualquiera_de_las_listas(self):
        for clave in ("ocurre_en", "no_ocurre_en"):
            with self.subTest(clave=clave):
                self.modelo = copy.deepcopy(MODELO)
                self.modelo["eventos"][0][clave].append("NADA")
                self.espera(2, "estados que no existen: NADA")

    def test_sin_no_ocurre_en_es_modelo_mal_formado(self):
        del self.modelo["eventos"][1]["no_ocurre_en"]
        self.espera(2, "faltan las claves no_ocurre_en")

    # Códigos y reglas de decisión

    def test_codigo_sin_condicion(self):
        del self.modelo["condiciones"][2]
        self.espera(1, "«DESCUADRE» está definido pero ninguna condición lo emite")

    def test_condicion_con_codigo_sin_definir(self):
        self.modelo["condiciones"][0]["emite"] = "OTRO"
        self.espera(1, "emite «OTRO», que no está definido")

    def test_hueco_en_regla_de_decision(self):
        del self.modelo["reglas_decision"][0]["reglas"][2]
        self.espera(1, "FALLA [hueco] RD-1 (operandos=si, cuadra=no)")

    def test_solape_en_regla_de_decision(self):
        self.modelo["reglas_decision"][0]["reglas"][1]["cuando"] = {"operandos": ["si"]}
        self.espera(1, "FALLA [solape] RD-1 (operandos=si, cuadra=no)")

    # Formato estricto y trazabilidad

    def test_sin_ocurre_en_es_modelo_mal_formado(self):
        del self.modelo["eventos"][1]["ocurre_en"]
        self.espera(2, "faltan las claves ocurre_en")

    def test_ocurre_en_vacio_es_modelo_mal_formado(self):
        self.modelo["eventos"][1]["ocurre_en"] = []
        self.espera(2, "ocurre_en")

    def test_elemento_sin_rf_falla(self):
        del self.modelo["estados"][1]["rf"]
        self.espera(1, "estados/ABIERTO: no cita ningún RF-nn")

    def test_regla_sin_rf_falla(self):
        self.modelo["reglas_decision"][0]["reglas"][0]["rf"] = []
        self.espera(1, "reglas_decision/RD-1/1: no cita ningún RF-nn")

    def test_elemento_exento_con_motivo_pasa(self):
        del self.modelo["estados"][1]["rf"]
        self.modelo["exentos"] = [{"elemento": "estados/ABIERTO", "motivo": "Auxiliar"}]
        self.espera(0, "COHERENTE")

    def test_exencion_sin_motivo(self):
        del self.modelo["estados"][1]["rf"]
        self.modelo["exentos"] = [{"elemento": "estados/ABIERTO", "motivo": " "}]
        self.espera(1, "falta el motivo")

    def test_exencion_de_algo_que_no_existe_o_que_cita(self):
        self.modelo["exentos"] = [{"elemento": "estados/NADA", "motivo": "x"},
                                  {"elemento": "estados/ABIERTO", "motivo": "x"}]
        self.espera(1, "«estados/NADA» no es un elemento", "«estados/ABIERTO» está exento pero cita")

    def test_requisito_inexistente(self):
        self.modelo["transiciones"][0]["rf"] = ["RF-99"]
        self.espera(1, "cita «RF-99», que no existe")

    # Nunca «sin fallos» cuando no se ha podido comprobar

    def test_clave_desconocida(self):
        self.modelo["transiciones"][1]["guardia"] = self.modelo["transiciones"][1].pop("guarda")
        self.espera(2, "claves desconocidas guardia")

    def test_json_truncado(self):
        self.espera(2, "no es JSON válido", texto=json.dumps(self.modelo)[:100])

    def test_clave_repetida(self):
        self.espera(2, "clave repetida", texto='{"estados": [], "estados": []}')

    def test_modelo_vacio(self):
        self.espera(2, "faltan las secciones", texto="{}")

    def test_modelo_inexistente(self):
        resultado = subprocess.run([sys.executable, str(CHECKER), str(self.carpeta / "no.json"), str(self.spec)],
                                   capture_output=True, text=True, timeout=60)
        self.assertEqual(2, resultado.returncode)
        self.assertIn("no se puede leer", resultado.stderr)

    def test_especificacion_ilegible(self):
        self.espera(2, "no se puede leer la especificación", spec=self.carpeta / "no.md")

    # Una prueba por cada regla restante

    def test_duplicados(self):
        for seccion, fragmento in [("estados", "El estado"), ("eventos", "El evento"),
                                   ("transiciones", "La transición o respuesta"),
                                   ("codigos_error", "El código"), ("reglas_decision", "La regla de decisión")]:
            with self.subTest(seccion=seccion):
                self.modelo = copy.deepcopy(MODELO)
                self.modelo[seccion].append(copy.deepcopy(self.modelo[seccion][0]))
                self.espera(1, f"FALLA [duplicado] {fragmento}")

    def test_duda_y_exencion_duplicadas(self):
        self.modelo["dudas"] = [{"id": "PA-1", "texto": "x", "rf": RF}] * 2
        del self.modelo["estados"][1]["rf"]
        self.modelo["exentos"] = [{"elemento": "estados/ABIERTO", "motivo": "x"}] * 2
        self.espera(1, "La duda «PA-1»", "La exención «estados/ABIERTO»")

    def test_definicion_en_un_estado_donde_el_evento_no_ocurre(self):
        self.modelo["respuestas"].append(
            {"id": "E-03", "estados": ["INICIO"], "evento": "cerrar", "http": 409, "codigo": "YA_CERRADO", "rf": RF})
        self.espera(1, "E-03: «cerrar» no ocurre en INICIO")

    def test_referencias_inexistentes(self):
        casos = [
            (lambda m: m["transiciones"][0].update(destino="NADA"), "transición T-01: el estado «NADA»"),
            (lambda m: m["transiciones"][0].update(evento="nada"), "transición T-01: el evento «nada»"),
            (lambda m: m["respuestas"][0].update(evento="nada"), "respuesta E-01: el evento «nada»"),
            (lambda m: m["respuestas"][0].update(estados=["NADA"]), "respuesta E-01: el estado «NADA»"),
            (lambda m: m["estados"][0].update(duda="PA-9"), "la duda «PA-9» no está declarada"),
            (lambda m: m["estados"][0].update(rf=["RF-01"], id="INICIO") or m["condiciones"][0].update(cuando="Ver RF-99"),
             "menciona «RF-99»"),
            (lambda m: m["respuestas"][0].update(codigo="OTRO"), "emite «OTRO», que no es un código de error"),
            (lambda m: m["reglas_decision"][0]["reglas"][2].update(emite=["OTRO"]), "RD-1 regla 3: emite «OTRO»"),
        ]
        for rompe, fragmento in casos:
            with self.subTest(fragmento=fragmento):
                self.modelo = copy.deepcopy(MODELO)
                rompe(self.modelo)
                self.espera(1, fragmento)

    def test_estados_iniciales_y_finales(self):
        self.modelo["estados"][1]["inicial"] = True
        self.espera(1, "exactamente un estado inicial; hay 2")
        self.modelo = copy.deepcopy(MODELO)
        del self.modelo["estados"][2]["final"]
        self.espera(1, "No hay ningún estado final")
        self.modelo = copy.deepcopy(MODELO)
        self.modelo["estados"][1]["final"] = True
        self.espera(1, "ABIERTO está declarado final pero tiene transiciones de salida")

    def test_toda_seccion_exige_rf(self):
        for seccion, nombre in [("eventos", "eventos/crear"), ("transiciones", "transiciones/T-01"),
                                ("respuestas", "respuestas/E-01"), ("codigos_error", "codigos_error/MOTIVO"),
                                ("codigos_problema", "codigos_problema/DESCUADRE"),
                                ("condiciones", "condiciones/MOTIVO"), ("reglas_decision", "reglas_decision/RD-1")]:
            with self.subTest(seccion=seccion):
                self.modelo = copy.deepcopy(MODELO)
                del self.modelo[seccion][0]["rf"]
                self.espera(1, f"{nombre}: no cita ningún RF-nn")

    def test_seccion_obligatoria_vacia(self):
        for seccion in ("estados", "eventos", "transiciones", "codigos_error", "codigos_problema",
                        "condiciones", "reglas_decision"):
            with self.subTest(seccion=seccion):
                self.modelo = copy.deepcopy(MODELO)
                self.modelo[seccion] = []
                self.espera(2, f"{seccion}: está vacía")

    def test_especificacion_sin_requisitos(self):
        self.spec.write_text("Sin requisitos.\n", encoding="utf-8")
        self.espera(2, "no define ningún requisito")

    def test_dudas_y_exentos_se_muestran(self):
        self.modelo["dudas"] = [{"id": "PA-1", "texto": "Algo", "rf": RF}]
        del self.modelo["estados"][1]["rf"]
        self.modelo["exentos"] = [{"elemento": "estados/ABIERTO", "motivo": "Auxiliar"}]
        self.espera(0, "AVISO [PA-1] Algo", "EXENTO [estados/ABIERTO] Auxiliar", "1 exento(s)")

    # Una mutación por cada regla de modelo mal formado (salida 2)

    def test_modelo_mal_formado(self):
        def evento(m):
            return m["eventos"][1]

        def tabla(m):
            return m["reglas_decision"][0]

        casos = [
            (lambda m: m.update(sobra=[]), "secciones desconocidas sobra"),
            (lambda m: m.update(estados={}), "estados: no es una lista"),
            (lambda m: m["estados"].append("X"), "estados[3]: no es un objeto"),
            (lambda m: m["estados"][0].update(rf="RF-01"), "estados[0].rf: debe ser una lista de textos"),
            (lambda m: m["estados"][0].update(id=7), "estados[0].id: debe ser un texto"),
            (lambda m: evento(m).update(variables=[]), "variables: debe ser un objeto variable"),
            (lambda m: evento(m)["variables"].update(motivo=[]), "variables.motivo: debe ser una lista de valores"),
            (lambda m: evento(m)["variables"].update(motivo=["a", "a"]), "variables.motivo: debe ser una lista de valores"),
            (lambda m: m["transiciones"][1].update(guarda={"motivo": []}), "guarda: debe ser un objeto variable"),
            (lambda m: evento(m).update(ocurre_en="ABIERTO"), "ocurre_en: debe ser una lista de estados"),
            (lambda m: evento(m).update(no_ocurre_en="INICIO"), "no_ocurre_en: debe ser una lista de estados"),
            (lambda m: evento(m).update(ocurre_en=[], no_ocurre_en=["INICIO", "ABIERTO", "CERRADO"]),
             "ocurre_en: está vacía"),
            (lambda m: m["respuestas"][0].update(estados=[]), "respuestas[0].estados: debe ser una lista no vacía"),
            (lambda m: m["respuestas"][0].update(codigo=5), "respuestas[0].codigo: debe ser un texto o null"),
            (lambda m: m["codigos_error"][0].update(codigo=5), "codigos_error[0].codigo: debe ser un texto"),
            (lambda m: tabla(m).update(dominio={}), "dominio: está vacío"),
            (lambda m: tabla(m).update(reglas=[]), "reglas: debe ser una lista no vacía"),
            (lambda m: tabla(m)["reglas"][0].update(cuando=[]), "cuando: debe ser un objeto variable"),
            (lambda m: tabla(m)["reglas"][0].update(emite="X"), "emite: debe ser una lista"),
            # Un fallo inesperado del propio comprobador tampoco es «sin fallos».
            (lambda m: m["transiciones"][0].update(efectos=[{"rf": 5}]), "TypeError"),
        ]
        for rompe, fragmento in casos:
            with self.subTest(fragmento=fragmento):
                self.modelo = copy.deepcopy(MODELO)
                rompe(self.modelo)
                self.espera(2, "no se ha podido comprobar", fragmento)

    def test_raiz_que_no_es_un_objeto(self):
        self.espera(2, "la raíz no es un objeto", texto="[]")

    def test_uso_incorrecto(self):
        resultado = subprocess.run([sys.executable, str(CHECKER)], capture_output=True, text=True, timeout=60)
        self.assertEqual(2, resultado.returncode)
        self.assertIn("Uso:", resultado.stderr)


if __name__ == "__main__":
    unittest.main(verbosity=2)
