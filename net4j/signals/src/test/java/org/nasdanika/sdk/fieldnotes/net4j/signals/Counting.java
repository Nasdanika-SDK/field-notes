package org.nasdanika.sdk.fieldnotes.net4j.signals;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

import org.eclipse.net4j.signal.Indication;
import org.eclipse.net4j.signal.IndicationWithResponse;
import org.eclipse.net4j.signal.Request;
import org.eclipse.net4j.signal.RequestWithConfirmation;
import org.eclipse.net4j.signal.SignalProtocol;
import org.eclipse.net4j.signal.SignalReactor;
import org.eclipse.net4j.util.io.ExtendedDataInputStream;
import org.eclipse.net4j.util.io.ExtendedDataOutputStream;
import org.eclipse.spi.net4j.ServerProtocolFactory;

/**
 * The protocol of the note: the client asks the server for the square of a number, and the server
 * tells the client that a number has been squared.
 */
final class Counting {

	static final String PROTOCOL = "counting";

	static final short SQUARE = 1;
	static final short SQUARED = 2;

	private Counting() {}

	// tag::call[]
	/** The client's half of the call. */
	static class SquareRequest extends RequestWithConfirmation<Integer> { // <1>

		private final int number;

		SquareRequest(SignalProtocol<?> protocol, int number) {
			super(protocol, SQUARE);
			this.number = number;
		}

		@Override
		protected void requesting(ExtendedDataOutputStream out) throws Exception {
			out.writeInt(number);
		}

		@Override
		protected Integer confirming(ExtendedDataInputStream in) throws Exception {
			return in.readInt();
		}

	}

	/** The server's half. */
	static class SquareIndication extends IndicationWithResponse { // <2>

		private int number;

		SquareIndication(SignalProtocol<?> protocol) {
			super(protocol, SQUARE);
		}

		@Override
		protected void indicating(ExtendedDataInputStream in) throws Exception {
			number = in.readInt();
			new SquaredRequest(getProtocol(), number).sendAsync(); // <3>
		}

		@Override
		protected void responding(ExtendedDataOutputStream out) throws Exception {
			out.writeInt(Math.multiplyExact(number, number));
		}

	}
	// end::call[]

	// tag::notification[]
	/** The server's half of the notification. */
	static class SquaredRequest extends Request { // <1>

		private final int number;

		SquaredRequest(SignalProtocol<?> protocol, int number) {
			super(protocol, SQUARED);
			this.number = number;
		}

		@Override
		protected void requesting(ExtendedDataOutputStream out) throws Exception {
			out.writeInt(number);
		}

	}

	/** The client's half. */
	static class SquaredIndication extends Indication {

		SquaredIndication(ClientProtocol protocol) {
			super(protocol, SQUARED);
		}

		@Override
		protected void indicating(ExtendedDataInputStream in) throws Exception {
			((ClientProtocol) getProtocol()).squared.add(in.readInt());
		}

	}
	// end::notification[]

	// tag::protocols[]
	static class ServerProtocol extends SignalProtocol<Object> {

		ServerProtocol() {
			super(PROTOCOL);
		}

		@Override
		protected SignalReactor createSignalReactor(short signalID) { // <1>
			return signalID == SQUARE ? new SquareIndication(this) : super.createSignalReactor(signalID);
		}

		static class Factory extends ServerProtocolFactory { // <2>

			Factory() {
				super(PROTOCOL);
			}

			@Override
			public ServerProtocol create(String description) {
				return new ServerProtocol();
			}

		}

	}

	static class ClientProtocol extends SignalProtocol<Object> {

		final BlockingQueue<Integer> squared = new LinkedBlockingQueue<>();

		ClientProtocol() {
			super(PROTOCOL);
		}

		int square(int number) throws Exception {
			return new SquareRequest(this, number).send(); // <3>
		}

		@Override
		protected SignalReactor createSignalReactor(short signalID) {
			return signalID == SQUARED ? new SquaredIndication(this) : super.createSignalReactor(signalID);
		}

	}
	// end::protocols[]

}
