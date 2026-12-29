package org.nasdanika.sdk.fieldnotes.cdo.authentication;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * Stands between a client and a server, passes on everything, and keeps a copy.
 */
// tag::wire[]
final class Wire implements AutoCloseable {

	private final ServerSocket door = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
	private final ByteArrayOutputStream copy = new ByteArrayOutputStream();
	final int port = door.getLocalPort();

	Wire(int serverPort) throws IOException {
		Thread.startVirtualThread(() -> {
			while (!door.isClosed()) {
				try {
					Socket client = door.accept();
					Socket server = new Socket(InetAddress.getLoopbackAddress(), serverPort);
					Thread.startVirtualThread(() -> pass(client, server));
					Thread.startVirtualThread(() -> pass(server, client));
				} catch (IOException e) {
					return; // closed
				}
			}
		});
	}

	private void pass(Socket from, Socket to) {
		byte[] buffer = new byte[8192];
		try (from; to;
				InputStream in = from.getInputStream();
				OutputStream out = to.getOutputStream()) {
			for (int length; (length = in.read(buffer)) != -1;) {
				copy.write(buffer, 0, length);
				out.write(buffer, 0, length);
			}
		} catch (IOException e) {
			// One of the two has closed the connection
		}
	}

	boolean carried(String text) {
		return copy.toString(StandardCharsets.ISO_8859_1).contains(text);
	}

	@Override
	public void close() throws IOException {
		door.close();
	}

}
// end::wire[]
