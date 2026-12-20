package dev.lgc.docflow;

import java.util.ArrayList;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class InvoiceController {

	@PostMapping("/invoices/check")
	InvoiceCheckResponse check(@RequestBody InvoiceCheckRequest request) {
		List<String> missing = new ArrayList<>();
		if (request.subtotal() == null) {
			missing.add("subtotal");
		}
		if (request.taxRate() == null) {
			missing.add("taxRate");
		}
		if (request.taxAmount() == null) {
			missing.add("taxAmount");
		}
		if (request.total() == null) {
			missing.add("total");
		}
		if (!missing.isEmpty()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Faltan campos obligatorios: " + String.join(", ", missing));
		}
		if (request.taxRate().signum() < 0) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "taxRate no puede ser negativo");
		}
		return InvoiceChecker.check(request);
	}

}
