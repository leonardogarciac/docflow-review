package dev.lgc.docflow;

import java.util.List;

/**
 * Resultado de la comprobación. Los importes esperados se devuelven como
 * cadenas decimales para no perder precisión.
 *
 * @param consistent {@code true} si los importes cuadran
 * @param expectedTaxAmount IVA que corresponde: HALF_UP({@code subtotal × taxRate / 100}, 2)
 * @param expectedTotal {@code subtotal + taxAmount} recibido
 * @param issues problemas detectados; vacío si cuadra
 */
record InvoiceCheckResponse(boolean consistent, String expectedTaxAmount, String expectedTotal, List<Issue> issues) {

	record Issue(String code, String message) {
	}

}
