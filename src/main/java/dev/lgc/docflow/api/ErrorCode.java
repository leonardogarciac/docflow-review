package dev.lgc.docflow.api;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/** Catálogo de la sección 5.3 de la especificación, limitado a lo que emite este incremento. */
enum ErrorCode {

	FILE_MISSING(HttpStatus.BAD_REQUEST, "La petición no incluye ningún fichero."),
	FILE_TYPE_NOT_ALLOWED(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
			"El tipo de fichero no está admitido: solo PDF, PNG o JPEG."),
	FILE_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "El fichero supera el tamaño máximo de 10 MB."),
	FILE_INVALID(HttpStatus.BAD_REQUEST, "El fichero está vacío."),
	INVALID_REQUEST(HttpStatus.BAD_REQUEST, "La petición está mal formada."),
	INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Se ha producido un error interno."),
	ROUTE_NOT_FOUND(HttpStatus.NOT_FOUND, "La ruta pedida no existe."),
	METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "El método no está admitido en esta ruta.");

	record Body(String code, String message) {
	}

	private final HttpStatus status;

	private final String message;

	ErrorCode(HttpStatus status, String message) {
		this.status = status;
		this.message = message;
	}

	ResponseEntity<Body> response() {
		return ResponseEntity.status(this.status).body(new Body(name(), this.message));
	}

}
