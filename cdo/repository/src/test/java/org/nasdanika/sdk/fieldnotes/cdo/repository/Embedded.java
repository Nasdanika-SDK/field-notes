package org.nasdanika.sdk.fieldnotes.cdo.repository;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.eclipse.emf.cdo.server.IRepository;
import org.eclipse.emf.cdo.server.IStore;
import org.eclipse.emf.cdo.server.db.CDODBUtil;
import org.eclipse.emf.cdo.server.embedded.CDOEmbeddedRepositoryConfig;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.net4j.db.IDBAdapter;
import org.eclipse.net4j.db.h2.H2Adapter;
import org.eclipse.net4j.util.container.ContainerUtil;
import org.eclipse.net4j.util.container.IManagedContainer;
import org.h2.jdbcx.JdbcDataSource;
import org.nasdanika.sdk.fieldnotes.net4j.telemetry.Net4jTelemetry;

import io.opentelemetry.api.OpenTelemetry;

/**
 * A repository inside the application: the models are in one database file.
 */
// tag::embedded[]
final class Embedded extends CDOEmbeddedRepositoryConfig implements AutoCloseable {

	private final IManagedContainer container = ContainerUtil.createInitializedContainer();
	private final String url;
	private final EPackage model;

	Embedded(Path file, EPackage model, OpenTelemetry openTelemetry) {
		super("workspace");
		String path = file.toAbsolutePath().toString().replace('\\', '/');
		url = "jdbc:h2:file:" + path + ";TRACE_LEVEL_FILE=0"; // <1>
		this.model = model;
		Net4jTelemetry.install(container, openTelemetry); // <2>
		activate();
	}

	@Override
	public IManagedContainer getContainer() {
		return container;
	}

	@Override
	public IStore createStore(IManagedContainer container) {
		JdbcDataSource dataSource = new JdbcDataSource();
		dataSource.setURL(url);
		IDBAdapter adapter = new H2Adapter();
		return CDODBUtil.createStore(
				CDODBUtil.createHorizontalMappingStrategy(true, true),
				adapter,
				adapter.createConnectionProvider(dataSource));
	}

	@Override
	public void initPackages(IRepository repository, List<EPackage> packages) {
		packages.add(model); // <3>
	}

	@Override
	public void initProperties(IManagedContainer container, Map<String, String> properties) {
		properties.put(IRepository.Props.SUPPORTING_AUDITS, "true"); // <4>
		properties.put(IRepository.Props.SUPPORTING_BRANCHES, "true");
	}

	@Override
	public void close() {
		deactivate();
		container.deactivate();
	}

}
// end::embedded[]
