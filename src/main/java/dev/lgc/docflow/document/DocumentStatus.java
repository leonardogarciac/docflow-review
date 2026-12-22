package dev.lgc.docflow.document;

public enum DocumentStatus {

	RECIBIDO, EXTRAYENDO, LISTO_PARA_REVISAR, NECESITA_REVISION, ERROR_EXTRACCION, APROBADO, RECHAZADO;

	public boolean inProgress() {
		return this == RECIBIDO || this == EXTRAYENDO;
	}

}
