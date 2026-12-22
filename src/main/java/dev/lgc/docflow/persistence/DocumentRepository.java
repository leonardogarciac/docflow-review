package dev.lgc.docflow.persistence;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import dev.lgc.docflow.document.Actor;
import dev.lgc.docflow.document.Document;
import dev.lgc.docflow.document.DocumentStatus;
import dev.lgc.docflow.document.Transition;
import dev.lgc.docflow.extraction.Extraction;
import dev.lgc.docflow.validation.Duplicates;
import dev.lgc.docflow.validation.Issue;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** SQL y transacciones. Todo cambio de estado se escribe junto a su auditoría (DD-12). */
@Repository
public class DocumentRepository {

	private static final TypeReference<Map<String, Object>> DATA = new TypeReference<>() {
	};

	/** Documento en curso, para la recuperación al arrancar. */
	public record Pending(UUID id, DocumentStatus status, int version, int attemptsStarted) {
	}

	private final JdbcClient jdbc;

	private final JsonMapper json;

	private final Clock clock;

	private final TransactionTemplate write;

	private final TransactionTemplate snapshot;

	DocumentRepository(JdbcClient jdbc, JsonMapper json, Clock clock, PlatformTransactionManager transactions) {
		this.jdbc = jdbc;
		this.json = json;
		this.clock = clock;
		this.write = new TransactionTemplate(transactions);
		this.snapshot = new TransactionTemplate(transactions);
		this.snapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
		this.snapshot.setReadOnly(true);
	}

	/**
	 * T1: documento en RECIBIDO, fichero y auditoría.
	 * @return vacío si ya hay un documento con ese contenido; entonces no se escribe nada (DD-6)
	 */
	public Optional<UUID> create(byte[] contentHash, Document.FileData file, byte[] content) {
		return this.write.execute(tx -> {
			UUID id = UUID.randomUUID();
			OffsetDateTime now = now();
			int inserted = this.jdbc.sql("""
					INSERT INTO document (id, received_at, status, version, content_hash, file_name, content_type,
					  size_bytes, attempts_started, attempts_failed)
					VALUES (?, ?, 'RECIBIDO', 0, ?, ?, ?, ?, 0, 0)
					ON CONFLICT (content_hash) DO NOTHING""")
				.params(id, now, contentHash, file.name(), file.contentType(), file.sizeBytes())
				.update();
			if (inserted == 0) {
				return Optional.empty();
			}
			this.jdbc.sql("INSERT INTO document_file (document_id, content) VALUES (?, ?)")
				.params(id, content)
				.update();
			audit(id, now, Actor.CLIENTE, "recepción", null, DocumentStatus.RECIBIDO, Map.of("file", file));
			return Optional.of(id);
		});
	}

	public UUID findIdByHash(byte[] contentHash) {
		return this.jdbc.sql("SELECT id FROM document WHERE content_hash = ?")
			.param(contentHash)
			.query(UUID.class)
			.single();
	}

	/**
	 * T3 de una extracción con clave de duplicado (DD-10): busca los coincidentes y escribe el resultado en
	 * una misma transacción, serializada por emisor y número hasta que se confirma (RF-73).
	 *
	 * @param outcome la transición a partir de los coincidentes, del más antiguo al más reciente
	 * @return como {@link #apply}
	 */
	public boolean applyCheckingDuplicates(UUID id, Duplicates.Key key,
			Function<List<Duplicates.Candidate>, Transition> outcome) {
		return this.write.execute(tx -> {
			// El NIF normalizado no lleva «|», así que la clave no es ambigua.
			this.jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))")
				.param(key.issuerTaxId() + "|" + key.invoiceNumber())
				.query((rs, n) -> n)
				.single();
			// READ COMMITTED: esta consulta ve lo confirmado mientras se esperaba el bloqueo.
			List<Duplicates.Candidate> candidates = this.jdbc.sql("""
					SELECT id, total FROM document
					WHERE issuer_tax_id_norm = ? AND invoice_number = ? AND id <> ?
					  AND status IN ('LISTO_PARA_REVISAR', 'NECESITA_REVISION', 'APROBADO')
					ORDER BY received_at, arrival_seq""")
				.params(key.issuerTaxId(), key.invoiceNumber(), id)
				.query((rs, n) -> new Duplicates.Candidate(rs.getString("id"), rs.getBigDecimal("total")))
				.list();
			return apply(outcome.apply(candidates));
		});
	}

	/** @return {@code false} si el estado o la versión ya no son los de partida; no escribe nada */
	public boolean apply(Transition t) {
		Extraction e = t.extraction();
		String issuerTaxId = e == null ? null : Duplicates.normalizeTaxId(e.issuer().taxId());
		String invoiceNumber = e == null ? null : e.invoiceNumber();
		BigDecimal total = e == null || e.total() == null ? null : new BigDecimal(e.total());
		return this.write.execute(tx -> {
			int updated = this.jdbc.sql("""
					UPDATE document SET status = ?, version = version + 1,
					  attempts_started = attempts_started + ?, attempts_failed = attempts_failed + ?,
					  extraction = CAST(? AS jsonb), issuer_tax_id_norm = ?, invoice_number = ?, total = ?
					WHERE id = ? AND status = ? AND version = ?""")
				.params(t.to().name(), t.attemptsStarted(), t.attemptsFailed(),
						e == null ? null : this.json.writeValueAsString(e), issuerTaxId, invoiceNumber, total,
						t.documentId(), t.from().name(), t.expectedVersion())
				.update();
			if (updated == 0) {
				return false;
			}
			this.jdbc.sql("DELETE FROM document_issue WHERE document_id = ?").param(t.documentId()).update();
			for (int i = 0; i < t.issues().size(); i++) {
				Issue issue = t.issues().get(i);
				this.jdbc.sql("""
						INSERT INTO document_issue (document_id, position, code, field, related_document_id)
						VALUES (?, ?, ?, ?, CAST(? AS uuid))""")
					.params(t.documentId(), i, issue.code(), issue.field(), issue.relatedDocumentId())
					.update();
			}
			// El instante se toma con la fila ya bloqueada por el UPDATE.
			audit(t.documentId(), now(), t.actor(), t.event(), t.from(), t.to(), t.data());
			return true;
		});
	}

	public List<Pending> findInProgress() {
		return this.jdbc.sql("""
				SELECT id, status, version, attempts_started FROM document
				WHERE status IN ('RECIBIDO', 'EXTRAYENDO') ORDER BY arrival_seq""")
			.query((rs, n) -> new Pending(rs.getObject("id", UUID.class),
					DocumentStatus.valueOf(rs.getString("status")), rs.getInt("version"),
					rs.getInt("attempts_started")))
			.list();
	}

	/** Estado, problemas e historial leídos de una misma instantánea (DD-17). */
	public Document find(UUID id) {
		return this.snapshot.execute(tx -> {
			List<Issue> issues = this.jdbc.sql("""
					SELECT code, field, related_document_id FROM document_issue
					WHERE document_id = ? ORDER BY position""")
				.param(id)
				.query((rs, n) -> new Issue(rs.getString("code"), rs.getString("field"),
						rs.getString("related_document_id")))
				.list();
			List<Document.HistoryEntry> history = this.jdbc
				.sql("SELECT * FROM audit_entry WHERE document_id = ? ORDER BY at, seq")
				.param(id)
				.query((rs, n) -> new Document.HistoryEntry(rs.getString("type"), status(rs, "from_status"),
						status(rs, "to_status"), rs.getObject("at", OffsetDateTime.class).toInstant(),
						rs.getString("event"), Actor.valueOf(rs.getString("actor")),
						this.json.readValue(rs.getString("data"), DATA)))
				.list();
			return this.jdbc.sql("SELECT * FROM document WHERE id = ?")
				.param(id)
				.query((rs, n) -> {
					String extraction = rs.getString("extraction");
					return new Document(id, DocumentStatus.valueOf(rs.getString("status")),
							new Document.FileData(rs.getString("file_name"), rs.getString("content_type"),
									rs.getLong("size_bytes")),
							rs.getObject("received_at", OffsetDateTime.class).toInstant(),
							extraction == null ? null : this.json.readValue(extraction, Extraction.class), issues,
							history);
				})
				.single();
		});
	}

	private void audit(UUID id, OffsetDateTime at, Actor actor, String event, DocumentStatus from, DocumentStatus to,
			Map<String, ?> data) {
		this.jdbc.sql("""
				INSERT INTO audit_entry (document_id, type, at, actor, event, from_status, to_status, data)
				VALUES (?, 'TRANSITION', ?, ?, ?, ?, ?, CAST(? AS jsonb))""")
			.params(id, at, actor.name(), event, from == null ? null : from.name(), to.name(),
					this.json.writeValueAsString(data))
			.update();
	}

	private OffsetDateTime now() {
		return this.clock.instant().truncatedTo(ChronoUnit.MICROS).atOffset(ZoneOffset.UTC);
	}

	private static DocumentStatus status(ResultSet rs, String column) throws SQLException {
		String value = rs.getString(column);
		return value == null ? null : DocumentStatus.valueOf(value);
	}

}
