package dev.lgc.docflow.document;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import dev.lgc.docflow.support.ApiTestBase;
import dev.lgc.docflow.support.Ficheros;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/** RF-73 (D26, DD-10, DD-19). */
class DuplicadosConcurrentesTest extends ApiTestBase {

	private static final int RETENCION = 73;

	@Autowired
	private DataSource dataSource;

	/**
	 * La primera se detiene al escribir su resultado, ya buscados los duplicados, con un disparador que
	 * espera un bloqueo del test. Se libera cuando la segunda también está esperando un bloqueo.
	 */
	@Test
	void deDosSubidasSimultaneasDeLaMismaFacturaSeMarcaLaSegundaEnConfirmarse() throws Exception {
		this.jdbc.sql("""
				CREATE FUNCTION fallo_provocado() RETURNS trigger LANGUAGE plpgsql AS $$
				BEGIN
				  IF NEW.to_status IN ('LISTO_PARA_REVISAR', 'NECESITA_REVISION') THEN
				    PERFORM pg_advisory_xact_lock(%d);
				  END IF;
				  RETURN NEW;
				END $$""".formatted(RETENCION)).update();
		this.jdbc.sql("CREATE TRIGGER fallo BEFORE INSERT ON audit_entry FOR EACH ROW EXECUTE FUNCTION fallo_provocado()")
			.update();

		var hilos = Executors.newFixedThreadPool(2);
		try (Connection retencion = this.dataSource.getConnection()) {
			ejecutar(retencion, "SELECT pg_advisory_lock(" + RETENCION + ")");
			try {
				var primera = hilos.submit(() -> subir(Ficheros.escenario("clean-21")));
				esperarBloqueos(1);
				var segunda = hilos.submit(() -> subir(Ficheros.escenario("duplicate-exact")));
				esperarBloqueos(2);
				ejecutar(retencion, "SELECT pg_advisory_unlock(" + RETENCION + ")");

				var a = primera.get(20, TimeUnit.SECONDS).cuerpo();
				var b = segunda.get(20, TimeUnit.SECONDS).cuerpo();
				assertThat(codigos(a.path("issues"))).isEmpty();
				assertThat(codigos(b.path("issues"))).containsExactly("DUPLICATE_OF");
				assertThat(b.path("issues").path(0).path("relatedDocumentId")).isEqualTo(a.path("id"));
				assertThat(documentos()).isEqualTo(2);
			}
			finally {
				ejecutar(retencion, "SELECT pg_advisory_unlock_all()");
			}
		}
		finally {
			hilos.shutdownNow();
		}
	}

	private static void ejecutar(Connection conexion, String sql) throws SQLException {
		try (Statement sentencia = conexion.createStatement()) {
			sentencia.execute(sql);
		}
	}

	private void esperarBloqueos(int cuantos) throws InterruptedException {
		long limite = System.nanoTime() + Duration.ofSeconds(10).toNanos();
		while (this.jdbc.sql("SELECT count(*) FROM pg_locks WHERE locktype = 'advisory' AND NOT granted")
			.query(Integer.class)
			.single() < cuantos) {
			assertThat(System.nanoTime()).as("esperando %d bloqueos", cuantos).isLessThan(limite);
			Thread.sleep(10);
		}
	}

}
