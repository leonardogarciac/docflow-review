package dev.lgc.docflow.validation;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Predicate;

import dev.lgc.docflow.extraction.Extraction;

/**
 * Reglas de duplicado de negocio como funciones puras (DD-10). La búsqueda de los documentos con los que
 * se compara es de {@code persistence}.
 */
public final class Duplicates {

	/** Emisor y número con los que se comparan los documentos (D14). */
	public record Key(String issuerTaxId, String invoiceNumber) {
	}

	/** Otro documento con la misma clave; {@code total} puede faltar. */
	public record Candidate(String documentId, BigDecimal total) {
	}

	private Duplicates() {
	}

	/** Solo letras y dígitos, en mayúsculas; {@code null} si no queda ninguno (D14). */
	public static String normalizeTaxId(String taxId) {
		if (taxId == null) {
			return null;
		}
		String normalized = taxId.codePoints()
			.filter(Character::isLetterOrDigit)
			.collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
			.toString()
			.toUpperCase(Locale.ROOT);
		return normalized.isEmpty() ? null : normalized;
	}

	/** Vacía si falta el NIF o el número: entonces no se evalúa duplicado (RF-39). */
	public static Optional<Key> key(Extraction extraction) {
		String taxId = normalizeTaxId(extraction.issuer().taxId());
		if (taxId == null || extraction.invoiceNumber() == null) {
			return Optional.empty();
		}
		return Optional.of(new Key(taxId, extraction.invoiceNumber()));
	}

	/**
	 * @param total el del documento que se juzga, o {@code null}
	 * @param oldestFirst los documentos con la misma clave, del más antiguo al más reciente
	 * @return como mucho un problema de cada clase, enlazado con el más antiguo de su grupo (D37, D63, D64)
	 */
	public static List<Issue> issues(BigDecimal total, List<Candidate> oldestFirst) {
		Predicate<Candidate> sameTotal = other -> total != null && other.total() != null
				&& total.compareTo(other.total()) == 0;
		var issues = new ArrayList<Issue>();
		add(issues, "DUPLICATE_OF", oldestFirst, sameTotal);
		add(issues, "POSSIBLE_DUPLICATE_OF", oldestFirst, sameTotal.negate());
		return List.copyOf(issues);
	}

	private static void add(List<Issue> issues, String code, List<Candidate> candidates, Predicate<Candidate> group) {
		candidates.stream()
			.filter(group)
			.findFirst()
			.ifPresent(oldest -> issues.add(new Issue(code, null, oldest.documentId())));
	}

}
