package dev.lgc.docflow.validation;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record Issue(String code, String field, String relatedDocumentId) {

	public Issue(String code) {
		this(code, null, null);
	}

	public Issue(String code, String field) {
		this(code, field, null);
	}

}
