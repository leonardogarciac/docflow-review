package dev.lgc.docflow.api;

import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import dev.lgc.docflow.support.ApiTestBase;
import dev.lgc.docflow.support.Ficheros;
import dev.lgc.docflow.support.Postgres;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import static org.assertj.core.api.Assertions.assertThat;

/** Contrato de O-1 (subida). */
@ExtendWith(OutputCaptureExtension.class)
class SubidaApiTest extends ApiTestBase {

	private static final int MAXIMO = 10_485_760;

	/** RF-01, RF-08, RF-09, RF-35, RF-59, RF-60. */
	@Test
	void unPdfValidoSeCreaExtraeYValidaAntesDeResponder() {
		byte[] contenido = Ficheros.escenario("clean-21");

		var respuesta = subir("clean-21.pdf", "application/pdf", contenido);

		assertThat(respuesta.estado()).isEqualTo(201);
		var doc = respuesta.cuerpo();
		assertThat(doc.path("alreadyExisted").asBoolean(true)).isFalse();
		assertThat(doc.path("id").asString()).isNotBlank();
		assertThat(doc.path("status").asString()).isEqualTo("LISTO_PARA_REVISAR");
		assertThat(doc.path("receivedAt").asString()).isEqualTo("2026-12-20T12:00:00Z");
		assertThat(doc.path("file").path("name").asString()).isEqualTo("clean-21.pdf");
		assertThat(doc.path("file").path("contentType").asString()).isEqualTo("application/pdf");
		assertThat(doc.path("file").path("sizeBytes").asInt()).isEqualTo(contenido.length);
		assertThat(doc.path("decision").isNull()).isTrue();
		assertThat(destinos(doc)).containsExactly("RECIBIDO", "EXTRAYENDO", "LISTO_PARA_REVISAR");
		var historial = doc.path("history");
		assertThat(historial.path(0).path("actor").asString()).isEqualTo("CLIENTE");
		assertThat(historial.path(0).path("from").isNull()).isTrue();
		assertThat(historial.path(0).path("file").path("name").asString()).isEqualTo("clean-21.pdf");
		assertThat(historial.path(1).path("actor").asString()).isEqualTo("SISTEMA");
		assertThat(historial.path(1).path("from").asString()).isEqualTo("RECIBIDO");
		assertThat(historial.path(1).path("attempt").asInt()).isEqualTo(1);
		assertThat(historial.path(2).path("issues").isArray()).isTrue();
		assertThat(historial.path(2).path("issues")).isEmpty();
		historial.forEach(h -> {
			assertThat(h.path("type").asString()).isEqualTo("TRANSITION");
			assertThat(h.path("event").asString()).isNotBlank();
			assertThat(h.path("at").asString()).isNotBlank();
		});
	}

	/** RF-01, RF-75 (D10, D78). */
	@Test
	void pngYJpegSeAceptanPorSuFirma() {
		var png = subir("a.bin", "application/octet-stream", Ficheros.imagen("png"));
		assertThat(png.estado()).isEqualTo(201);
		assertThat(png.cuerpo().path("file").path("contentType").asString()).isEqualTo("image/png");

		var jpeg = subir("b.pdf", "application/pdf", Ficheros.imagen("jpeg"));
		assertThat(jpeg.estado()).isEqualTo(201);
		assertThat(jpeg.cuerpo().path("file").path("contentType").asString()).isEqualTo("image/jpeg");
	}

	/** RF-02 (D20, D78). */
	@Test
	void elTipoLoDecideElContenidoYElRechazoSoloQuedaEnElRegistro(CapturedOutput registro) {
		var rechazo = subir("x.pdf", "application/pdf", "esto es texto".getBytes(StandardCharsets.UTF_8));

		esError(rechazo, 415, "FILE_TYPE_NOT_ALLOWED");
		assertThat(documentos()).isZero();
		assertThat(registro.getOut()).contains("FILE_TYPE_NOT_ALLOWED");
		assertThat(subir("factura.txt", "text/plain", Ficheros.pdf("otro nombre")).estado()).isEqualTo(201);
	}

	/** RF-03 (D23, D66, D72) y DD-17. */
	@Test
	void elLimiteSon10485760Bytes(CapturedOutput registro) {
		esError(subir(Ficheros.pdfDe(MAXIMO + 1, "grande")), 413, "FILE_TOO_LARGE");
		esError(subir(Ficheros.pdfDe(30 * 1024 * 1024, "enorme")), 413, "FILE_TOO_LARGE");
		esError(subir("x.txt", "text/plain", new byte[MAXIMO + 1]), 413, "FILE_TOO_LARGE");
		assertThat(documentos()).isZero();
		assertThat(registro.getOut()).contains("FILE_TOO_LARGE");

		assertThat(subir(Ficheros.pdfDe(MAXIMO, "justo")).estado()).isEqualTo(201);
		var sinNombre = subir(null, "application/pdf", Ficheros.pdfDe(MAXIMO, "justo sin nombre"));
		assertThat(sinNombre.estado()).isEqualTo(201);
		assertThat(sinNombre.cuerpo().path("file").path("name").asString()).isEmpty();
	}

	/** DD-17: por encima del techo, el servidor deja de leer y cierra la conexión. */
	@Test
	void unaPeticionDesmesuradaNoSeLeeEntera() throws IOException {
		long anunciado = 200L * 1024 * 1024;
		long enviado = 0;
		try (var socket = new Socket("localhost", this.puerto)) {
			var salida = socket.getOutputStream();
			salida.write(("POST /documents HTTP/1.1\r\nHost: localhost\r\n"
					+ "Content-Type: multipart/form-data; boundary=x\r\nContent-Length: " + anunciado + "\r\n\r\n")
				.getBytes(StandardCharsets.US_ASCII));
			var bloque = new byte[64 * 1024];
			try {
				while (enviado < anunciado) {
					salida.write(bloque);
					enviado += bloque.length;
				}
			}
			catch (IOException cortada) {
				// Es lo esperado: el servidor cierra sin haber leído el resto.
			}
		}

		// El margen sobre los 32 MB cubre lo que queda en los búferes del socket.
		assertThat(enviado).isBetween(32L * 1024 * 1024, 64L * 1024 * 1024);
		assertThat(documentos()).isZero();
	}

	/** RF-04 y DD-17. */
	@Test
	void sinParteFileNoHayDocumento(CapturedOutput registro) {
		esError(subirCuerpo(multipart(new Parte("otro", "a.pdf", "application/pdf", Ficheros.pdf("x")))), 400,
				"FILE_MISSING");
		esError(enviar("POST", "/documents", "application/json", "{}".getBytes(StandardCharsets.UTF_8)), 400,
				"FILE_MISSING");
		esError(enviar("POST", "/documents", null, null), 400, "FILE_MISSING");
		assertThat(documentos()).isZero();
		assertThat(registro.getOut()).contains("FILE_MISSING");
	}

	/** RF-05 (D24, D72). */
	@Test
	void unFicheroVacioSeRechazaAntesDeMirarElTipo(CapturedOutput registro) {
		esError(subir("x.txt", "text/plain", new byte[0]), 400, "FILE_INVALID");
		assertThat(documentos()).isZero();
		assertThat(registro.getOut()).contains("FILE_INVALID");
	}

	/** RF-05, RF-14, RF-75 (D24, D41). */
	@Test
	void unFicheroConFirmaValidaPeroIlegibleQuedaEnErrorDeExtraccion() {
		var respuesta = subir("a.png", "image/png", Ficheros.truncar(Ficheros.imagen("png")));

		assertThat(respuesta.estado()).isEqualTo(201);
		var doc = respuesta.cuerpo();
		assertThat(doc.path("status").asString()).isEqualTo("ERROR_EXTRACCION");
		assertThat(doc.path("extraction").isNull()).isTrue();
		assertThat(doc.path("issues")).isEmpty();
		assertThat(destinos(doc)).containsExactly("RECIBIDO", "EXTRAYENDO", "ERROR_EXTRACCION");
		assertThat(doc.path("history").path(2).path("cause").asString()).isNotBlank();
		assertThat(doc.path("history").path(2).path("attempt").asInt()).isEqualTo(1);
	}

	/** DD-17: cualquier otro fallo al analizar el multipart. */
	@Test
	void unMultipartDefectuosoEsUnaPeticionMalFormada() {
		byte[] entero = multipart(new Parte("file", "a.pdf", "application/pdf", Ficheros.pdf("x")));
		esError(subirCuerpo(java.util.Arrays.copyOf(entero, entero.length - 40)), 400, "INVALID_REQUEST");
		esError(subirCuerpo("------docflow\r\nesto no es una cabecera".getBytes(StandardCharsets.UTF_8)), 400,
				"INVALID_REQUEST");
		var muchas = new Parte[200];
		java.util.Arrays.fill(muchas, new Parte("otro", null, "text/plain", new byte[1]));
		esError(subirCuerpo(multipart(muchas)), 400, "INVALID_REQUEST");
		assertThat(documentos()).isZero();
	}

	/** DD-17. */
	@Test
	void unNombreDe250CaracteresAcentuadosSeAcepta() {
		String nombre = "á".repeat(246) + ".pdf";

		var respuesta = subir(nombre, "application/pdf", Ficheros.pdf("nombre largo"));

		assertThat(respuesta.estado()).isEqualTo(201);
		assertThat(respuesta.cuerpo().path("file").path("name").asString()).isEqualTo(nombre);
	}

	/** RF-06 (D5, D59). */
	@Test
	void repetirElMismoContenidoDevuelveElExistenteSinTocarlo() {
		byte[] contenido = Ficheros.escenario("clean-21");
		var primera = subir("a.pdf", "application/pdf", contenido);

		var segunda = subir("otro-nombre.pdf", "application/pdf", contenido);

		assertThat(segunda.estado()).isEqualTo(200);
		assertThat(segunda.cuerpo().path("alreadyExisted").asBoolean()).isTrue();
		assertThat(segunda.cuerpo().path("id").asString()).isEqualTo(primera.cuerpo().path("id").asString());
		assertThat(segunda.cuerpo().path("file")).isEqualTo(primera.cuerpo().path("file"));
		assertThat(segunda.cuerpo().path("history")).isEqualTo(primera.cuerpo().path("history"));
		assertThat(documentos()).isOne();
	}

	/** RF-06 (D16). El estado final se fija por SQL: la decisión es de otro incremento. */
	@Test
	void repetirUnDocumentoEnEstadoFinalNoLoReabre() {
		byte[] contenido = Ficheros.pdf("final");
		subir(contenido);
		this.jdbc.sql("UPDATE document SET status = 'APROBADO'").update();

		var repeticion = subir(contenido);

		assertThat(repeticion.estado()).isEqualTo(200);
		assertThat(repeticion.cuerpo().path("status").asString()).isEqualTo("APROBADO");
	}

	/** RF-07. La marca de duplicado de negocio (RF-37) no es de este incremento. */
	@Test
	void unContenidoDistintoCreaOtroDocumento() {
		var uno = subir(Ficheros.pdf("uno"));
		var otro = subir(Ficheros.pdf("otro"));

		assertThat(otro.estado()).isEqualTo(201);
		assertThat(otro.cuerpo().path("id").asString()).isNotEqualTo(uno.cuerpo().path("id").asString());
		assertThat(documentos()).isEqualTo(2);
	}

	/** RF-72 (D26): las subidas se detienen antes del INSERT y se sueltan a la vez. */
	@Test
	void subidasSimultaneasDelMismoFicheroCreanUnSoloDocumento() throws Exception {
		byte[] contenido = Ficheros.pdf("simultáneas");
		var db = Postgres.CONTAINER;
		var subidas = new ArrayList<Future<Respuesta>>();
		try (var hilos = Executors.newFixedThreadPool(5);
				var cerrojo = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword())) {
			cerrojo.setAutoCommit(false);
			cerrojo.createStatement().execute("LOCK TABLE document IN EXCLUSIVE MODE");
			for (int i = 0; i < 5; i++) {
				subidas.add(hilos.submit(() -> subir(contenido)));
			}
			long limite = System.nanoTime() + 20_000_000_000L;
			while (this.jdbc.sql("SELECT count(*) FROM pg_locks WHERE NOT granted").query(Long.class).single() < 5
					&& System.nanoTime() < limite) {
				Thread.sleep(20);
			}
			assertThat(this.jdbc.sql("SELECT count(*) FROM pg_locks WHERE NOT granted").query(Long.class).single())
				.as("las cinco subidas esperando a la vez")
				.isEqualTo(5);
			cerrojo.commit();

			var respuestas = new ArrayList<Respuesta>();
			for (var subida : subidas) {
				respuestas.add(subida.get());
			}
			assertThat(respuestas).extracting(Respuesta::estado).containsExactlyInAnyOrder(201, 200, 200, 200, 200);
			assertThat(respuestas).extracting(r -> r.cuerpo().path("id").asString()).containsOnly(
					respuestas.get(0).cuerpo().path("id").asString());
			assertThat(respuestas).extracting(r -> r.cuerpo().path("status").asString())
				.isEqualTo(List.of("LISTO_PARA_REVISAR", "LISTO_PARA_REVISAR", "LISTO_PARA_REVISAR",
						"LISTO_PARA_REVISAR", "LISTO_PARA_REVISAR"));
		}
		assertThat(documentos()).isOne();
	}

	/** RF-68 (D58, D65). */
	@Test
	void rutaInexistenteYMetodoNoAdmitidoTienenCodigoPropio() {
		esError(enviar("GET", "/no-existe", null, null), 404, "ROUTE_NOT_FOUND");
		esError(enviar("DELETE", "/documents", null, null), 405, "METHOD_NOT_ALLOWED");
		esError(enviar("POST", "/health", null, null), 405, "METHOD_NOT_ALLOWED");
	}

	/** DD-17: se responde en JSON pida lo que pida Accept. */
	@ParameterizedTest
	@ValueSource(strings = { "application/xml", "text/html", "esto no es un tipo" })
	void unaSubidaConCualquierAcceptSeCreaYResponde201EnJson(String pedido) {
		this.accept = pedido;

		var respuesta = subir(Ficheros.pdf("accept " + pedido));

		assertThat(respuesta.estado()).isEqualTo(201);
		assertThat(respuesta.cuerpo().path("status").asString()).isEqualTo("LISTO_PARA_REVISAR");
		assertThat(documentos()).isOne();
	}

	/** RF-68 y DD-17: tampoco un Accept incompatible deja un error sin código. */
	@ParameterizedTest
	@ValueSource(strings = { "application/xml", "text/html", "esto no es un tipo" })
	void losErroresConCualquierAcceptLlevanCodigoYMensaje(String pedido) {
		this.accept = pedido;

		esError(enviar("POST", "/documents", null, null), 400, "FILE_MISSING");
		esError(subir("x.txt", "text/plain", "texto".getBytes(StandardCharsets.UTF_8)), 415,
				"FILE_TYPE_NOT_ALLOWED");
		esError(subir(Ficheros.pdfDe(MAXIMO + 1, "grande")), 413, "FILE_TOO_LARGE");
		esError(enviar("GET", "/no-existe", null, null), 404, "ROUTE_NOT_FOUND");
		esError(enviar("DELETE", "/documents", null, null), 405, "METHOD_NOT_ALLOWED");
		provocarFalloDeAuditoria(1, "EXTRAYENDO");
		esError(subir(Ficheros.pdf("fallo con accept")), 500, "INTERNAL_ERROR");
	}

}
