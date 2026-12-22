package dev.lgc.docflow.api;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Errores que no pasan por los controladores (p. ej. de un filtro), con el mismo formato. */
@RestController
class FallbackErrorController implements ErrorController {

	@RequestMapping("/error")
	ResponseEntity<ErrorCode.Body> error(HttpServletRequest request) {
		Object status = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
		ErrorCode code = switch (status) {
			case null -> ErrorCode.ROUTE_NOT_FOUND;
			case Integer s when s == 404 -> ErrorCode.ROUTE_NOT_FOUND;
			case Integer s when s == 405 -> ErrorCode.METHOD_NOT_ALLOWED;
			case Integer s when s < 500 -> ErrorCode.INVALID_REQUEST;
			default -> ErrorCode.INTERNAL_ERROR;
		};
		return code.response();
	}

}
