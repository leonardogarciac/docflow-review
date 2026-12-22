---
name: spec-loop
description: Orquesta el bucle de especificación o de diseño técnico de un corte (escribir, revisar, corregir, preguntar, comprobar readiness y abrir la PR sin fusionarla). Usar para crear o actualizar un documento de docs/spec/ o docs/design/ a partir de un enunciado y unas decisiones ya tomadas.
argument-hint: "<especificación|diseño> <enunciado del corte> <decisiones ya tomadas>"
disable-model-invocation: true
---

# Bucle de especificación

Entrada: el modo, el enunciado de un corte y las decisiones ya tomadas.

$ARGUMENTS

## Modo

El primer argumento es el modo, «especificación» o «diseño». **Si falta o es otro, pregúntalo y no sigas**; no lo deduzcas del enunciado.

| | especificación | diseño |
|---|---|---|
| Documento | `docs/spec/<corte>.md` | `docs/design/<corte>.md` |
| Modelo formal | `docs/spec/<corte>.model.json` | no tiene |
| Rama | `docs/spec-<corte>` | `docs/design-<corte>` |
| Base | enunciado y decisiones | además, la especificación funcional aprobada en `docs/spec/`, que no se reabre |

El resto del bucle es igual en los dos modos. Donde abajo dice «el documento», es el de la tabla; en modo especificación incluye su modelo formal. En modo diseño, «requisitos» son las decisiones de diseño al contar rondas, y necesitas la ruta de la especificación funcional: si no la dan y hay más de una posible, pregúntala.

Si falta el enunciado, pídelo y no sigas. Si no hay decisiones tomadas, decláralo así a los subagentes.

El bucle lo orquestas tú, en la conversación principal: los subagentes no hablan con la persona ni se lanzan entre sí, y cada uno arranca sin contexto. Pásales siempre el modo, el enunciado íntegro, las decisiones, la ruta del documento (en modo diseño, también la de la especificación funcional) y lo que se indica en cada paso. Las decisiones ya tomadas no se reabren.

## Antes de empezar

- Comprueba rama y estado del árbol. Si hay cambios fuera del documento y su modelo, avisa ya: el paso f no hace commit mientras existan.
- Trabaja en la rama del modo, creada desde `main` actualizado, o en la que ya exista para ese documento.

## Presupuesto de tokens

Cada ejecución tiene un presupuesto en **tokens de salida + escritura de caché de los subagentes**: aviso al superar **750.000** y parada obligatoria al superar **1.500.000**. El enunciado puede fijar otros; si no los fija, valen estos.

Al empezar, anota el instante con `date -u +%Y-%m-%dT%H:%M:%SZ`. **Tras cada ronda**, tras la revisión de la clasificación y antes de abrir la PR, mide; no estimes a ojo:

```bash
scripts/spec-loop-usage.sh "$CLAUDE_CODE_SESSION_ID" --desde <instante de inicio>
```

Añade `--aviso <n>` o `--parada <n>` si el enunciado los fija. Según el código de salida:

- **0**: sigue.
- **10** (aviso): dilo en tu respuesta, con las cifras, y sigue.
- **20** (parada): **para**, como con la regla de rondas: no lances más subagentes ni abras la PR, y entrega la retrospectiva con la salida del script.
- **2** u otro (no se ha podido medir): para y dilo; no sigas sin medida.

Superar el presupuesto no se resuelve en silencio: trae el estado y **decide Leonardo**, como con las excepciones de rondas. No subas los umbrales, cambies el instante de inicio ni toques el script para seguir. Una excepción vale solo para lo que Leonardo conceda.

## a. Escribir

Lanza el subagente `spec-writer` para producir o actualizar el documento. En modo especificación hace antes el refinamiento sistemático y mantiene el modelo formal; comprueba que su respuesta trae la **lista de refinamiento completa** (una línea por prerrequisito y obstáculo, con su estado, para todos los grupos) y el modelo. Si la lista falta o está incompleta, pídesela antes de seguir: **sin lista, la ronda no cuenta** como revisión y el documento no puede declararse listo. En modo especificación, **toda** invocación posterior del `spec-writer` (pasos c, d y e) incluye la última lista completa.

## b. Revisar

Lanza el subagente `spec-reviewer` sobre el resultado, uno nuevo en cada ronda para que no arrastre sus juicios anteriores. Indícale el modo, las rutas, el enunciado y las decisiones y, en modo especificación, pásale **íntegra y sin editar** la lista de refinamiento. Su respuesta debe dar un veredicto por cada elemento; si no lo hace, la ronda no cuenta.

Anota en cada ronda: líneas del documento (`wc -l`), número de requisitos y de preguntas abiertas, hallazgos por gravedad y zona (sección o requisito) de cada uno y, en modo especificación, elementos de la lista de refinamiento y cuántos se disputaron.

## c. Corregir

Si hay hallazgos **bloqueantes** o **preocupaciones**, devuelve el informe íntegro al `spec-writer`, con la lista de refinamiento anterior, para corregir y repite desde b. Los **detalles** no provocan otra ronda: corrígelos solo si ya hay una corrección en marcha, o inclúyelos en la PR.

Límites:

- Máximo **tres rondas sobre la misma zona**.
- El documento **crece en vez de converger** si durante dos rondas seguidas aumentan las líneas, los requisitos o las preguntas sin que bajen los hallazgos bloqueantes y las preocupaciones. Crecer por registrar respuestas de la persona no cuenta.

Al alcanzar cualquiera de los dos, o la parada del presupuesto, **para**: no lances más correcciones ni abras la PR. Entrega una retrospectiva con el consumo medido, la zona afectada, la evolución de las cifras por ronda, los hallazgos que persisten, la causa probable y una recomendación, justificada, entre:

- **restar**: quitar alcance o requisitos;
- **revertir**: volver a la versión de una ronda anterior (indica cuál);
- **replantear**: cambiar el enunciado o una decisión, que solo puede hacer la persona.

## d. Clasificar las preguntas abiertas

Cuando no queden bloqueantes ni preocupaciones que se puedan corregir sin decidir algo, clasifica cada pregunta abierta:

- **Mecánica**: la respuesta se deduce de una decisión registrada, del enunciado o del golden dataset, o es de pura coherencia o redacción, y no cambia el comportamiento observable que pide la persona. Debes poder citar la fuente.
- **De intención**: cambia el alcance o el comportamiento observable, implica un compromiso entre alternativas razonables, o choca con una decisión ya tomada. **En caso de duda, es de intención.**

El `spec-reviewer` revisa también la clasificación. Tras clasificar, y antes de resolver o preguntar nada, lanza uno nuevo sobre la lista de preguntas clasificadas: pásale el modo, las rutas, el enunciado, las decisiones y, por cada pregunta, su identificador, la clasificación, la respuesta propuesta y la fuente citada si es mecánica. Pídele que, en lugar de su informe de hallazgos, diga por cada pregunta si disputa la clasificación y por qué. **Toda pregunta cuya clasificación dispute sube al lote de la persona como de intención**, sin que puedas rebatirlo. Esta revisión no baja ninguna pregunta de intención a mecánica.

Las mecánicas las resuelve el bucle: pide al `spec-writer` que registre cada resolución como decisión, indicando «resuelta por el bucle» y la fuente.

Las de intención solo las resuelve la persona. Preséntalas **en un solo lote**, todas a la vez, cada una con su contexto, opciones y recomendación. Escríbelas en la respuesta y **termina el turno a esperar**; no las des por respondidas, no asumas la recomendación y no sigas. Si usas `AskUserQuestion` y no caben en una sola llamada, usa texto. Si la persona responde solo algunas, las demás siguen abiertas.

Con las respuestas, pide al `spec-writer` que las registre como decisiones, actualice lo afectado y retire sus marcadores, y vuelve a b.

## e. Readiness y coherencia

Ejecuta:

```bash
# modo especificación
scripts/spec-readiness.sh especificación docs/spec/<corte>.md
scripts/spec-check.py docs/spec/<corte>.model.json docs/spec/<corte>.md
# modo diseño
scripts/spec-readiness.sh diseño docs/design/<corte>.md docs/spec/<especificación>.md
```

En modo especificación ejecuta **los dos** siempre, aunque falle el primero.

Si alguno falla, **no puedes declarar el documento listo**. `spec-check.py` sale con 1 si el modelo es incoherente y con 2 si no se ha podido comprobar (modelo ausente, ilegible o mal formado): los dos son fallo. Devuelve la salida al `spec-writer`, y tras la corrección vuelve a b; cuenta para el límite de rondas. No modifiques los scripts ni retires marcadores, preguntas, casos del modelo o dudas, ni añadas `exentos`, para que pasen.

Las líneas `EXENTO` se copian en la PR, en «Readiness». Las líneas `AVISO` de `spec-check.py` no lo hacen fallar, pero cada una debe corresponder a una pregunta presentada a la persona: si alguna no lo está, vuelve a d.

## f. Abrir la pull request

Antes del commit, verifica el árbol completo con `git status --porcelain --untracked-files=all`. **Si hay cualquier cambio fuera del documento del corte y su modelo** (modificado, preparado o sin seguimiento), **para**: no hagas commit, push ni PR; enumera esos ficheros y deja que la persona decida. No basta con no incluirlos, y no los descartes, muevas ni guardes en stash por tu cuenta.

Con el árbol verificado, haz commit del documento y, si lo tiene, de su modelo, y push, en comandos separados (skill `commit-and-push`). Abre la PR contra `main`. Si readiness falla o quedan preguntas abiertas, ábrela como borrador y dilo. **No la fusiones ni actives la fusión automática: fusionar es siempre de la persona.** Espera la CI e informa del resultado.

La descripción sigue la plantilla del modo, con todos los apartados y en este orden.

Modo especificación:

```markdown
## Corte especificado
<nombre, una o dos frases y ruta del fichero>

## Requisitos
<total; añadidos y modificados, por identificador>

## Decisiones
<total; nuevas en este bucle, separando las de la persona de las resueltas por el bucle, con su fuente>

## Coste
Rondas: <n> · Subagentes lanzados: <n> · Tokens de salida + escritura de caché: <n, según scripts/spec-loop-usage.sh><; excepciones al presupuesto, si las hubo>

## Rondas del bucle
<número; por ronda: líneas, requisitos, preguntas abiertas y hallazgos>

## Hallazgos por gravedad
| Gravedad | Encontrados | Corregidos | Sin corregir |
|---|---|---|---|
| Bloqueante | | | |
| Preocupación | | | |
| Detalle | | | |

<los no corregidos, uno por línea>

## Readiness
<LISTA o NO LISTA, con la salida de spec-readiness.sh y de spec-check.py, avisos incluidos; preguntas abiertas que queden>
```

Modo diseño:

```markdown
## Corte diseñado
<nombre, una o dos frases, ruta del documento y especificación funcional que cubre>

## Cobertura
<requisitos de la especificación citados sobre el total>

## Decisiones de diseño
| Id | Decisión | Alternativas consideradas | Motivo | Requisitos |
|---|---|---|---|---|
<todas las nuevas o modificadas en este bucle, indicando si las decidió la persona o las resolvió el bucle, con su fuente>

## Dependencias nuevas
| Dependencia | Para qué | Frente a no añadirla |
|---|---|---|
<una fila por dependencia; si no hay, «Ninguna.»>

## Coste
Rondas: <n> · Subagentes lanzados: <n> · Tokens de salida + escritura de caché: <n, según scripts/spec-loop-usage.sh><; excepciones al presupuesto, si las hubo>

## Rondas del bucle
<número; por ronda: líneas, decisiones, preguntas abiertas y hallazgos>

## Hallazgos por gravedad
| Gravedad | Encontrados | Corregidos | Sin corregir |
|---|---|---|---|
| Bloqueante | | | |
| Preocupación | | | |
| Detalle | | | |

<los no corregidos, uno por línea>

## Readiness
<LISTA o NO LISTA, con la salida del script; preguntas abiertas que queden>
```
