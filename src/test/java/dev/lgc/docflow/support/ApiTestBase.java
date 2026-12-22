package dev.lgc.docflow.support;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/** Tests contra el servidor real y PostgreSQL real, con el reloj fijado en la fecha de referencia (D47). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = "docflow.in-progress-wait=300ms")
@Import({ PostgresConfiguration.class, ApiTestBase.RelojFijo.class })
public abstract class ApiTestBase {

	protected static final JsonMapper JSON = JsonMapper.builder().build();

	private static final String LIMITE = "----docflow";

	private static final Instant REFERENCIA = Instant.parse("2026-12-20T12:00:00Z");

	/** El instante que ve la aplicación; vuelve a la referencia antes y después de cada test. */
	protected static volatile Instant ahora = REFERENCIA;

	@TestConfiguration(proxyBeanMethods = false)
	static class RelojFijo {

		@Bean
		@Primary
		Clock relojDePrueba() {
			return new Clock() {
				@Override
				public Instant instant() {
					return ahora;
				}

				@Override
				public ZoneId getZone() {
					return ZoneOffset.UTC;
				}

				@Override
				public Clock withZone(ZoneId zona) {
					return Clock.fixed(ahora, zona);
				}
			};
		}

	}

	@LocalServerPort
	protected int puerto;

	@Autowired
	protected JdbcClient jdbc;

	private final HttpClient http = HttpClient.newHttpClient();

	/** Cabecera Accept de las peticiones siguientes, o {@code null} para no enviarla. */
	protected String accept;

	public record Respuesta(int estado, JsonNode cuerpo) {
	}

	@BeforeEach
	@AfterEach
	void limpiar() {
		ahora = REFERENCIA;
		this.jdbc.sql("DROP FUNCTION IF EXISTS fallo_provocado() CASCADE").update();
		this.jdbc.sql("DROP SEQUENCE IF EXISTS fallos_provocados").update();
		if (this.jdbc.sql("SELECT to_regclass('document') IS NOT NULL").query(Boolean.class).single()) {
			this.jdbc.sql("TRUNCATE document CASCADE").update();
		}
	}

	/** Parte multipart; {@code nombre} nulo omite {@code filename}. */
	public record Parte(String campo, String nombre, String tipo, byte[] contenido) {
	}

	protected static byte[] multipart(Parte... partes) {
		var out = new ByteArrayOutputStream();
		try {
			for (Parte parte : partes) {
				var cabecera = new StringBuilder("--" + LIMITE + "\r\nContent-Disposition: form-data; name=\""
						+ parte.campo() + "\"");
				if (parte.nombre() != null) {
					cabecera.append("; filename=\"").append(parte.nombre()).append('"');
				}
				cabecera.append("\r\nContent-Type: ").append(parte.tipo()).append("\r\n\r\n");
				out.write(cabecera.toString().getBytes(StandardCharsets.UTF_8));
				out.write(parte.contenido());
				out.write("\r\n".getBytes(StandardCharsets.UTF_8));
			}
			out.write(("--" + LIMITE + "--\r\n").getBytes(StandardCharsets.UTF_8));
		}
		catch (IOException e) {
			throw new AssertionError(e);
		}
		return out.toByteArray();
	}

	protected Respuesta subir(byte[] contenido) {
		return subir("factura.pdf", "application/pdf", contenido);
	}

	protected Respuesta subir(String nombre, String tipo, byte[] contenido) {
		return subirCuerpo(multipart(new Parte("file", nombre, tipo, contenido)));
	}

	protected Respuesta subirCuerpo(byte[] cuerpo) {
		return enviar("POST", "/documents", "multipart/form-data; boundary=" + LIMITE, cuerpo);
	}

	protected Respuesta enviar(String metodo, String ruta, String tipo, byte[] cuerpo) {
		var peticion = HttpRequest.newBuilder(URI.create("http://localhost:" + this.puerto + ruta))
			.method(metodo, cuerpo == null ? HttpRequest.BodyPublishers.noBody()
					: HttpRequest.BodyPublishers.ofByteArray(cuerpo));
		if (tipo != null) {
			peticion.header("Content-Type", tipo);
		}
		if (this.accept != null) {
			peticion.header("Accept", this.accept);
		}
		try {
			var respuesta = this.http.send(peticion.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
			assertThat(respuesta.headers().firstValue("Content-Type").orElse("")).startsWith("application/json");
			return new Respuesta(respuesta.statusCode(), JSON.readTree(respuesta.body()));
		}
		catch (IOException | InterruptedException e) {
			throw new AssertionError("La petición no obtuvo respuesta", e);
		}
	}

	private static final Map<String, String> MENSAJES = Map.of(
			"FILE_MISSING", "La petición no incluye ningún fichero.",
			"FILE_TYPE_NOT_ALLOWED", "El tipo de fichero no está admitido: solo PDF, PNG o JPEG.",
			"FILE_TOO_LARGE", "El fichero supera el tamaño máximo de 10 MB.",
			"FILE_INVALID", "El fichero está vacío.",
			"INVALID_REQUEST", "La petición está mal formada.",
			"INTERNAL_ERROR", "Se ha producido un error interno.",
			"ROUTE_NOT_FOUND", "La ruta pedida no existe.",
			"METHOD_NOT_ALLOWED", "El método no está admitido en esta ruta.");

	/** RF-68 y D58: código estable y mensaje en español. */
	protected static void esError(Respuesta respuesta, int estado, String codigo) {
		assertThat(respuesta.estado()).isEqualTo(estado);
		assertThat(respuesta.cuerpo().path("code").asString()).isEqualTo(codigo);
		assertThat(respuesta.cuerpo().path("message").asString()).isEqualTo(MENSAJES.get(codigo));
	}

	protected long documentos() {
		return this.jdbc.sql("SELECT count(*) FROM document").query(Long.class).single();
	}

	protected static List<String> codigos(JsonNode problemas) {
		var codigos = new ArrayList<String>();
		problemas.forEach(p -> codigos.add(p.path("code").asString()
				+ (p.has("field") ? " " + p.path("field").asString() : "")));
		return codigos;
	}

	protected static List<String> destinos(JsonNode documento) {
		var destinos = new ArrayList<String>();
		documento.path("history").forEach(h -> destinos.add(h.path("to").asString()));
		return destinos;
	}

	protected static byte[] sha256(byte[] contenido) {
		try {
			return MessageDigest.getInstance("SHA-256").digest(contenido);
		}
		catch (NoSuchAlgorithmException e) {
			throw new AssertionError(e);
		}
	}

	/** Hace fallar la inserción en auditoría de las transiciones hacia esos estados, las primeras {@code veces}. */
	protected void provocarFalloDeAuditoria(int veces, String... destinos) {
		this.jdbc.sql("CREATE SEQUENCE fallos_provocados").update();
		this.jdbc.sql("""
				CREATE FUNCTION fallo_provocado() RETURNS trigger LANGUAGE plpgsql AS $$
				BEGIN
				  IF NEW.to_status IN ('%s') AND nextval('fallos_provocados') <= %d THEN
				    RAISE EXCEPTION 'fallo provocado por el test';
				  END IF;
				  RETURN NEW;
				END $$""".formatted(String.join("','", destinos), veces)).update();
		this.jdbc.sql("CREATE TRIGGER fallo BEFORE INSERT ON audit_entry FOR EACH ROW EXECUTE FUNCTION fallo_provocado()")
			.update();
	}

}
