package dev.lgc.docflow.document;

import java.math.BigDecimal;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import dev.lgc.docflow.extraction.Extraction;
import dev.lgc.docflow.extraction.ExtractionResult;
import dev.lgc.docflow.extraction.Extractor;
import dev.lgc.docflow.extraction.FileType;
import dev.lgc.docflow.persistence.DocumentRepository;
import dev.lgc.docflow.validation.Duplicates;
import dev.lgc.docflow.validation.Issue;
import dev.lgc.docflow.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Subida y extracción síncronas en tres transacciones (DD-8). */
@Service
public class UploadService {

	/** 10 MB (D66). */
	public static final int MAX_FILE_SIZE = 10_485_760;

	private static final Logger log = LoggerFactory.getLogger(UploadService.class);

	public record Upload(Document document, boolean alreadyExisted) {
	}

	private final DocumentRepository repository;

	private final Extractor extractor;

	private final Clock clock;

	private final ZoneId timeZone;

	private final Duration inProgressWait;

	UploadService(DocumentRepository repository, Extractor extractor, Clock clock,
			@Value("${docflow.time-zone:Europe/Madrid}") ZoneId timeZone,
			@Value("${docflow.in-progress-wait:5s}") Duration inProgressWait) {
		this.repository = repository;
		this.extractor = extractor;
		this.clock = clock;
		this.timeZone = timeZone;
		this.inProgressWait = inProgressWait;
	}

	public Upload upload(String fileName, byte[] content) {
		FileType type = check(content);
		byte[] hash = sha256(content);
		// PostgreSQL no admite el carácter nulo en un texto (DD-5).
		var file = new Document.FileData(fileName == null ? "" : fileName.replace('\0', '\uFFFD'),
				type.contentType(), content.length);
		Optional<UUID> created = this.repository.create(hash, file, content);
		UUID id = created.orElseGet(() -> this.repository.findIdByHash(hash));
		if (created.isPresent()) {
			process(id, content);
		}
		return new Upload(settled(id), created.isEmpty());
	}

	/** Por este orden, respondiendo solo con el primer incumplimiento (D72). */
	private static FileType check(byte[] content) {
		if (content.length == 0) {
			throw new UploadRejectedException(UploadRejectedException.Reason.EMPTY);
		}
		if (content.length > MAX_FILE_SIZE) {
			throw new UploadRejectedException(UploadRejectedException.Reason.TOO_LARGE);
		}
		return FileType.detect(content)
			.orElseThrow(() -> new UploadRejectedException(UploadRejectedException.Reason.TYPE_NOT_ALLOWED));
	}

	/** T2, extracción fuera de transacción y T3, sobre un documento recién creado. */
	private void process(UUID id, byte[] content) {
		DocumentStatus status = DocumentStatus.RECIBIDO;
		int version = 0;
		int attempt = 1;
		boolean done = false;
		try {
			boolean started = this.repository.apply(new Transition(id, status, version, DocumentStatus.EXTRAYENDO,
					Actor.SISTEMA, "inicio de extracción", Map.of("attempt", attempt), 1, 0, null, List.of()));
			if (started) {
				status = DocumentStatus.EXTRAYENDO;
				version++;
				record(id, version, attempt, extract(content, attempt));
			}
			done = true;
		}
		finally {
			// Fallo interno sin reinicio (D71): T-14 o T-15, sin contar intento.
			if (!done) {
				recordInternalFailure(id, status, version, attempt);
			}
		}
	}

	/** Una excepción inesperada del extractor es un fallo total (D77). */
	private ExtractionResult extract(byte[] content, int attempt) {
		try {
			return this.extractor.extract(content, attempt);
		}
		catch (RuntimeException e) {
			log.error("Excepción inesperada del extractor", e);
			return new ExtractionResult.Failure("Excepción inesperada del extractor.");
		}
	}

	/** T3: el resultado del intento, con los duplicados de negocio entre sus problemas (DD-10). */
	private void record(UUID id, int version, int attempt, ExtractionResult result) {
		switch (result) {
			case ExtractionResult.Failure failure -> this.repository.apply(new Transition(id,
					DocumentStatus.EXTRAYENDO, version, DocumentStatus.ERROR_EXTRACCION, Actor.SISTEMA,
					"fallo de extracción", Map.of("cause", failure.cause(), "attempt", attempt), 0, 1, null,
					List.of()));
			case ExtractionResult.Success success -> {
				var validated = Validator.validate(success.reading(),
						LocalDate.ofInstant(this.clock.instant(), this.timeZone));
				Extraction extraction = validated.extraction();
				var key = Duplicates.key(extraction);
				if (key.isEmpty()) {
					this.repository.apply(extracted(id, version, extraction, validated.issues()));
					return;
				}
				BigDecimal total = extraction.total() == null ? null : new BigDecimal(extraction.total());
				this.repository.applyCheckingDuplicates(id, key.get(), candidates -> {
					var issues = new ArrayList<>(validated.issues());
					issues.addAll(Duplicates.issues(total, candidates));
					return extracted(id, version, extraction, List.copyOf(issues));
				});
			}
		}
	}

	private static Transition extracted(UUID id, int version, Extraction extraction, List<Issue> issues) {
		boolean clean = issues.isEmpty();
		return new Transition(id, DocumentStatus.EXTRAYENDO, version,
				clean ? DocumentStatus.LISTO_PARA_REVISAR : DocumentStatus.NECESITA_REVISION, Actor.SISTEMA,
				clean ? "extracción sin problemas" : "extracción con problemas", Map.of("issues", issues), 0, 0,
				extraction, issues);
	}

	private void recordInternalFailure(UUID id, DocumentStatus status, int version, int attempt) {
		var data = new LinkedHashMap<String, Object>();
		data.put("cause", "Fallo interno durante la extracción.");
		// Solo hay intento iniciado si se llegó a EXTRAYENDO (T-14 sí, T-15 no).
		if (status == DocumentStatus.EXTRAYENDO) {
			data.put("attempt", attempt);
		}
		try {
			this.repository.apply(Transition.of(id, status, version, DocumentStatus.ERROR_EXTRACCION,
					"fallo interno", data));
		}
		catch (RuntimeException e) {
			log.error("No se pudo pasar el documento {} a ERROR_EXTRACCION; lo hará el siguiente arranque", id, e);
		}
	}

	/** Los estados en curso no se muestran: se relee hasta que salga de ellos (DD-9, D75). */
	private Document settled(UUID id) {
		long deadline = System.nanoTime() + this.inProgressWait.toNanos();
		while (true) {
			Document document = this.repository.find(id);
			if (!document.status().inProgress()) {
				return document;
			}
			if (System.nanoTime() >= deadline) {
				throw new IllegalStateException("El documento " + id + " sigue en curso");
			}
			try {
				Thread.sleep(10);
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				throw new IllegalStateException(e);
			}
		}
	}

	private static byte[] sha256(byte[] content) {
		try {
			return MessageDigest.getInstance("SHA-256").digest(content);
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

}
