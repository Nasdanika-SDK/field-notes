package org.nasdanika.sdk.fieldnotes.cdo.security;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.eclipse.emf.cdo.server.CDOServerUtil;
import org.eclipse.emf.cdo.server.IRepository;
import org.eclipse.emf.cdo.server.IStore;
import org.eclipse.emf.cdo.server.db.CDODBUtil;
import org.eclipse.emf.cdo.server.db.IDBStore;
import org.eclipse.emf.cdo.server.security.ISecurityManager;
import org.eclipse.emf.cdo.server.security.SecurityManagerUtil;
import org.eclipse.emf.cdo.server.spi.security.SecurityManagerFactory;
import org.eclipse.net4j.db.IDBAdapter;
import org.eclipse.net4j.db.h2.H2Adapter;
import org.eclipse.net4j.tcp.TCPUtil;
import org.eclipse.net4j.util.container.ContainerUtil;
import org.eclipse.net4j.util.container.IManagedContainer;
import org.h2.jdbcx.JdbcDataSource;

/**
 * A CDO server with one repository and somebody who guards it.
 */
final class Server implements AutoCloseable {

	static final String REPOSITORY = "library";

	// tag::guard[]
	/** Is given the repository at the two moments when it can be told whom to ask. */
	interface Guard {

		default void beforeStart(IManagedContainer container, IRepository repository) {}

		default void beforeOpening(IManagedContainer container, IRepository repository) {}

	}
	// end::guard[]

	final IManagedContainer container = ContainerUtil.createInitializedContainer();
	final IRepository repository;
	final int port;

	/** A server with a security manager and without queries in SQL. */
	static Server secured(String url) {
		return new Server(url, securityManager("/security"), false);
	}

	// tag::manager[]
	static Guard securityManager(String description) {
		return new Guard() {

			@Override
			public void beforeOpening(IManagedContainer container, IRepository repository) {
				SecurityManagerFactory.Default.create( // <1>
						container, repository.getName(), description);
			}

		};
	}
	// end::manager[]

	// tag::server[]
	Server(String url, Guard guard, boolean sql) {
		repository = CDOServerUtil.createRepository(REPOSITORY, createStore(url, sql), Map.of(
				IRepository.Props.OVERRIDE_UUID, REPOSITORY,
				IRepository.Props.SUPPORTING_AUDITS, "true"));
		guard.beforeStart(container, repository);
		CDOServerUtil.addRepository(container, repository); // <1>
		guard.beforeOpening(container, repository); // <2>
		port = TCPUtil.getAcceptor(container, "localhost:0").getBoundPort(); // <3>
	}
	// end::server[]

	static IStore createStore(String url, boolean sql) {
		JdbcDataSource dataSource = new JdbcDataSource();
		dataSource.setURL(url);
		IDBAdapter adapter = new H2Adapter();
		// tag::sql[]
		Map<String, String> properties = new HashMap<>();
		properties.put(IDBStore.Props.DISABLE_SQL_QUERY_HANDLER, Boolean.toString(!sql));
		// end::sql[]
		return CDODBUtil.createStore(
				CDODBUtil.createHorizontalMappingStrategy(true),
				adapter,
				adapter.createConnectionProvider(dataSource),
				properties);
	}

	static String memory() {
		return "jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
	}

	ISecurityManager security() {
		return SecurityManagerUtil.getSecurityManager(repository);
	}

	@Override
	public void close() {
		container.deactivate();
	}

}
