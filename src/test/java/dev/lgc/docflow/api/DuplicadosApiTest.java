package dev.lgc.docflow.api;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import dev.lgc.docflow.extraction.DocumentType;
import dev.lgc.docflow.extraction.Extraction;
import dev.lgc.docflow.extraction.ExtractionResult;
import dev.lgc.docflow.extraction.Extractor;
import dev.lgc.docflow.extraction.Reading;
import dev.lgc.docflow.support.ApiTestBase;
import dev.lgc.docflow.support.Ficheros;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;

/** Duplicados de negocio vistos por la respuesta de la subida (RF-07, RF-37 a RF-40, RF-74). */
class DuplicadosApiTest extends ApiTestBase {

	@MockitoSpyBean
	private Extractor extractor;

	private int ficheros;

	private JsonNode subirEscenario(String id) {
		return subir(Ficheros.escenario(id)).cuerpo();
	}

	/** Sube un fichero nuevo del que el extractor lee esta factura. */
	private JsonNode subirFactura(String nif, String numero, String total) {
		byte[] contenido = Ficheros.pdf("factura " + ++this.ficheros);
		var factura = new Extraction(DocumentType.INVOICE, new Extraction.Party("Emisor S.L.", nif), null, numero,
				null, "EUR", List.of(new Extraction.Line("Servicio", "1", "100.00", "100.00")), "0.00", "100.00", "21",
				"21.00", total);
		doReturn(new ExtractionResult.Success(new Reading(factura, "15/01/2026", null, Set.of(), false)))
			.when(this.extractor)
			.extract(eq(contenido), anyInt());
		return subir(contenido).cuerpo();
	}

	/** Cada problema como «CÓDIGO id-relacionado». */
	private static List<String> enlaces(JsonNode documento) {
		var enlaces = new ArrayList<String>();
		documento.path("issues")
			.forEach(p -> enlaces.add(p.path("code").asString()
					+ (p.has("relatedDocumentId") ? " " + p.path("relatedDocumentId").asString() : "")));
		return enlaces;
	}

	private static String id(JsonNode documento) {
		return documento.path("id").asString();
	}

	private static String duplicadoDe(JsonNode documento) {
		return "DUPLICATE_OF " + id(documento);
	}

	private static String posibleDuplicadoDe(JsonNode documento) {
		return "POSSIBLE_DUPLICATE_OF " + id(documento);
	}

	private void forzarEstado(JsonNode documento, String estado) {
		this.jdbc.sql("UPDATE document SET status = ? WHERE id = CAST(? AS uuid)")
			.params(estado, id(documento))
			.update();
	}

	/** RF-07, RF-37, RF-38 y los dos casos de duplicado del golden dataset, con clean-21 de contexto. */
	@ParameterizedTest
	@ValueSource(strings = { "duplicate-exact", "duplicate-conflict" })
	void losCasosDeDuplicadoDelGoldenDataset(String caso) {
		var original = subirEscenario("clean-21");
		var esperado = (ObjectNode) JSON.readTree(Ficheros.recurso("/golden/cases/" + caso + "/expected.json"));
		var problema = esperado.remove("expectedIssues").path(0).asString().split(":");

		var respuesta = subir(Ficheros.escenario(caso));

		var doc = respuesta.cuerpo();
		assertThat(respuesta.estado()).isEqualTo(201);
		assertThat(id(doc)).isNotEqualTo(id(original));
		assertThat(documentos()).isEqualTo(2);
		assertThat(doc.path("extraction")).isEqualTo(esperado);
		assertThat(problema[1]).isEqualTo("clean-21");
		assertThat(enlaces(doc)).containsExactly(problema[0] + " " + id(original));
		assertThat(doc.path("status").asString()).isEqualTo("NECESITA_REVISION");
		assertThat(doc.path("history").path(2).path("to").asString()).isEqualTo("NECESITA_REVISION");
	}

	/** RF-74: objeto con código y documento relacionado, igual en la auditoría y al repetir la subida. */
	@Test
	void elProblemaLlevaElDocumentoRelacionado() {
		var original = subirEscenario("clean-21");

		var doc = subirEscenario("duplicate-exact");

		var esperado = JSON.readTree(
				"[{\"code\":\"DUPLICATE_OF\",\"relatedDocumentId\":\"" + id(original) + "\"}]");
		assertThat(doc.path("issues")).isEqualTo(esperado);
		assertThat(doc.path("history").path(2).path("issues")).isEqualTo(esperado);
		var repeticion = subir(Ficheros.escenario("duplicate-exact"));
		assertThat(repeticion.estado()).isEqualTo(200);
		assertThat(repeticion.cuerpo().path("issues")).isEqualTo(esperado);
	}

	/** RF-37, RF-38 (D37, D64): los dos códigos, cada uno al más antiguo de su grupo. */
	@Test
	void conCoincidentesDeLasDosClasesSeEnlazaElMasAntiguoDeCadaGrupo() {
		var distinto = subirFactura("B28401560", "F-1", "200.00");
		var igual = subirFactura("B28401560", "F-1", "121.00");
		subirFactura("B28401560", "F-1", "300.00");
		subirFactura("B28401560", "F-1", "121.00");

		var doc = subirFactura("B28401560", "F-1", "121.00");

		assertThat(enlaces(doc)).containsExactly(duplicadoDe(igual), posibleDuplicadoDe(distinto));
	}

	/** D37, DD-7: el más antiguo es el de recepción anterior, no el insertado antes. */
	@Test
	void elMasAntiguoEsElRecibidoAntes() {
		ahora = Instant.parse("2026-12-20T12:00:00Z");
		subirFactura("B28401560", "F-1", "121.00");
		ahora = Instant.parse("2026-12-20T11:00:00Z");
		var anterior = subirFactura("B28401560", "F-1", "121.00");

		var doc = subirFactura("B28401560", "F-1", "121.00");

		assertThat(enlaces(doc)).containsExactly(duplicadoDe(anterior));
	}

	/** RF-38 (D63, DD-15): sin total en el nuevo, en el existente o en ambos. */
	@ParameterizedTest
	@CsvSource({ "duplicate-total-present, duplicate-total-missing-1",
			"duplicate-total-missing-1, duplicate-total-present",
			"duplicate-total-missing-1, duplicate-total-missing-2" })
	void sinTotalEsPosibleDuplicado(String existente, String nuevo) {
		var primero = subirEscenario(existente);

		var doc = subirEscenario(nuevo);

		assertThat(enlaces(doc)).contains(posibleDuplicadoDe(primero));
		assertThat(codigos(doc.path("issues"))).doesNotContain("DUPLICATE_OF");
		assertThat(doc.path("status").asString()).isEqualTo("NECESITA_REVISION");
	}

	/** RF-37 (D14): el total se compara como número y el NIF, sin separadores y en mayúsculas. */
	@ParameterizedTest
	@CsvSource({ "B28401560, 121.0", "b-28.401.560, 121.00", "' B28401560 ', 121" })
	void elNifSeNormalizaYElTotalSeComparaComoNumero(String nif, String total) {
		var original = subirFactura("B28401560", "F-1", "121.00");

		var doc = subirFactura(nif, "F-1", total);

		assertThat(enlaces(doc)).containsExactly(duplicadoDe(original));
	}

	/** RF-39: otro número u otro NIF no coinciden; el número se compara tal cual. */
	@ParameterizedTest
	@CsvSource({ "B28401560, F-2", "B28401560, f-1", "A41205634, F-1" })
	void otroNumeroUOtroNifNoEsDuplicado(String nif, String numero) {
		subirFactura("B28401560", "F-1", "121.00");

		var doc = subirFactura(nif, numero, "121.00");

		assertThat(enlaces(doc)).isEmpty();
		assertThat(doc.path("status").asString()).isEqualTo("LISTO_PARA_REVISAR");
	}

	/** RF-39 (D14): sin NIF, o con un NIF de solo separadores, no se evalúa. */
	@ParameterizedTest
	@CsvSource(value = { "NULL", "-" }, nullValues = "NULL")
	void sinNifNoSeEvalua(String nif) {
		subirFactura(nif, "F-1", "121.00");

		var doc = subirFactura(nif, "F-1", "121.00");

		assertThat(enlaces(doc)).noneMatch(e -> e.contains("DUPLICATE"));
	}

	/** RF-39 ({@code RD-duplicados}): sin número de factura no hay coincidencia de número. */
	@Test
	void sinNumeroDeFacturaNoSeMarcaComoDuplicado() {
		subirFactura("B28401560", null, "121.00");

		var doc = subirFactura("B28401560", null, "121.00");

		assertThat(enlaces(doc)).containsExactly("MISSING_INVOICE_NUMBER");
	}

	/** RF-39 (D15). Los estados sin operación propia todavía se fuerzan en la base de datos. */
	@ParameterizedTest
	@CsvSource({ "LISTO_PARA_REVISAR, true", "NECESITA_REVISION, true", "APROBADO, true", "RECHAZADO, false",
			"ERROR_EXTRACCION, false", "RECIBIDO, false", "EXTRAYENDO, false" })
	void soloCuentanLosDocumentosEnRevisionOAprobados(String estado, boolean cuenta) {
		var original = subirEscenario("clean-21");
		forzarEstado(original, estado);

		var doc = subirEscenario("duplicate-exact");

		assertThat(enlaces(doc)).isEqualTo(cuenta ? List.of(duplicadoDe(original)) : List.of());
	}

	/** RF-39, RF-40: cada factura limpia del golden dataset, sola, no se marca contra nada. */
	@Test
	void losCasosLimpiosNoSeMarcanComoDuplicados() {
		var limpios = JSON.readTree(Ficheros.recurso("/golden/manifest.json"))
			.path("cases")
			.valueStream()
			.map(c -> c.path("id").asString())
			.filter(c -> !c.startsWith("duplicate-"))
			.toList();

		var marcados = Stream.of(limpios.toArray(String[]::new))
			.map(this::subirEscenario)
			.filter(doc -> enlaces(doc).stream().anyMatch(e -> e.contains("DUPLICATE")))
			.toList();

		assertThat(marcados).isEmpty();
		assertThat(documentos()).isEqualTo(limpios.size());
	}

}
