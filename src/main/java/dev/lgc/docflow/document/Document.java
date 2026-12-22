package dev.lgc.docflow.document;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import dev.lgc.docflow.extraction.Extraction;
import dev.lgc.docflow.validation.Issue;

/** Instantánea coherente de un documento. */
public record Document(UUID id, DocumentStatus status, FileData file, Instant receivedAt, Extraction extraction,
		List<Issue> issues, List<HistoryEntry> history) {

	public record FileData(String name, String contentType, long sizeBytes) {
	}

	public record HistoryEntry(String type, DocumentStatus from, DocumentStatus to, Instant at, String event,
			Actor actor, Map<String, Object> data) {
	}

}
