package dev.lgc.docflow.validation;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import dev.lgc.docflow.extraction.DocumentType;
import dev.lgc.docflow.extraction.Extraction;
import dev.lgc.docflow.extraction.Reading;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ValidatorTest {

	private static final LocalDate HOY = LocalDate.parse("2026-12-20");

	/** Factura limpia de una línea; cada test cambia lo que juzga. */
	private static Extraction factura(String numero, String divisa, String subtotal, String iva, String total) {
		return new Extraction(DocumentType.INVOICE, new Extraction.Party("Emisor", "B28401560"),
				new Extraction.Party(null, null), numero, null, divisa,
				List.of(new Extraction.Line("x", "1", "100.00", "100.00")), "0.00", subtotal, "21", iva, total);
	}

	private static Reading lectura(Extraction extraction, String fecha, String orden) {
		return new Reading(extraction, fecha, orden, Set.of(), false);
	}

	private static List<String> codigos(Validator.Result result) {
		return result.issues().stream().map(Issue::code).toList();
	}

	private static Validator.Result conFecha(String fecha, String orden) {
		return Validator.validate(lectura(factura("F-1", "EUR", "100.00", "21.00", "121.00"), fecha, orden), HOY);
	}

	/** RF-23, RF-24, RF-79. */
	@ParameterizedTest
	@CsvSource(nullValues = "-", value = {
			"16/03/2026, -, 2026-03-16, -",
			"03/16/2026, -, 2026-03-16, -",
			"16 de marzo de 2026, -, 2026-03-16, -",
			"2026-03-16, -, 2026-03-16, -",
			"05/05/2026, -, 2026-05-05, -",
			"03/04/2026, -, -, AMBIGUOUS_DATE",
			"03/04/2026, dd/mm/aaaa, 2026-04-03, -",
			"03/04/2026, mm/dd/aaaa, 2026-03-04, -",
			"31/02/2026, -, -, INVALID_ISSUE_DATE",
			"31 de febrero de 2026, -, -, INVALID_ISSUE_DATE",
			"-, -, -, MISSING_ISSUE_DATE" })
	void laFechaSoloSeConvierteSiEsInequivoca(String impresa, String orden, String iso, String codigo) {
		var result = conFecha(impresa, orden);

		assertThat(result.extraction().issueDate()).isEqualTo(iso);
		assertThat(codigos(result)).isEqualTo(codigo == null ? List.of() : List.of(codigo));
	}

	/** RF-18, RF-78: cada ausencia obligatoria da su problema, y solo ese. */
	@ParameterizedTest
	@CsvSource({ "issuer.taxId, MISSING_ISSUER_TAX_ID", "issuer.name, MISSING_FIELD",
			"invoiceNumber, MISSING_INVOICE_NUMBER", "currency, MISSING_FIELD", "lines, MISSING_FIELD",
			"discountAmount, MISSING_FIELD", "subtotal, MISSING_FIELD", "taxRate, MISSING_FIELD",
			"taxAmount, MISSING_FIELD", "total, MISSING_FIELD", "lines[0].quantity, MISSING_FIELD",
			"lines[0].unitPrice, MISSING_FIELD", "lines[0].amount, MISSING_FIELD" })
	void cadaCampoObligatorioAusenteSeSenala(String campo, String codigo) {
		var issue = codigo.equals("MISSING_FIELD") ? new Issue(codigo, campo) : new Issue(codigo);

		assertThat(valida(facturaSin(campo)).issues()).containsExactly(issue);
	}

	private static Extraction facturaSin(String campo) {
		var linea = new Extraction.Line("x", sin(campo, "lines[0].quantity", "1"),
				sin(campo, "lines[0].unitPrice", "100.00"), sin(campo, "lines[0].amount", "100.00"));
		return new Extraction(DocumentType.INVOICE,
				new Extraction.Party(sin(campo, "issuer.name", "Emisor"), sin(campo, "issuer.taxId", "B28401560")),
				new Extraction.Party(null, null), sin(campo, "invoiceNumber", "F-1"), null,
				sin(campo, "currency", "EUR"), campo.equals("lines") ? List.of() : List.of(linea),
				sin(campo, "discountAmount", "0.00"), sin(campo, "subtotal", "100.00"), sin(campo, "taxRate", "21"),
				sin(campo, "taxAmount", "21.00"), sin(campo, "total", "121.00"));
	}

	private static String sin(String ausente, String campo, String valor) {
		return campo.equals(ausente) ? null : valor;
	}

	/** RF-25 (D19). */
	@Test
	void esFuturaSoloSiEsPosteriorAHoy() {
		assertThat(codigos(conFecha("2026-12-20", null))).isEmpty();
		assertThat(codigos(conFecha("2026-12-21", null))).containsExactly("FUTURE_DATE");
	}

	/** RF-19: todos los problemas, no solo el primero. */
	@Test
	void acumulaTodosLosProblemas() {
		var result = Validator.validate(
				lectura(factura(null, "EUR", "100.00", "20.00", "120.00"), "2026-03-16", null), HOY);

		assertThat(codigos(result)).containsExactlyInAnyOrder("MISSING_INVOICE_NUMBER", "TAX_MISMATCH");
	}

	/** RF-26, RF-27, RF-28, RF-31 (D53, D61): IVA y total se juzgan sobre el subtotal impreso. */
	@Test
	void ivaYTotalSeJuzganSobreElSubtotalImpreso() {
		assertThat(codigos(valida(factura("F", "EUR", "90.00", "18.90", "108.90"))))
			.containsExactly("SUBTOTAL_MISMATCH");
		assertThat(codigos(valida(factura("F", "EUR", "90.00", "21.00", "121.00"))))
			.containsExactlyInAnyOrder("SUBTOTAL_MISMATCH", "TAX_MISMATCH", "TOTAL_MISMATCH");
	}

	/** RF-34, RF-18 (D70), RF-78. */
	@Test
	void sinDivisaOSinImporteSoloHayProblemaDeAusencia() {
		assertThat(valida(factura("F", null, "100.00", "21.00", "121.00")).issues())
			.containsExactly(new Issue("MISSING_FIELD", "currency"));
		assertThat(valida(factura("F", "EUR", null, "1.00", "5.00")).issues())
			.containsExactly(new Issue("MISSING_FIELD", "subtotal"));
	}

	/** RF-33: un tipo desconocido no acumula ausencias. */
	@Test
	void unTipoDesconocidoNoEsUnaFactura() {
		var vacio = new Extraction(DocumentType.UNKNOWN, new Extraction.Party(null, null),
				new Extraction.Party(null, null), null, null, null, List.of(), null, null, null, null, null);

		assertThat(codigos(valida(vacio, null))).containsExactly("NOT_AN_INVOICE");
	}

	private static Validator.Result valida(Extraction extraction) {
		return valida(extraction, "2026-03-16");
	}

	private static Validator.Result valida(Extraction extraction, String fecha) {
		return Validator.validate(lectura(extraction, fecha, null), HOY);
	}

}
