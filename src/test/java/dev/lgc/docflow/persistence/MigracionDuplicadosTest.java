package dev.lgc.docflow.persistence;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import dev.lgc.docflow.support.Postgres;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** La migración rellena la clave de duplicado de los documentos guardados antes de ella. */
class MigracionDuplicadosTest {

	private static final String ESQUEMA = "migracion_duplicados";

	private static Connection conectar() throws SQLException {
		var db = Postgres.CONTAINER;
		var conexion = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
		conexion.setSchema(ESQUEMA);
		return conexion;
	}

	private static void migrar(String hasta) {
		var db = Postgres.CONTAINER;
		Flyway.configure()
			.dataSource(db.getJdbcUrl(), db.getUsername(), db.getPassword())
			.schemas(ESQUEMA)
			.target(hasta)
			.load()
			.migrate();
	}

	@AfterEach
	void borrarEsquema() throws SQLException {
		try (var conexion = conectar(); var sentencia = conexion.createStatement()) {
			sentencia.execute("DROP SCHEMA IF EXISTS " + ESQUEMA + " CASCADE");
		}
	}

	private static void documento(Connection conexion, int n, String extraction) throws SQLException {
		try (var insert = conexion.prepareStatement("""
				INSERT INTO document (id, received_at, status, version, content_hash, file_name, content_type,
				  size_bytes, attempts_started, attempts_failed, extraction)
				VALUES (gen_random_uuid(), now(), ?, 2, ?, ?, 'application/pdf', 1, 1, 0, CAST(? AS jsonb))""")) {
			insert.setString(1, extraction == null ? "ERROR_EXTRACCION" : "LISTO_PARA_REVISAR");
			insert.setBytes(2, new byte[] { (byte) n });
			insert.setString(3, n + ".pdf");
			insert.setString(4, extraction);
			insert.executeUpdate();
		}
	}

	@Test
	void rellenaLaClaveDeDuplicadoDesdeLaExtraccionGuardada() throws SQLException {
		migrar("1");
		try (var conexion = conectar()) {
			documento(conexion, 1,
					"{\"issuer\":{\"taxId\":\"b-28.401.560\"},\"invoiceNumber\":\"FA-1\",\"total\":\"193.36\"}");
			documento(conexion, 2, "{\"issuer\":{\"taxId\":null},\"invoiceNumber\":\"FA-2\",\"total\":null}");
			documento(conexion, 3, "{\"issuer\":{\"taxId\":\"-\"},\"invoiceNumber\":null,\"total\":\"-126.20\"}");
			documento(conexion, 4, null);
		}

		migrar("latest");

		try (var conexion = conectar();
				var filas = conexion.createStatement()
					.executeQuery("SELECT issuer_tax_id_norm, invoice_number, total::text FROM document "
							+ "ORDER BY arrival_seq")) {
			var claves = new ArrayList<List<String>>();
			while (filas.next()) {
				claves.add(java.util.Arrays.asList(filas.getString(1), filas.getString(2), filas.getString(3)));
			}
			assertThat(claves).containsExactly(java.util.Arrays.asList("B28401560", "FA-1", "193.36"),
					java.util.Arrays.asList(null, "FA-2", null), java.util.Arrays.asList(null, null, "-126.20"),
					java.util.Arrays.asList(null, null, null));
		}
	}

}
