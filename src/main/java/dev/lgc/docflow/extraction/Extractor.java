package dev.lgc.docflow.extraction;

public interface Extractor {

	/**
	 * @param attempt número de intentos iniciados, contando este (D76)
	 */
	ExtractionResult extract(byte[] content, int attempt);

}
