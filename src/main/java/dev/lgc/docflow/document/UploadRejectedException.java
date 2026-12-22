package dev.lgc.docflow.document;

/** Fichero que no crea documento (D7, D20, D24). */
public class UploadRejectedException extends RuntimeException {

	public enum Reason {
		EMPTY, TOO_LARGE, TYPE_NOT_ALLOWED
	}

	private final Reason reason;

	UploadRejectedException(Reason reason) {
		super(reason.name());
		this.reason = reason;
	}

	public Reason reason() {
		return this.reason;
	}

}
