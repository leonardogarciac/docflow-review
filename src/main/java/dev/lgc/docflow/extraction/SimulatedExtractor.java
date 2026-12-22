package dev.lgc.docflow.extraction;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Extractor simulado: reconoce el escenario por el SHA-256 del contenido en un registro
 * (D11, DD-15). Andamiaje del piloto; desaparece con el extractor real.
 */
@Component
public class SimulatedExtractor implements Extractor {

	private static final String REGISTRY = "/extraction/scenarios.json";

	/** Extracción limpia de cualquier fichero legible y no registrado (D34). */
	private static final Reading GENERIC = new Reading(new Extraction(DocumentType.INVOICE,
			new Extraction.Party("Proveedor Genérico Simulado S.L.", "B00000000"),
			new Extraction.Party("Cliente Genérico Simulado S.L.", "B11111119"), "GENERICA-2026-0001", null, "EUR",
			List.of(new Extraction.Line("Servicio genérico simulado", "1", "100.00", "100.00")), "0.00", "100.00",
			"21", "21.00", "121.00"), "15/01/2026", null, Set.of(), false);

	/**
	 * @param failure causa del fallo, o {@code null} si el escenario extrae
	 * @param failFirstAttempt si el primer intento falla y los siguientes extraen
	 */
	private record Scenario(String id, String sha256, String failure, boolean failFirstAttempt,
			Extraction extraction, String printedDate, String dateOrder, Set<String> illegibleFields,
			boolean illegible) {
	}

	private final Map<String, Scenario> scenarios;

	public SimulatedExtractor() {
		try (InputStream in = SimulatedExtractor.class.getResourceAsStream(REGISTRY)) {
			Scenario[] registry = JsonMapper.builder()
				.build()
				.readValue(Objects.requireNonNull(in, REGISTRY), Scenario[].class);
			this.scenarios = Arrays.stream(registry)
				.collect(Collectors.toUnmodifiableMap(Scenario::sha256, Function.identity()));
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	@Override
	public ExtractionResult extract(byte[] content, int attempt) {
		if (!Legibility.isReadable(content)) {
			return new ExtractionResult.Failure("El fichero no es un PDF o una imagen legible.");
		}
		Scenario scenario = this.scenarios.get(sha256(content));
		if (scenario == null) {
			return new ExtractionResult.Success(GENERIC);
		}
		if (scenario.failure() != null && (attempt == 1 || !scenario.failFirstAttempt())) {
			return new ExtractionResult.Failure(scenario.failure());
		}
		return new ExtractionResult.Success(new Reading(scenario.extraction(), scenario.printedDate(),
				scenario.dateOrder(), scenario.illegibleFields(), scenario.illegible()));
	}

	private static String sha256(byte[] content) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

}
