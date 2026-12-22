package dev.lgc.docflow.document;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import dev.lgc.docflow.extraction.Extraction;
import dev.lgc.docflow.validation.Issue;

/**
 * Cambio de estado condicionado al estado y la versión de partida, con su auditoría.
 *
 * @param data lo propio de la entrada de auditoría
 * @param extraction la extracción que se guarda, o {@code null} si no la hay
 */
public record Transition(UUID documentId, DocumentStatus from, int expectedVersion, DocumentStatus to, Actor actor,
		String event, Map<String, Object> data, int attemptsStarted, int attemptsFailed, Extraction extraction,
		List<Issue> issues) {

	public static Transition of(UUID documentId, DocumentStatus from, int expectedVersion, DocumentStatus to,
			String event, Map<String, Object> data) {
		return new Transition(documentId, from, expectedVersion, to, Actor.SISTEMA, event, data, 0, 0, null,
				List.of());
	}

}
