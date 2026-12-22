package dev.lgc.docflow.extraction;

import java.util.Set;

/**
 * Lo que el extractor lee de un documento, antes de validar (DD-15).
 *
 * @param extraction campos leídos; {@code issueDate} va a {@code null}: lo fija la validación
 * @param printedDate texto de la fecha de emisión tal como está impresa, o {@code null}
 * @param dateOrder orden día/mes que declara el documento ({@code dd/mm/aaaa} o
 * {@code mm/dd/aaaa}), o {@code null} si no declara ninguno
 * @param illegibleFields campos que no pueden leerse
 * @param illegible si campos clave del documento no pueden leerse
 */
public record Reading(Extraction extraction, String printedDate, String dateOrder, Set<String> illegibleFields,
		boolean illegible) {
}
