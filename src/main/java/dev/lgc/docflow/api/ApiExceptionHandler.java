package dev.lgc.docflow.api;

import dev.lgc.docflow.document.UploadRejectedException;
import org.apache.tomcat.util.http.fileupload.impl.FileSizeLimitExceededException;
import org.apache.tomcat.util.http.fileupload.impl.SizeLimitExceededException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** Todo error responde código estable y mensaje en español (RF-68, D58, D65). */
@RestControllerAdvice
class ApiExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

	@ExceptionHandler
	ResponseEntity<ErrorCode.Body> rejectedUpload(UploadRejectedException e) {
		return clientError(switch (e.reason()) {
			case EMPTY -> ErrorCode.FILE_INVALID;
			case TOO_LARGE -> ErrorCode.FILE_TOO_LARGE;
			case TYPE_NOT_ALLOWED -> ErrorCode.FILE_TYPE_NOT_ALLOWED;
		});
	}

	@ExceptionHandler
	ResponseEntity<ErrorCode.Body> missingFile(MissingFileException e) {
		return clientError(ErrorCode.FILE_MISSING);
	}

	/**
	 * Solo los límites de tamaño son FILE_TOO_LARGE; Spring también clasifica así otros límites
	 * del contenedor, como el de número de partes, por eso se mira la causa (DD-17).
	 */
	@ExceptionHandler
	ResponseEntity<ErrorCode.Body> multipart(MultipartException e) {
		for (Throwable cause = e; cause != null; cause = cause.getCause()) {
			if (cause instanceof FileSizeLimitExceededException || cause instanceof SizeLimitExceededException) {
				return clientError(ErrorCode.FILE_TOO_LARGE);
			}
		}
		return clientError(ErrorCode.INVALID_REQUEST);
	}

	@ExceptionHandler({ NoResourceFoundException.class, NoHandlerFoundException.class })
	ResponseEntity<ErrorCode.Body> routeNotFound(Exception e) {
		return clientError(ErrorCode.ROUTE_NOT_FOUND);
	}

	@ExceptionHandler
	ResponseEntity<ErrorCode.Body> methodNotAllowed(HttpRequestMethodNotSupportedException e) {
		return clientError(ErrorCode.METHOD_NOT_ALLOWED);
	}

	@ExceptionHandler
	ResponseEntity<ErrorCode.Body> other(Exception e) {
		if (e instanceof ErrorResponse response && response.getStatusCode().is4xxClientError()) {
			return clientError(ErrorCode.INVALID_REQUEST);
		}
		log.error("Fallo interno", e);
		return ErrorCode.INTERNAL_ERROR.response();
	}

	/** Los rechazos no se auditan: quedan en el registro de la aplicación (D20). */
	private static ResponseEntity<ErrorCode.Body> clientError(ErrorCode code) {
		log.warn("Error de cliente: {}", code);
		return code.response();
	}

}
