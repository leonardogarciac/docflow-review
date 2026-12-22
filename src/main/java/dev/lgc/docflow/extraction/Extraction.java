package dev.lgc.docflow.extraction;

import java.util.List;

/**
 * Campos extraídos, con el esquema de {@code expected.json} del golden dataset sin
 * {@code expectedIssues}. Importes, cantidades y tipos son cadenas decimales; lo ausente es
 * {@code null}.
 */
public record Extraction(DocumentType documentType, Party issuer, Party customer, String invoiceNumber,
		String issueDate, String currency, List<Line> lines, String discountAmount, String subtotal,
		String taxRate, String taxAmount, String total) {

	public record Party(String name, String taxId) {
	}

	public record Line(String description, String quantity, String unitPrice, String amount) {
	}

	public Extraction withIssueDate(String date) {
		return new Extraction(documentType, issuer, customer, invoiceNumber, date, currency, lines,
				discountAmount, subtotal, taxRate, taxAmount, total);
	}

}
