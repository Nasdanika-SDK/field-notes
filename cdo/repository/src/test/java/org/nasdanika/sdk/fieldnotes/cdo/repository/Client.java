package org.nasdanika.sdk.fieldnotes.cdo.repository;

import org.eclipse.emf.cdo.net4j.CDONet4jSession;
import org.eclipse.emf.cdo.net4j.CDONet4jSessionConfiguration;
import org.eclipse.emf.cdo.net4j.CDONet4jUtil;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.net4j.connector.IConnector;
import org.eclipse.net4j.tcp.TCPUtil;
import org.eclipse.net4j.util.container.ContainerUtil;
import org.eclipse.net4j.util.container.IManagedContainer;
import org.nasdanika.sdk.fieldnotes.net4j.telemetry.Net4jTelemetry;

import io.opentelemetry.api.OpenTelemetry;

/**
 * A CDO client: a connection, and a session on it.
 */
// tag::client[]
final class Client implements AutoCloseable {

	final IManagedContainer container = ContainerUtil.createInitializedContainer();
	final CDONet4jSession session;

	Client(int port, EPackage model, OpenTelemetry openTelemetry) {
		Net4jTelemetry.install(container, openTelemetry);
		IConnector connector = TCPUtil.getConnector(container, "localhost:" + port); // <1>

		CDONet4jSessionConfiguration configuration = CDONet4jUtil.createNet4jSessionConfiguration();
		configuration.setConnector(connector);
		configuration.setRepositoryName(Server.REPOSITORY);
		session = configuration.openNet4jSession(); // <2>
		session.getPackageRegistry().putEPackage(model); // <3>
	}

	@Override
	public void close() {
		session.close();
		container.deactivate();
	}

}
// end::client[]
