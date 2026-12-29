package org.nasdanika.sdk.fieldnotes.cdo.repository;

import java.util.HashMap;
import java.util.Map;

import org.eclipse.emf.cdo.server.CDOServerUtil;
import org.eclipse.emf.cdo.server.IRepository;
import org.eclipse.emf.cdo.server.IStore;
import org.eclipse.emf.cdo.server.db.CDODBUtil;
import org.eclipse.emf.cdo.server.db.mapping.IMappingStrategy;
import org.eclipse.net4j.db.IDBAdapter;
import org.eclipse.net4j.db.h2.H2Adapter;
import org.eclipse.net4j.tcp.ITCPAcceptor;
import org.eclipse.net4j.tcp.TCPUtil;
import org.eclipse.net4j.util.container.ContainerUtil;
import org.eclipse.net4j.util.container.IManagedContainer;
import org.h2.jdbcx.JdbcDataSource;
import org.nasdanika.sdk.fieldnotes.net4j.telemetry.Net4jTelemetry;

import io.opentelemetry.api.OpenTelemetry;

/**
 * A CDO server with one repository, stored in H2.
 */
// tag::server[]
final class Server implements AutoCloseable {

	static final String REPOSITORY = "library";

	final IManagedContainer container = ContainerUtil.createInitializedContainer(); // <1>
	final IRepository repository;
	final int port;

	/**
	 * @param url jdbc:h2:mem:... for a repository in memory, jdbc:h2:file:... for one on disk
	 */
	Server(String url, OpenTelemetry openTelemetry) {
		this(url, openTelemetry, Map.of(IMappingStrategy.Props.QUALIFIED_NAMES, "true")); // <2>
	}

	Server(String url, OpenTelemetry openTelemetry, Map<String, String> mappingProperties) {
		Net4jTelemetry.install(container, openTelemetry); // <3>

		JdbcDataSource dataSource = new JdbcDataSource();
		dataSource.setURL(url);
		IDBAdapter adapter = new H2Adapter();
		IMappingStrategy mapping = CDODBUtil.createHorizontalMappingStrategy(true, true); // <4>
		mapping.setProperties(new HashMap<>(mappingProperties));
		IStore store = CDODBUtil.createStore(
				mapping, adapter, adapter.createConnectionProvider(dataSource));

		repository = CDOServerUtil.createRepository(REPOSITORY, store, Map.of(
				IRepository.Props.OVERRIDE_UUID, REPOSITORY, // <5>
				IRepository.Props.SUPPORTING_AUDITS, "true", // <6>
				IRepository.Props.SUPPORTING_BRANCHES, "true"));
		repository.addHandler(new CommitTelemetry()); // <7>
		CDOServerUtil.addRepository(container, repository); // <8>

		ITCPAcceptor acceptor = TCPUtil.getAcceptor(container, "localhost:0"); // <9>
		port = acceptor.getBoundPort();
	}

	@Override
	public void close() {
		container.deactivate(); // <10>
	}

}
// end::server[]
