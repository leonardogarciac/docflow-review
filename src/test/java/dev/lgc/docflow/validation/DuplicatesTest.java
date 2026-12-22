package dev.lgc.docflow.validation;

import java.math.BigDecimal;
import java.util.List;

import dev.lgc.docflow.validation.Duplicates.Candidate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class DuplicatesTest {

	private static Candidate candidato(String id, String total) {
		return new Candidate(id, total == null ? null : new BigDecimal(total));
	}

	/** RF-37 (D14). */
	@ParameterizedTest
	@CsvSource(value = { "B28401560, B28401560", "b-28.401.560, B28401560", "' es B-1 ', ESB1", "' -./ ', NULL",
			"NULL, NULL" }, nullValues = "NULL")
	void elNifSeQuedaEnLetrasYDigitosEnMayusculas(String impreso, String normalizado) {
		assertThat(Duplicates.normalizeTaxId(impreso)).isEqualTo(normalizado);
	}

	/** RF-37, RF-38 (D37, D63, D64). */
	@Test
	void comoMuchoUnProblemaDeCadaClaseConElMasAntiguoDeSuGrupo() {
		var candidatos = List.of(candidato("sin-total", null), candidato("igual", "121.0"),
				candidato("distinto", "200.00"), candidato("igual-posterior", "121.00"));

		assertThat(Duplicates.issues(new BigDecimal("121.00"), candidatos)).containsExactly(
				new Issue("DUPLICATE_OF", null, "igual"), new Issue("POSSIBLE_DUPLICATE_OF", null, "sin-total"));
		assertThat(Duplicates.issues(null, candidatos))
			.containsExactly(new Issue("POSSIBLE_DUPLICATE_OF", null, "sin-total"));
		assertThat(Duplicates.issues(new BigDecimal("121.00"), List.of())).isEmpty();
	}

}
