---
name: spec-loop
description: Orquesta el bucle de especificación de un corte (escribir, revisar, corregir, preguntar, comprobar readiness y abrir la PR sin fusionarla). Usar cuando se pida especificar un corte nuevo o actualizar una especificación de docs/spec/ a partir de un enunciado y unas decisiones ya tomadas.
argument-hint: "<enunciado del corte> <decisiones ya tomadas>"
disable-model-invocation: true
---

# Bucle de especificación

Entrada: el enunciado de un corte y las decisiones ya tomadas.

$ARGUMENTS

Si falta el enunciado, pídelo y no sigas. Si no hay decisiones tomadas, decláralo así a los subagentes.

El bucle lo orquestas tú, en la conversación principal: los subagentes no hablan con la persona ni se lanzan entre sí, y cada uno arranca sin contexto. Pásales siempre el enunciado íntegro, las decisiones, la ruta de la especificación (`docs/spec/<corte>.md`) y lo que se indica en cada paso. Las decisiones ya tomadas no se reabren.

## Antes de empezar

- Comprueba rama y estado del árbol. Si hay cambios fuera de `docs/spec/`, avisa ya: el paso f no hace commit mientras existan.
- Trabaja en una rama `docs/spec-<corte>` creada desde `main` actualizado, o en la rama de la especificación si ya existe.

## a. Escribir

Lanza el subagente `spec-writer` para producir o actualizar la especificación en `docs/spec/`.

## b. Revisar

Lanza el subagente `spec-reviewer` sobre el resultado, uno nuevo en cada ronda para que no arrastre sus juicios anteriores. Indícale la ruta, el enunciado y las decisiones.

Anota en cada ronda: líneas del documento (`wc -l`), número de requisitos y de preguntas abiertas, hallazgos por gravedad y zona (sección o requisito) de cada uno.

## c. Corregir

Si hay hallazgos **bloqueantes** o **preocupaciones**, devuelve el informe íntegro al `spec-writer` para corregir y repite desde b. Los **detalles** no provocan otra ronda: corrígelos solo si ya hay una corrección en marcha, o inclúyelos en la PR.

Límites:

- Máximo **tres rondas sobre la misma zona**.
- El documento **crece en vez de converger** si durante dos rondas seguidas aumentan las líneas, los requisitos o las preguntas sin que bajen los hallazgos bloqueantes y las preocupaciones. Crecer por registrar respuestas de la persona no cuenta.

Al alcanzar cualquiera de los dos, **para**: no lances más correcciones ni abras la PR. Entrega una retrospectiva con la zona afectada, la evolución de las cifras por ronda, los hallazgos que persisten, la causa probable y una recomendación, justificada, entre:

- **restar**: quitar alcance o requisitos;
- **revertir**: volver a la versión de una ronda anterior (indica cuál);
- **replantear**: cambiar el enunciado o una decisión, que solo puede hacer la persona.

## d. Clasificar las preguntas abiertas

Cuando no queden bloqueantes ni preocupaciones que se puedan corregir sin decidir algo, clasifica cada pregunta abierta:

- **Mecánica**: la respuesta se deduce de una decisión registrada, del enunciado o del golden dataset, o es de pura coherencia o redacción, y no cambia el comportamiento observable que pide la persona. Debes poder citar la fuente.
- **De intención**: cambia el alcance o el comportamiento observable, implica un compromiso entre alternativas razonables, o choca con una decisión ya tomada. **En caso de duda, es de intención.**

El `spec-reviewer` revisa también la clasificación. Tras clasificar, y antes de resolver o preguntar nada, lanza uno nuevo sobre la lista de preguntas clasificadas: pásale la ruta, el enunciado, las decisiones y, por cada pregunta, su identificador, la clasificación, la respuesta propuesta y la fuente citada si es mecánica. Pídele que, en lugar de su informe de hallazgos, diga por cada pregunta si disputa la clasificación y por qué. **Toda pregunta cuya clasificación dispute sube al lote de la persona como de intención**, sin que puedas rebatirlo. Esta revisión no baja ninguna pregunta de intención a mecánica.

Las mecánicas las resuelve el bucle: pide al `spec-writer` que registre cada resolución como decisión, indicando «resuelta por el bucle» y la fuente.

Las de intención solo las resuelve la persona. Preséntalas **en un solo lote**, todas a la vez, cada una con su contexto, opciones y recomendación. Escríbelas en la respuesta y **termina el turno a esperar**; no las des por respondidas, no asumas la recomendación y no sigas. Si usas `AskUserQuestion` y no caben en una sola llamada, usa texto. Si la persona responde solo algunas, las demás siguen abiertas.

Con las respuestas, pide al `spec-writer` que las registre como decisiones, actualice lo afectado y retire sus marcadores, y vuelve a b.

## e. Readiness

Ejecuta:

```bash
scripts/spec-readiness.sh docs/spec/<corte>.md
```

Si falla, **no puedes declarar la especificación lista**. Devuelve la salida al `spec-writer`, y tras la corrección vuelve a b; cuenta para el límite de rondas. No modifiques el script ni retires marcadores o preguntas para que pase.

## f. Abrir la pull request

Antes del commit, verifica el árbol completo con `git status --porcelain --untracked-files=all`. **Si hay cualquier cambio fuera de los ficheros de `docs/spec/` del corte** (modificado, preparado o sin seguimiento), **para**: no hagas commit, push ni PR; enumera esos ficheros y deja que la persona decida. No basta con no incluirlos, y no los descartes, muevas ni guardes en stash por tu cuenta.

Con el árbol verificado, haz commit de los ficheros del corte, y push, en comandos separados (skill `commit-and-push`). Abre la PR contra `main`. Si readiness falla o quedan preguntas abiertas, ábrela como borrador y dilo. **No la fusiones ni actives la fusión automática: fusionar es siempre de la persona.** Espera la CI e informa del resultado.

La descripción sigue esta plantilla, con todos los apartados y en este orden:

```markdown
## Corte especificado
<nombre, una o dos frases y ruta del fichero>

## Requisitos
<total; añadidos y modificados, por identificador>

## Decisiones
<total; nuevas en este bucle, separando las de la persona de las resueltas por el bucle, con su fuente>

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
<LISTA o NO LISTA, con la salida del script; preguntas abiertas que queden>
```
