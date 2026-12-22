package dev.lgc.docflow.extraction;

import java.util.Arrays;
import java.util.Optional;

/** Tipos admitidos, reconocidos por la firma inicial del contenido (D78). */
public enum FileType {

	PDF("application/pdf", '%', 'P', 'D', 'F', '-'),
	PNG("image/png", 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'),
	JPEG("image/jpeg", 0xFF, 0xD8, 0xFF);

	private final String contentType;

	private final byte[] signature;

	FileType(String contentType, int... signature) {
		this.contentType = contentType;
		this.signature = new byte[signature.length];
		for (int i = 0; i < signature.length; i++) {
			this.signature[i] = (byte) signature[i];
		}
	}

	public String contentType() {
		return this.contentType;
	}

	public static Optional<FileType> detect(byte[] content) {
		return Arrays.stream(values())
			.filter(type -> content.length >= type.signature.length && Arrays.equals(content, 0,
					type.signature.length, type.signature, 0, type.signature.length))
			.findFirst();
	}

}
