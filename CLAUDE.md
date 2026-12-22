# DocFlow Review

Aplicación Spring Boot 4.2.1 (Java 25, Maven) para la revisión de documentos. Estado actual: subida de documentos con extracción simulada y detección de duplicados sobre PostgreSQL; sin seguridad.

## Stack

- Java 25 (obligatorio, lo verifica maven-enforcer-plugin en la fase `validate`)
- Spring Boot 4.2.1: `spring-boot-starter-webmvc` y `spring-boot-starter-actuator`
- Maven vía wrapper (`./mvnw`); no instalar Maven aparte
- PostgreSQL, Flyway y Apache PDFBox; los tests usan Testcontainers (necesitan Docker)
- Paquete base: `dev.lgc.docflow`

## Comandos

Fijar antes `export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64` (comprobar con `./mvnw -v`).

- Tests: `./mvnw test`
- Build: `./mvnw clean package`
- Arrancar: `./mvnw spring-boot:run` (necesita PostgreSQL, ver `README.md`; puerto 8080; `curl localhost:8080/health` → `{"status":"UP"}`)

## Estructura

- `src/main/java/dev/lgc/docflow/`: `api`, `document`, `extraction`, `persistence`, `validation`
- `src/main/resources/application.properties`: configuración
- `src/main/resources/db/migration/`: migraciones Flyway
- Duplicados (DD-10): reglas en `validation/Duplicates`, búsqueda y bloqueo en `DocumentRepository.applyCheckingDuplicates`; el reintento (D18) debe pasar por ahí. `DocumentRepository.apply` reescribe `extraction` y la clave de duplicado con lo que traiga la transición: una decisión sin extracción las borraría
- `src/test/java/dev/lgc/docflow/`: tests de la API contra el servidor y PostgreSQL reales, y unitarios
- `.github/workflows/ci.yml`: CI
- `docs/design/first-vertical-slice.md`: diseño técnico del corte
- `docs/spec/first-vertical-slice.md`: especificación del primer corte vertical (fusionada en `main` desde la PR #4; 80 requisitos, 78 decisiones)
- `src/test/resources/golden/`: golden dataset de 20 facturas sintéticas; leer su `README.md` antes de tocar un caso
- `.claude/skills/spec-loop/`, `.claude/agents/spec-*.md` y `scripts/spec-readiness.sh`: mecanismo `spec-loop` (fusionado en `main` desde la PR #5)

## Revisión de las PR de implementación

Ninguna PR de implementación se declara lista sin la revisión de un `code-reviewer` nuevo (`.claude/agents/code-reviewer.md`) sobre el diff completo.

- «Nuevo»: un subagente que no haya participado en la implementación ni visto la conversación.
- Las correcciones de bloqueantes y preocupaciones se vuelven a revisar.
- Los hallazgos de intención no se resuelven por cuenta propia: se llevan en lote a Leonardo.
- La descripción de la PR recoge las rondas, los hallazgos por gravedad y el coste de los subagentes (tokens de salida + escritura de caché, `scripts/spec-loop-usage.sh`).
- Sin esa evidencia, la PR se abre en borrador.
- Fusionar sigue siendo de Leonardo.

## Especificación

La especificación es la referencia de comportamiento; la aplicación la implementa por incrementos.

- Los identificadores (`RF-nn`, `D-n`, `PA-nn`) son estables: no renumerar; lo nuevo toma el siguiente número libre.
- Las decisiones cerradas (sección 2) no se reabren.
- Una contradicción o duda nueva no se resuelve por cuenta propia: queda como pregunta abierta (sección 8), con marcador `⏳` en los requisitos afectados, y se comunica.
  - Excepción, solo dentro del bucle `/spec-loop`: una pregunta **mecánica** puede resolverse sin la persona. Es mecánica si la respuesta se deduce de una decisión registrada, del enunciado o del golden dataset, o es de pura coherencia o redacción, y no cambia el comportamiento observable. Exige citar la fuente y registrarla como decisión «resuelta por el bucle». Si el `spec-reviewer` disputa la clasificación, hay duda o choca con una decisión cerrada, es de intención y solo la resuelve la persona.
- Al cambiar un requisito, actualizar también estados, contrato de API y trazabilidad (secciones 4, 5 y 7).
- Sin preguntas abiertas a 2026-12-22 (resueltas hasta PA-53). Comprobar la sección 8 para el estado actual.

## Convenciones

- Idioma: documentación, mensajes y comentarios en español.
- Terminología: «golden dataset», nunca «conjunto dorado».
- Añadir tests junto a cada cambio de comportamiento.
- Spring Boot 4 usa starters de test específicos (p. ej. `spring-boot-starter-webmvc-test`); no usar los antiguos.
- Git: commit y push en comandos separados; incluir solo los ficheros de la tarea; esperar la CI de la PR y no fusionarla salvo que se pida.
