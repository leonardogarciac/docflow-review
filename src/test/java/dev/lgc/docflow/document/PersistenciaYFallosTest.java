package dev.lgc.docflow.document;

import java.util.List;
import java.util.UUID;

import dev.lgc.docflow.DocflowApplication;
import dev.lgc.docflow.support.ApiTestBase;
import dev.lgc.docflow.support.Ficheros;
import dev.lgc.docflow.support.Postgres;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Persistencia, fallos internos y reinicios contra PostgreSQL real. */
class PersistenciaYFallosTest extends ApiTestBase {

	/** Otra instancia sobre la misma base de datos, como tras un reinicio. */
	private static ConfigurableApplicationContext arrancar() {
		var db = Postgres.CONTAINER;
		return new SpringApplicationBuilder(DocflowApplication.class).run("--server.port=0",
				"--spring.datasource.url=" + db.getJdbcUrl(), "--spring.datasource.username=" + db.getUsername(),
				"--spring.datasource.password=" + db.getPassword());
	}

	private static void reiniciar() {
		arrancar().close();
	}

	private String columna(String nombre) {
		return this.jdbc.sql("SELECT " + nombre + "::text FROM document")
			.query((rs, n) -> "" + rs.getString(1))
			.single();
	}

	/** Un dato de la última entrada de auditoría, o {@code null} si no lo lleva. */
	private String dato(String clave) {
		return this.jdbc.sql("SELECT data ->> ? FROM audit_entry ORDER BY seq DESC LIMIT 1")
			.param(clave)
			.query((rs, n) -> java.util.Optional.ofNullable(rs.getString(1)))
			.single()
			.orElse(null);
	}

	private void comprobarPasoAErrorSinContarIntento(String desde, String evento) {
		assertThat(columna("status")).isEqualTo("ERROR_EXTRACCION");
		assertThat(columna("attempts_failed")).isEqualTo("0");
		var ultima = this.jdbc
			.sql("SELECT from_status, to_status, actor, event FROM audit_entry ORDER BY seq DESC LIMIT 1")
			.query()
			.singleRow();
		assertThat(ultima.values()).containsExactly(desde, "ERROR_EXTRACCION", "SISTEMA", evento);
	}

	/** RF-64, RF-80 (D71): falla el registro del resultado (T3). */
	@Test
	void siFallaElRegistroDelResultadoElDocumentoQuedaEnErrorReintentable() {
		provocarFalloDeAuditoria(1, "LISTO_PARA_REVISAR");

		var respuesta = subir(Ficheros.pdf("fallo en T3"));

		esError(respuesta, 500, "INTERNAL_ERROR");
		comprobarPasoAErrorSinContarIntento("EXTRAYENDO", "fallo interno");
		assertThat(dato("attempt")).isEqualTo("1");
		assertThat(dato("cause")).isNotBlank();
		assertThat(columna("extraction")).isEqualTo("null");
		assertThat(this.jdbc.sql("SELECT count(*) FROM document_issue").query(Long.class).single()).isZero();
	}

	/** RF-64, RF-80: falla el paso a EXTRAYENDO (T2). */
	@Test
	void siFallaElPasoAExtrayendoElDocumentoQuedaEnErrorReintentable() {
		provocarFalloDeAuditoria(1, "EXTRAYENDO");

		esError(subir(Ficheros.pdf("fallo en T2")), 500, "INTERNAL_ERROR");

		comprobarPasoAErrorSinContarIntento("RECIBIDO", "fallo interno");
		assertThat(dato("attempt")).isNull();
	}

	/** RF-06, RF-68, RF-71, RF-80 (D75): fallo doble. */
	@Test
	void siTampocoPuedeRegistrarElPasoNuncaLoMuestraEnCursoYLoRecuperaAlArrancar() {
		byte[] contenido = Ficheros.pdf("fallo doble");
		provocarFalloDeAuditoria(Integer.MAX_VALUE, "LISTO_PARA_REVISAR", "ERROR_EXTRACCION");

		esError(subir(contenido), 500, "INTERNAL_ERROR");
		assertThat(columna("status")).isEqualTo("EXTRAYENDO");
		esError(subir(contenido), 500, "INTERNAL_ERROR");

		limpiarDisparador();
		reiniciar();

		comprobarPasoAErrorSinContarIntento("EXTRAYENDO", "reinicio");
		var repeticion = subir(contenido);
		assertThat(repeticion.estado()).isEqualTo(200);
		assertThat(repeticion.cuerpo().path("status").asString()).isEqualTo("ERROR_EXTRACCION");
	}

	private void limpiarDisparador() {
		this.jdbc.sql("DROP FUNCTION fallo_provocado() CASCADE").update();
	}

	/** RF-71 (D38, D42, D46). */
	@ParameterizedTest
	@ValueSource(strings = { "RECIBIDO", "EXTRAYENDO" })
	void alArrancarLosDocumentosEnCursoPasanAError(String estado) {
		this.jdbc.sql("""
				INSERT INTO document (id, received_at, status, version, content_hash, file_name, content_type,
				  size_bytes, attempts_started, attempts_failed)
				VALUES (?, now(), ?, 0, ?, 'a.pdf', 'application/pdf', 1, ?, 0)""")
			.params(List.of(UUID.randomUUID(), estado, sha256(estado.getBytes()), estado.equals("EXTRAYENDO") ? 1 : 0))
			.update();

		reiniciar();

		comprobarPasoAErrorSinContarIntento(estado, "reinicio");
		assertThat(dato("cause")).isNotBlank();
		assertThat(dato("attempt")).isEqualTo(estado.equals("EXTRAYENDO") ? "1" : null);
	}

	/** DD-12: la auditoría es de solo inserción; borrar el documento no se la puede llevar. */
	@Test
	void unDocumentoConAuditoriaNoSePuedeBorrar() {
		subir(Ficheros.pdf("con auditoría"));

		assertThatThrownBy(() -> this.jdbc.sql("DELETE FROM document").update())
			.isInstanceOf(DataIntegrityViolationException.class);
		assertThat(documentos()).isOne();
	}

	/** RF-65, RF-66, RF-67. */
	@Test
	void trasUnReinicioSeConservaTodoYElMismoFicheroNoSeDuplica() {
		byte[] contenido = Ficheros.escenario("total-mismatch");
		var primera = subir(contenido).cuerpo();

		Respuesta repeticion;
		int original = this.puerto;
		try (var nueva = arrancar()) {
			// La repetición la atiende la instancia nueva, que no tiene nada en memoria.
			this.puerto = nueva.getEnvironment().getRequiredProperty("local.server.port", Integer.class);
			repeticion = subir(contenido);
		}
		finally {
			this.puerto = original;
		}

		assertThat(repeticion.estado()).isEqualTo(200);
		for (String campo : List.of("id", "status", "file", "receivedAt", "extraction", "issues", "history")) {
			assertThat(repeticion.cuerpo().path(campo)).as(campo).isEqualTo(primera.path(campo));
		}
		assertThat(this.jdbc.sql("SELECT content FROM document_file").query(byte[].class).single())
			.isEqualTo(contenido);
		assertThat(documentos()).isOne();
	}

}
