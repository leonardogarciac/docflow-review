package dev.lgc.docflow.validation;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import dev.lgc.docflow.extraction.DocumentType;
import dev.lgc.docflow.extraction.Extraction;
import dev.lgc.docflow.extraction.Reading;

/** Validaciones como funciones puras (DD-16). Los duplicados no se juzgan aquí. */
public final class Validator {

	/**
	 * @param extraction la leída, con {@code issueDate} ya convertida o a {@code null}
	 * @param issues todos los problemas, en orden fijo
	 */
	public record Result(Extraction extraction, List<Issue> issues) {
	}

	private final Reading reading;

	private final boolean invoice;

	private final List<Issue> issues = new ArrayList<>();

	private Validator(Reading reading) {
		this.reading = reading;
		DocumentType type = reading.extraction().documentType();
		this.invoice = type == DocumentType.INVOICE || type == DocumentType.CREDIT_NOTE;
	}

	public static Result validate(Reading reading, LocalDate today) {
		return new Validator(reading).run(today);
	}

	private Result run(LocalDate today) {
		Extraction e = this.reading.extraction();
		if (this.reading.illegible()) {
			this.issues.add(new Issue("ILLEGIBLE"));
		}
		if (!this.invoice) {
			this.issues.add(new Issue("NOT_AN_INVOICE"));
		}
		required(e.issuer().taxId(), "issuer.taxId", new Issue("MISSING_ISSUER_TAX_ID"));
		required(e.issuer().name(), "issuer.name");
		required(e.invoiceNumber(), "invoiceNumber", new Issue("MISSING_INVOICE_NUMBER"));
		String issueDate = issueDate(today);
		required(e.currency(), "currency");
		if (e.currency() != null && !e.currency().equals("EUR")) {
			this.issues.add(new Issue("UNSUPPORTED_CURRENCY"));
		}
		if (e.lines().isEmpty()) {
			required(null, "lines");
		}
		if (!this.reading.illegible()) {
			required(e.discountAmount(), "discountAmount");
		}
		required(e.subtotal(), "subtotal");
		required(e.taxRate(), "taxRate");
		required(e.taxAmount(), "taxAmount");
		required(e.total(), "total");
		lines(e);
		amounts(e);
		return new Result(e.withIssueDate(issueDate), List.copyOf(this.issues));
	}

	private void required(Object value, String field) {
		required(value, field, new Issue("MISSING_FIELD", field));
	}

	/** La ausencia no se registra si el campo es ilegible ni si el documento no es una factura. */
	private void required(Object value, String field, Issue issue) {
		if (value == null && this.invoice && !this.reading.illegibleFields().contains(field)) {
			this.issues.add(issue);
		}
	}

	private String issueDate(LocalDate today) {
		if (this.reading.illegibleFields().contains("issueDate")) {
			return null;
		}
		String printed = this.reading.printedDate();
		if (printed == null) {
			if (this.invoice) {
				this.issues.add(new Issue("MISSING_ISSUE_DATE"));
			}
			return null;
		}
		Set<LocalDate> days = PrintedDates.readings(printed, this.reading.dateOrder());
		if (days.size() != 1) {
			this.issues.add(new Issue(days.isEmpty() ? "INVALID_ISSUE_DATE" : "AMBIGUOUS_DATE"));
			return null;
		}
		LocalDate day = days.iterator().next();
		if (day.isAfter(today)) {
			this.issues.add(new Issue("FUTURE_DATE"));
		}
		return day.toString();
	}

	private void lines(Extraction e) {
		for (int i = 0; i < e.lines().size(); i++) {
			Extraction.Line line = e.lines().get(i);
			String prefix = "lines[" + i + "].";
			required(line.quantity(), prefix + "quantity");
			required(line.unitPrice(), prefix + "unitPrice");
			required(line.amount(), prefix + "amount");
			if (present(line.quantity(), line.unitPrice(), line.amount())
					&& differs(cents(number(line.quantity()).multiply(number(line.unitPrice()))),
							number(line.amount()))) {
				this.issues.add(new Issue("LINE_AMOUNT_MISMATCH", prefix + "amount"));
			}
		}
	}

	/** Cada cuadre solo se ejecuta si tiene todos sus operandos (RF-78). */
	private void amounts(Extraction e) {
		if (!e.lines().isEmpty() && e.lines().stream().allMatch(line -> line.amount() != null)
				&& present(e.discountAmount(), e.subtotal())) {
			BigDecimal sum = e.lines()
				.stream()
				.map(line -> number(line.amount()))
				.reduce(BigDecimal.ZERO, BigDecimal::add);
			if (differs(sum.subtract(number(e.discountAmount())), number(e.subtotal()))) {
				this.issues.add(new Issue("SUBTOTAL_MISMATCH"));
			}
		}
		// IVA y total se juzgan sobre el subtotal impreso (D53, D61).
		if (present(e.subtotal(), e.taxRate(), e.taxAmount())
				&& differs(cents(number(e.subtotal()).multiply(number(e.taxRate())).movePointLeft(2)),
						number(e.taxAmount()))) {
			this.issues.add(new Issue("TAX_MISMATCH"));
		}
		if (present(e.subtotal(), e.taxAmount(), e.total())
				&& differs(number(e.subtotal()).add(number(e.taxAmount())), number(e.total()))) {
			this.issues.add(new Issue("TOTAL_MISMATCH"));
		}
	}

	private static boolean present(String... values) {
		for (String value : values) {
			if (value == null) {
				return false;
			}
		}
		return true;
	}

	private static BigDecimal number(String value) {
		return new BigDecimal(value);
	}

	private static BigDecimal cents(BigDecimal value) {
		return value.setScale(2, RoundingMode.HALF_UP);
	}

	private static boolean differs(BigDecimal expected, BigDecimal printed) {
		return expected.compareTo(printed) != 0;
	}

}
