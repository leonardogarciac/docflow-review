package dev.lgc.docflow.api;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import dev.lgc.docflow.document.Document;
import dev.lgc.docflow.document.DocumentStatus;
import dev.lgc.docflow.extraction.Extraction;
import dev.lgc.docflow.validation.Issue;

/**
 * Representación de un documento (sección 5.2), con {@code alreadyExisted} de la subida.
 * {@code decision} es {@code null} mientras no haya decisiones.
 */
record DocumentResponse(UUID id, DocumentStatus status, Document.FileData file, Instant receivedAt,
		Extraction extraction, List<Issue> issues, Object decision, List<Map<String, Object>> history,
		boolean alreadyExisted) {

	static DocumentResponse of(Document document, boolean alreadyExisted) {
		return new DocumentResponse(document.id(), document.status(), document.file(), document.receivedAt(),
				document.extraction(), document.issues(), null,
				document.history().stream().map(DocumentResponse::entry).toList(), alreadyExisted);
	}

	private static Map<String, Object> entry(Document.HistoryEntry entry) {
		var map = new LinkedHashMap<String, Object>();
		map.put("type", entry.type());
		map.put("from", entry.from());
		map.put("to", entry.to());
		map.put("at", entry.at());
		map.put("event", entry.event());
		map.put("actor", entry.actor());
		map.putAll(entry.data());
		return map;
	}

}
