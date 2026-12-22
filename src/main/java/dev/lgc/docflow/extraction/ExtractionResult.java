package dev.lgc.docflow.extraction;

public sealed interface ExtractionResult {

	record Success(Reading reading) implements ExtractionResult {
	}

	record Failure(String cause) implements ExtractionResult {
	}

}
