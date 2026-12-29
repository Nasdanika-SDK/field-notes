package org.nasdanika.sdk.fieldnotes.cdo.authentication;

import java.util.Map;
import java.util.UUID;

import org.eclipse.emf.cdo.server.CDOServerUtil;
import org.eclipse.emf.cdo.server.IRepository;
import org.eclipse.emf.cdo.server.IStore;
import org.eclipse.emf.cdo.server.db.CDODBUtil;
import org.eclipse.net4j.db.IDBAdapter;
import org.eclipse.net4j.db.h2.H2Adapter;
import org.eclipse.net4j.tcp.ITCPAcceptor;
import org.eclipse.net4j.tcp.TCPUtil;
import org.eclipse.net4j.tcp.ssl.SSLUtil;
import org.eclipse.net4j.util.container.ContainerUtil;
import org.eclipse.net4j.util.container.IManagedContainer;
import org.eclipse.net4j.util.security.IAuthenticator;
import org.h2.jdbcx.JdbcDataSource;

/**
 * A CDO server with one repository in memory, and with users if it is given an authenticator.
 */
final class Server implements AutoCloseable {

	static final String REPOSITORY = "library";

	final IManagedContainer container = ContainerUtil.createInitializedContainer();
	final IRepository repository;
	final int port;

	Server(IAuthenticator users) {
		this(users, false);
	}

	// tag::server[]
	Server(IAuthenticator users, boolean tls) {
		repository = CDOServerUtil.createRepository(REPOSITORY, createStore(), Map.of(
				IRepository.Props.OVERRIDE_UUID, REPOSITORY));
		CDOServerUtil.addRepository(container, repository); // <1>
		if (users != null) {
			repository.getSessionManager().setAuthenticator(users); // <2>
		}
		ITCPAcceptor acceptor = tls // <3>
				? SSLUtil.getAcceptor(container, "localhost:0")
				: TCPUtil.getAcceptor(container, "localhost:0");
		port = acceptor.getBoundPort();
	}
	// end::server[]

	private static IStore createStore() {
		JdbcDataSource dataSource = new JdbcDataSource();
		dataSource.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
		IDBAdapter adapter = new H2Adapter();
		return CDODBUtil.createStore(
				CDODBUtil.createHorizontalMappingStrategy(true),
				adapter,
				adapter.createConnectionProvider(dataSource));
	}

	@Override
	public void close() {
		container.deactivate();
	}

}
