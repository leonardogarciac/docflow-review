package dev.lgc.docflow.support;

import java.awt.image.BufferedImage;
import java.awt.image.DataBuffer;
import java.awt.image.Raster;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.Objects;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.stream.ImageOutputStream;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;

/** Ficheros sintéticos para los tests. */
public final class Ficheros {

	private Ficheros() {
	}

	public static byte[] escenario(String id) {
		return recurso("/scenarios/" + id + ".pdf");
	}

	public static byte[] recurso(String ruta) {
		try (InputStream in = Ficheros.class.getResourceAsStream(ruta)) {
			return Objects.requireNonNull(in, ruta).readAllBytes();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** PDF legible y no registrado; {@code marca} distingue unos de otros. */
	public static byte[] pdf(String marca) {
		return pdf(marca, 1, null);
	}

	public static byte[] pdfSinPaginas() {
		return pdf("sin páginas", 0, null);
	}

	public static byte[] pdfConContrasena() {
		return pdf("cifrado", 1, "secreta");
	}

	private static byte[] pdf(String marca, int paginas, String contrasena) {
		try (var doc = new PDDocument(); var out = new ByteArrayOutputStream()) {
			for (int i = 0; i < paginas; i++) {
				doc.addPage(new PDPage());
			}
			doc.getDocumentInformation().setTitle(marca);
			if (contrasena != null) {
				doc.protect(new StandardProtectionPolicy("propietario", contrasena, new AccessPermission()));
			}
			doc.save(out);
			return out.toByteArray();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	public static byte[] imagen(String formato) {
		var imagen = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
		for (int x = 0; x < 64; x++) {
			for (int y = 0; y < 64; y++) {
				imagen.setRGB(x, y, (x * 31 + y * 17) * 2654435);
			}
		}
		try (var out = new ByteArrayOutputStream()) {
			ImageIO.write(imagen, formato, out);
			return out.toByteArray();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	public static byte[] jpegCmyk() {
		var raster = Raster.createInterleavedRaster(DataBuffer.TYPE_BYTE, 16, 16, 4, null);
		var writer = ImageIO.getImageWritersByFormatName("jpeg").next();
		try (var out = new ByteArrayOutputStream()) {
			try (ImageOutputStream salida = ImageIO.createImageOutputStream(out)) {
				writer.setOutput(salida);
				writer.write(null, new IIOImage(raster, null, null), null);
			}
			finally {
				writer.dispose();
			}
			return out.toByteArray();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	public static byte[] truncar(byte[] contenido) {
		return Arrays.copyOf(contenido, contenido.length / 2);
	}

	/** PDF de exactamente {@code bytes} bytes: un PDF válido con relleno tras {@code %%EOF}. */
	public static byte[] pdfDe(int bytes, String marca) {
		byte[] base = pdf(marca);
		byte[] relleno = Arrays.copyOf(base, bytes);
		Arrays.fill(relleno, base.length, bytes, (byte) '\n');
		return relleno;
	}

}
