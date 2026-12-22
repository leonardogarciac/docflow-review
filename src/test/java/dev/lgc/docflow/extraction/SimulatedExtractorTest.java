package dev.lgc.docflow.extraction;

import java.util.stream.Stream;

import dev.lgc.docflow.support.Ficheros;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import static org.assertj.core.api.Assertions.assertThat;

class SimulatedExtractorTest {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final Extractor extractor = new SimulatedExtractor();

	/** RF-13, D56: el registro, escrito aparte, coincide con el golden dataset (salvo issueDate, que fija la validación). */
	@ParameterizedTest
	@MethodSource("golden")
	void elRegistroCoincideConElGoldenDataset(String caso) {
		var esperado = (ObjectNode) JSON.readTree(Ficheros.recurso("/golden/cases/" + caso + "/expected.json"));
		esperado.remove("expectedIssues");
		esperado.putNull("issueDate");

		var result = this.extractor.extract(Ficheros.escenario(caso), 1);

		assertThat(result).isInstanceOf(ExtractionResult.Success.class);
		JsonNode leido = JSON.valueToTree(((ExtractionResult.Success) result).reading().extraction());
		assertThat(leido).isEqualTo(esperado);
	}

	static Stream<String> golden() {
		return JSON.readTree(Ficheros.recurso("/golden/manifest.json"))
			.path("cases")
			.valueStream()
			.map(c -> c.path("id").asString());
	}

	/** RF-12. */
	@ParameterizedTest
	@MethodSource("golden")
	void elMismoContenidoDaSiempreElMismoResultado(String caso) {
		byte[] contenido = Ficheros.escenario(caso);
		var primero = this.extractor.extract(contenido, 1);

		for (int i = 0; i < 9; i++) {
			assertThat(this.extractor.extract(contenido, 1)).isEqualTo(primero);
		}
	}

	/** RF-12, RF-13 (D11). */
	@Test
	void elEscenarioDeReintentoFallaSoloEnElPrimerIntento() {
		byte[] contenido = Ficheros.escenario("retry-after-failure");

		assertThat(this.extractor.extract(contenido, 1)).isInstanceOf(ExtractionResult.Failure.class);
		assertThat(this.extractor.extract(contenido, 2)).isInstanceOf(ExtractionResult.Success.class);
		assertThat(this.extractor.extract(Ficheros.escenario("total-failure"), 2))
			.isInstanceOf(ExtractionResult.Failure.class);
	}

	/** RF-05, RF-75 (D41, DD-14). */
	@Test
	void laLegibilidadSeCompruebaAntesDeConsultarElRegistro() {
		legible(Ficheros.jpegCmyk());
		legible(Ficheros.imagen("png"));
		legible(basuraAlFinalDeLaTablaXref(Ficheros.pdf("reparable")));
		// Truncado: legible solo si conserva alguna página.
		legible(sinTablaXref(Ficheros.pdf("conserva la página")));
		ilegible(java.util.Arrays.copyOf(Ficheros.pdf("solo la cabecera"), 20));
		ilegible(Ficheros.truncar(Ficheros.imagen("jpeg")));
		ilegible(Ficheros.truncar(Ficheros.imagen("png")));
		ilegible(Ficheros.pdfSinPaginas());
		ilegible(Ficheros.pdfConContrasena());
		ilegible("%PDF-1.7 nada más".getBytes());
	}

	private static byte[] basuraAlFinalDeLaTablaXref(byte[] pdf) {
		String texto = new String(pdf, java.nio.charset.StandardCharsets.ISO_8859_1);
		return texto.replaceAll("startxref\\s+\\d+", "startxref\n7")
			.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
	}

	private static byte[] sinTablaXref(byte[] pdf) {
		String texto = new String(pdf, java.nio.charset.StandardCharsets.ISO_8859_1);
		int fin = texto.lastIndexOf("endobj") + "endobj".length();
		return java.util.Arrays.copyOf(pdf, fin);
	}

	private void legible(byte[] contenido) {
		assertThat(this.extractor.extract(contenido, 1)).isInstanceOf(ExtractionResult.Success.class);
	}

	private void ilegible(byte[] contenido) {
		assertThat(this.extractor.extract(contenido, 1)).isInstanceOf(ExtractionResult.Failure.class);
	}

}
