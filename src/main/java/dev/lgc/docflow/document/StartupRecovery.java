package dev.lgc.docflow.document;

import java.util.LinkedHashMap;

import dev.lgc.docflow.persistence.DocumentRepository;

import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.stereotype.Component;

/**
 * Pasa a error lo que un reinicio dejó en curso (RF-71). Se ejecuta durante la inicialización del
 * contexto, antes de que el servidor web escuche (DD-13).
 */
@Component
class StartupRecovery implements SmartInitializingSingleton {

	private final DocumentRepository repository;

	StartupRecovery(DocumentRepository repository) {
		this.repository = repository;
	}

	@Override
	public void afterSingletonsInstantiated() {
		for (var pending : this.repository.findInProgress()) {
			var data = new LinkedHashMap<String, Object>();
			data.put("cause", "Extracción interrumpida por un reinicio.");
			if (pending.status() == DocumentStatus.EXTRAYENDO) {
				data.put("attempt", pending.attemptsStarted());
			}
			this.repository.apply(Transition.of(pending.id(), pending.status(), pending.version(),
					DocumentStatus.ERROR_EXTRACCION, "reinicio", data));
		}
	}

}
