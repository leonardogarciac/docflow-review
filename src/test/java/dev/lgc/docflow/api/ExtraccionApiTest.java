package dev.lgc.docflow.api;

import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

import dev.lgc.docflow.extraction.Extractor;
import dev.lgc.docflow.support.ApiTestBase;
import dev.lgc.docflow.support.Ficheros;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;

/** Extracción y validación vistas por la respuesta de la subida. */
class ExtraccionApiTest extends ApiTestBase {

	@MockitoSpyBean
	private Extractor extractor;

	/**
	 * Golden dataset: RF-10, RF-11, RF-19 a RF-30, RF-32 a RF-36, RF-74. Los dos casos de duplicado
	 * necesitan otro documento de contexto: están en {@code DuplicadosApiTest}.
	 */
	@ParameterizedTest
	@MethodSource("goldenSinDuplicados")
	void cadaCasoDelGoldenDataset(String caso) {
		var esperado = (ObjectNode) JSON.readTree(Ficheros.recurso("/golden/cases/" + caso + "/expected.json"));
		JsonNode problemas = esperado.remove("expectedIssues");

		var doc = subir(Ficheros.escenario(caso)).cuerpo();

		assertThat(doc.path("extraction")).isEqualTo(esperado);
		assertThat(codigos(doc.path("issues")))
			.containsExactlyElementsOf(problemas.valueStream().map(JsonNode::asString).toList());
		String estado = problemas.isEmpty() ? "LISTO_PARA_REVISAR" : "NECESITA_REVISION";
		assertThat(doc.path("status").asString()).isEqualTo(estado);
		assertThat(doc.path("history").path(2).path("to").asString()).isEqualTo(estado);
		assertThat(doc.path("history").path(2).path("issues")).isEqualTo(doc.path("issues"));
	}

	static Stream<String> goldenSinDuplicados() {
		return JSON.readTree(Ficheros.recurso("/golden/manifest.json"))
			.path("cases")
			.valueStream()
			.map(c -> c.path("id").asString())
			.filter(id -> !id.startsWith("duplicate-"));
	}

	/** RF-13, RF-18, RF-31, RF-77, RF-78, RF-79. */
	@ParameterizedTest
	@MethodSource("escenariosFueraDelGolden")
	void escenariosFueraDelGoldenDataset(String escenario, List<String> esperados) {
		var doc = subir(Ficheros.escenario(escenario)).cuerpo();

		assertThat(codigos(doc.path("issues"))).containsExactlyInAnyOrderElementsOf(esperados);
		assertThat(doc.path("status").asString()).isEqualTo("NECESITA_REVISION");
	}

	static Stream<Arguments> escenariosFueraDelGolden() {
		return Stream.of(Arguments.of("partial", List.of("MISSING_FIELD issuer.name", "MISSING_FIELD subtotal")),
				Arguments.of("impossible-date", List.of("INVALID_ISSUE_DATE")),
				Arguments.of("subtotal-mismatch", List.of("SUBTOTAL_MISMATCH")),
				Arguments.of("line-amount-mismatch", List.of("LINE_AMOUNT_MISMATCH lines[0].amount")),
				Arguments.of("line-without-quantity", List.of("MISSING_FIELD lines[0].quantity")),
				Arguments.of("null-discount", List.of("MISSING_FIELD discountAmount")));
	}

	/** RF-13, RF-14: el fallo total y el primer intento del escenario de reintento. */
	@ParameterizedTest
	@MethodSource("escenariosDeFallo")
	void losEscenariosDeFalloQuedanEnErrorDeExtraccion(String escenario) {
		var doc = subir(Ficheros.escenario(escenario)).cuerpo();

		assertThat(doc.path("status").asString()).isEqualTo("ERROR_EXTRACCION");
		assertThat(doc.path("history").path(2).path("cause").asString()).isNotBlank();
	}

	static Stream<String> escenariosDeFallo() {
		return Stream.of("total-failure", "retry-after-failure");
	}

	/** RF-75 (D34). */
	@Test
	void unContenidoLegibleNoRegistradoDaLaExtraccionLimpiaGenerica() {
		var doc = subir(Ficheros.pdf("no registrado")).cuerpo();

		assertThat(doc.path("status").asString()).isEqualTo("LISTO_PARA_REVISAR");
		assertThat(doc.path("extraction").path("documentType").asString()).isEqualTo("INVOICE");
		assertThat(doc.path("issues")).isEmpty();
	}

	/** RF-14 (D77): cuenta como intento completado con fallo y no es un fallo interno. */
	@Test
	void unaExcepcionInesperadaDelExtractorEsUnFalloTotal() {
		doThrow(new IllegalStateException("inesperada")).when(this.extractor).extract(any(), anyInt());

		var respuesta = subir(Ficheros.pdf("excepción"));

		assertThat(respuesta.estado()).isEqualTo(201);
		assertThat(respuesta.cuerpo().path("status").asString()).isEqualTo("ERROR_EXTRACCION");
		assertThat(this.jdbc.sql("SELECT attempts_failed FROM document").query(Integer.class).single()).isOne();
	}

	/** RF-25 (D39): «hoy» es el de la zona configurada, no el de UTC. */
	@Test
	void elDiaActualEsElDeLaZonaConfigurada() {
		// En Madrid ya es 15/02/2027, la fecha de emisión del escenario; en UTC, todavía el 14.
		ahora = Instant.parse("2027-02-14T23:30:00Z");

		var doc = subir(Ficheros.escenario("future-date")).cuerpo();

		assertThat(codigos(doc.path("issues"))).doesNotContain("FUTURE_DATE");
	}

}
