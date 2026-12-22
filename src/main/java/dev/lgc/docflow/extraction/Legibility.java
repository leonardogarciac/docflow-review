package dev.lgc.docflow.extraction;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;

/** Legibilidad estructural de un PDF o imagen (D41, DD-14). */
final class Legibility {

	private Legibility() {
	}

	static boolean isReadable(byte[] content) {
		return FileType.detect(content).map(type -> switch (type) {
			case PDF -> pdf(content);
			case PNG, JPEG -> image(content, type);
		}).orElse(false);
	}

	/** Legible con al menos una página, aunque PDFBox lo haya reparado. */
	private static boolean pdf(byte[] content) {
		try (PDDocument document = Loader.loadPDF(content)) {
			return document.getNumberOfPages() > 0;
		}
		catch (IOException | RuntimeException e) {
			return false;
		}
	}

	/** Se decodifica entera; cualquier aviso del lector la hace ilegible. */
	private static boolean image(byte[] content, FileType type) {
		try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(content))) {
			var readers = ImageIO.getImageReaders(input);
			if (!readers.hasNext()) {
				return false;
			}
			ImageReader reader = readers.next();
			try {
				var warned = new AtomicBoolean();
				reader.addIIOReadWarningListener((source, warning) -> warned.set(true));
				reader.setInput(input);
				if (type == FileType.JPEG) {
					// read() rechaza los JPEG CMYK, que son válidos.
					reader.readRaster(0, null);
				}
				else {
					reader.read(0);
				}
				return !warned.get();
			}
			finally {
				reader.dispose();
			}
		}
		catch (IOException | RuntimeException e) {
			return false;
		}
	}

}
