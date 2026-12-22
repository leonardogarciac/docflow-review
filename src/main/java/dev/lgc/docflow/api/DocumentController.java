package dev.lgc.docflow.api;

import java.io.IOException;
import java.io.InputStream;

import dev.lgc.docflow.document.UploadService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.Part;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class DocumentController {

	private final UploadService uploads;

	DocumentController(UploadService uploads) {
		this.uploads = uploads;
	}

	/**
	 * O-1. Se lee la parte del contenedor y no un {@code MultipartFile}, porque una parte
	 * {@code file} sin nombre de fichero también es válida (DD-5).
	 */
	@PostMapping("/documents")
	ResponseEntity<DocumentResponse> upload(HttpServletRequest request) throws IOException, ServletException {
		String type = request.getContentType();
		if (type == null || !type.regionMatches(true, 0, MediaType.MULTIPART_FORM_DATA_VALUE, 0,
				MediaType.MULTIPART_FORM_DATA_VALUE.length())) {
			throw new MissingFileException();
		}
		Part part = request.getPart("file");
		if (part == null) {
			throw new MissingFileException();
		}
		byte[] content;
		try (InputStream in = part.getInputStream()) {
			content = in.readAllBytes();
		}
		var upload = this.uploads.upload(part.getSubmittedFileName(), content);
		return ResponseEntity.status(upload.alreadyExisted() ? HttpStatus.OK : HttpStatus.CREATED)
			.body(DocumentResponse.of(upload.document(), upload.alreadyExisted()));
	}

}
