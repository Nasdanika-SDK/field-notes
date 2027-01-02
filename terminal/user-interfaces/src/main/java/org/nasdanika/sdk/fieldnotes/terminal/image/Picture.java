package org.nasdanika.sdk.fieldnotes.terminal.image;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpClient.Redirect;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Path;
import java.time.Duration;

import dev.tamboui.image.ImageData;

/**
 * Something that can be looked at. It is told how many pixels there are. A chart draws itself for this
 * size, so its letters stay sharp, and a photo does not care.
 */
// tag::picture[]
@FunctionalInterface
public interface Picture {

	BufferedImage draw(int width, int height);
	// end::picture[]

	/** A picture from a file or from the web. */
	static Picture load(String location) throws IOException, InterruptedException {
		BufferedImage image = (location.matches("https?://.+")
				? ImageData.fromBytes(download(URI.create(location)))
				: ImageData.fromPath(Path.of(location))).toBufferedImage();
		return (width, height) -> image;
	}

	private static byte[] download(URI address) throws IOException, InterruptedException {
		try (HttpClient client = HttpClient.newBuilder()
				.connectTimeout(Duration.ofSeconds(5))
				.followRedirects(Redirect.NORMAL)
				.build()) {
			HttpResponse<byte[]> response = client.send(
					HttpRequest.newBuilder(address).timeout(Duration.ofSeconds(10)).build(),
					BodyHandlers.ofByteArray());
			if (response.statusCode() != 200) {
				throw new IOException(address + " answers " + response.statusCode());
			}
			return response.body();
		}
	}

}
