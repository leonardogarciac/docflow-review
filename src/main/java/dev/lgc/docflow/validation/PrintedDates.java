package dev.lgc.docflow.validation;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Días existentes que admite el texto de una fecha, sin asumir locale (RF-23, RF-24, RF-79). */
final class PrintedDates {

	private static final Pattern ISO = Pattern.compile("(\\d{4})-(\\d{1,2})-(\\d{1,2})");

	private static final Pattern NUMERIC = Pattern.compile("(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{4})");

	private static final Pattern WRITTEN = Pattern.compile("(\\d{1,2}) de (\\p{L}+) de (\\d{4})");

	private static final List<String> MONTHS = List.of("enero", "febrero", "marzo", "abril", "mayo", "junio",
			"julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre");

	private PrintedDates() {
	}

	/**
	 * @param order {@code dd/mm/aaaa}, {@code mm/dd/aaaa} o {@code null} si el documento no lo
	 * declara
	 */
	static Set<LocalDate> readings(String printed, String order) {
		String text = printed.strip().toLowerCase(Locale.ROOT);
		var days = new LinkedHashSet<LocalDate>();
		var iso = ISO.matcher(text);
		var numeric = NUMERIC.matcher(text);
		var written = WRITTEN.matcher(text);
		if (iso.matches()) {
			add(days, number(iso.group(1)), number(iso.group(2)), number(iso.group(3)));
		}
		else if (written.matches()) {
			add(days, number(written.group(3)), MONTHS.indexOf(written.group(2)) + 1, number(written.group(1)));
		}
		else if (numeric.matches()) {
			int first = number(numeric.group(1));
			int second = number(numeric.group(2));
			int year = number(numeric.group(3));
			if (!"mm/dd/aaaa".equals(order)) {
				add(days, year, second, first);
			}
			if (!"dd/mm/aaaa".equals(order)) {
				add(days, year, first, second);
			}
		}
		return days;
	}

	private static int number(String digits) {
		return Integer.parseInt(digits);
	}

	private static void add(Set<LocalDate> days, int year, int month, int day) {
		try {
			days.add(LocalDate.of(year, month, day));
		}
		catch (DateTimeException e) {
			// Ese día no existe: no es una lectura posible.
		}
	}

}
