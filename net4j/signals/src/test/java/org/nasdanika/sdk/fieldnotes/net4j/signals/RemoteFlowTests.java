package org.nasdanika.sdk.fieldnotes.net4j.signals;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import org.eclipse.net4j.connector.IConnector;
import org.eclipse.net4j.tcp.ITCPAcceptor;
import org.eclipse.net4j.tcp.TCPUtil;
import org.eclipse.net4j.util.container.ContainerUtil;
import org.eclipse.net4j.util.container.IManagedContainer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * A java.util.concurrent.Flow publisher over Net4j: demand crosses the connection, so a slow
 * subscriber slows the publisher down.
 */
@Timeout(60)
class RemoteFlowTests {

	/** Publishes the numbers from one, only on demand, and logs both. */
	private static Flow.Publisher<String> numbers(int count, List<String> log) {
		return subscriber -> subscriber.onSubscribe(new Flow.Subscription() {

			private int next = 1;

			@Override
			public void request(long n) {
				log.add("request " + n);
				for (long i = 0; i < n && next <= count; ++i) {
					log.add("next " + next);
					subscriber.onNext(Integer.toString(next++));
				}
				if (next == count + 1) {
					++next;
					subscriber.onComplete();
				}
			}

			@Override
			public void cancel() {
				next = Integer.MAX_VALUE;
			}

		});
	}

	// tag::subscribe[]
	@Test
	void demandCrossesTheConnection() throws Exception {
		List<String> log = new CopyOnWriteArrayList<>();
		IManagedContainer server = ContainerUtil.createInitializedContainer();
		IManagedContainer client = ContainerUtil.createInitializedContainer();
		try {
			server.registerFactory(RemoteFlow.factory(() -> numbers(5, log)));
			ITCPAcceptor acceptor = TCPUtil.getAcceptor(server, "localhost:0");
			IConnector connector = TCPUtil.getConnector(client, "localhost:" + acceptor.getBoundPort());

			CompletableFuture<List<String>> received = new CompletableFuture<>();
			RemoteFlow.publisher(connector).subscribe(new Flow.Subscriber<>() {

				private final List<String> items = new ArrayList<>();
				private Flow.Subscription subscription;

				@Override
				public void onSubscribe(Flow.Subscription subscription) {
					this.subscription = subscription;
					subscription.request(2);
				}

				@Override
				public void onNext(String item) {
					items.add(item);
					if (items.size() % 2 == 0) {
						log.add("processed " + items); // <1>
						subscription.request(2);
					}
				}

				@Override
				public void onError(Throwable error) {
					received.completeExceptionally(error);
				}

				@Override
				public void onComplete() {
					received.complete(items);
				}

			});

			assertThat(received.get(30, TimeUnit.SECONDS)).containsExactly("1", "2", "3", "4", "5");
			assertThat(log).containsExactly(
					"request 2", "next 1", "next 2", "processed [1, 2]", // <2>
					"request 2", "next 3", "next 4", "processed [1, 2, 3, 4]",
					"request 2", "next 5");
		} finally {
			client.deactivate();
			server.deactivate();
		}
	}
	// end::subscribe[]

	@Test
	void manySubscriptionsShareAConnection() throws Exception {
		IManagedContainer server = ContainerUtil.createInitializedContainer();
		IManagedContainer client = ContainerUtil.createInitializedContainer();
		try {
			server.registerFactory(RemoteFlow.factory(() -> numbers(100, new CopyOnWriteArrayList<>())));
			ITCPAcceptor acceptor = TCPUtil.getAcceptor(server, "localhost:0");
			IConnector connector = TCPUtil.getConnector(client, "localhost:" + acceptor.getBoundPort());
			List<CompletableFuture<List<String>>> results = new ArrayList<>();
			for (int i = 0; i < 10; ++i) {
				CompletableFuture<List<String>> result = new CompletableFuture<>();
				results.add(result);
				RemoteFlow.publisher(connector).subscribe(new Flow.Subscriber<>() {

					private final List<String> items = new ArrayList<>();
					private Flow.Subscription subscription;

					@Override
					public void onSubscribe(Flow.Subscription subscription) {
						this.subscription = subscription;
						subscription.request(1);
					}

					@Override
					public void onNext(String item) {
						items.add(item);
						subscription.request(1);
					}

					@Override
					public void onError(Throwable error) {
						result.completeExceptionally(error);
					}

					@Override
					public void onComplete() {
						result.complete(items);
					}

				});
			}
			List<String> expected = IntStream.rangeClosed(1, 100).mapToObj(Integer::toString).toList();
			for (CompletableFuture<List<String>> result : results) {
				assertThat(result.get(30, TimeUnit.SECONDS)).isEqualTo(expected);
			}
		} finally {
			client.deactivate();
			server.deactivate();
		}
	}

}
