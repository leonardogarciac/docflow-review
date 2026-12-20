package dev.lgc.docflow;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Comprueba la coherencia aritmética de los importes de una factura:
 * <ul>
 * <li>{@code taxAmount} = HALF_UP({@code subtotal × taxRate / 100}, 2)</li>
 * <li>{@code total} = {@code subtotal + taxAmount}, exacto</li>
 * </ul>
 * El total se compara con el IVA recibido, no con el calculado, de modo que
 * un IVA incorrecto no provoca además un descuadre de total.
 */
final class InvoiceChecker {

	static final String TAX_MISMATCH = "TAX_MISMATCH";

	static final String TOTAL_MISMATCH = "TOTAL_MISMATCH";

	private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);

	private InvoiceChecker() {
	}

	static InvoiceCheckResponse check(InvoiceCheckRequest request) {
		BigDecimal expectedTax = request.subtotal()
			.multiply(request.taxRate())
			.divide(ONE_HUNDRED, 2, RoundingMode.HALF_UP);
		BigDecimal expectedTotal = request.subtotal().add(request.taxAmount());
		List<InvoiceCheckResponse.Issue> issues = new ArrayList<>();
		if (request.taxAmount().compareTo(expectedTax) != 0) {
			issues.add(new InvoiceCheckResponse.Issue(TAX_MISMATCH,
					"El IVA indicado (%s) no es el %s %% del subtotal; debería ser %s."
						.formatted(request.taxAmount().toPlainString(), request.taxRate().toPlainString(),
								expectedTax.toPlainString())));
		}
		if (request.total().compareTo(expectedTotal) != 0) {
			issues.add(new InvoiceCheckResponse.Issue(TOTAL_MISMATCH,
					"El total indicado (%s) no es subtotal + IVA; debería ser %s."
						.formatted(request.total().toPlainString(), expectedTotal.toPlainString())));
		}
		return new InvoiceCheckResponse(issues.isEmpty(), expectedTax.toPlainString(),
				expectedTotal.toPlainString(), List.copyOf(issues));
	}

}
