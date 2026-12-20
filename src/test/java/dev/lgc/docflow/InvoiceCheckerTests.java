package dev.lgc.docflow;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class InvoiceCheckerTests {

	private static InvoiceCheckResponse check(String subtotal, String taxRate, String taxAmount, String total) {
		return InvoiceChecker.check(new InvoiceCheckRequest(new BigDecimal(subtotal), new BigDecimal(taxRate),
				new BigDecimal(taxAmount), new BigDecimal(total)));
	}

	private static List<String> codes(InvoiceCheckResponse response) {
		return response.issues().stream().map(InvoiceCheckResponse.Issue::code).toList();
	}

	@Test
	void cuadraConIva21() {
		InvoiceCheckResponse response = check("159.80", "21", "33.56", "193.36");

		assertThat(response.consistent()).isTrue();
		assertThat(response.issues()).isEmpty();
		assertThat(response.expectedTaxAmount()).isEqualTo("33.56");
		assertThat(response.expectedTotal()).isEqualTo("193.36");
	}

	@Test
	void cuadraConIva10Y4() {
		assertThat(check("427.00", "10", "42.70", "469.70").consistent()).isTrue();
		assertThat(check("441.00", "4", "17.64", "458.64").consistent()).isTrue();
	}

	@Test
	void cuadraSiEstaExentaConTipoCero() {
		assertThat(check("1800.00", "0", "0.00", "1800.00").consistent()).isTrue();
	}

	@Test
	void redondeaMedioCentimoHaciaArriba() {
		// 150.50 × 21 % = 31.605 → 31.61 (HALF_UP)
		InvoiceCheckResponse response = check("150.50", "21", "31.61", "182.11");

		assertThat(response.consistent()).isTrue();
		assertThat(response.expectedTaxAmount()).isEqualTo("31.61");
	}

	@Test
	void unIvaRedondeadoHaciaAbajoEnElMedioCentimoNoCuadra() {
		InvoiceCheckResponse response = check("150.50", "21", "31.60", "182.10");

		assertThat(codes(response)).containsExactly(InvoiceChecker.TAX_MISMATCH);
		assertThat(response.expectedTaxAmount()).isEqualTo("31.61");
	}

	@Test
	void cuadraUnaRectificativaConImportesNegativos() {
		InvoiceCheckResponse response = check("-104.30", "21", "-21.90", "-126.20");

		assertThat(response.consistent()).isTrue();
		assertThat(response.expectedTaxAmount()).isEqualTo("-21.90");
	}

	@Test
	void detectaTotalQueNoEsBasePorIva() {
		InvoiceCheckResponse response = check("1000.00", "21", "210.00", "1120.00");

		assertThat(response.consistent()).isFalse();
		assertThat(codes(response)).containsExactly(InvoiceChecker.TOTAL_MISMATCH);
		assertThat(response.expectedTotal()).isEqualTo("1210.00");
	}

	@Test
	void detectaIvaQueNoEsElPorcentajeDeLaBase() {
		// El total suma la base y el IVA impreso: solo falla el IVA.
		InvoiceCheckResponse response = check("1000.00", "21", "201.00", "1201.00");

		assertThat(response.consistent()).isFalse();
		assertThat(codes(response)).containsExactly(InvoiceChecker.TAX_MISMATCH);
		assertThat(response.expectedTaxAmount()).isEqualTo("210.00");
	}

	@Test
	void informaDeAmbosProblemasSiFallanIvaYTotal() {
		InvoiceCheckResponse response = check("1000.00", "21", "201.00", "1210.00");

		assertThat(codes(response)).containsExactly(InvoiceChecker.TAX_MISMATCH, InvoiceChecker.TOTAL_MISMATCH);
	}

	@Test
	void comparaPorValorSinImportarLaEscala() {
		assertThat(check("1000", "21", "210", "1210.00").consistent()).isTrue();
	}

}
