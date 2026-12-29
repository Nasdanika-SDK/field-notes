package org.nasdanika.sdk.fieldnotes.cdo.authentication;

import org.eclipse.emf.cdo.net4j.CDONet4jSession;
import org.eclipse.emf.cdo.net4j.CDONet4jSessionConfiguration;
import org.eclipse.emf.cdo.net4j.CDONet4jUtil;
import org.eclipse.net4j.connector.IConnector;
import org.eclipse.net4j.tcp.TCPUtil;
import org.eclipse.net4j.tcp.ssl.SSLUtil;
import org.eclipse.net4j.util.container.ContainerUtil;
import org.eclipse.net4j.util.container.IManagedContainer;
import org.eclipse.net4j.util.security.IPasswordCredentialsProvider;
import org.eclipse.net4j.util.security.PasswordCredentialsProvider;

/**
 * A CDO client, with or without credentials.
 */
final class Client implements AutoCloseable {

	final IManagedContainer container = ContainerUtil.createInitializedContainer();
	final CDONet4jSession session;

	Client(int port, String user, String password) {
		this(port, new PasswordCredentialsProvider(user, password), null, false);
	}

	// tag::client[]
	Client(int port, IPasswordCredentialsProvider credentials, String claimedUser, boolean tls) {
		String address = "localhost:" + port;
		IConnector connector = tls
				? SSLUtil.getConnector(container, address)
				: TCPUtil.getConnector(container, address);
		CDONet4jSessionConfiguration configuration = CDONet4jUtil.createNet4jSessionConfiguration();
		configuration.setConnector(connector);
		configuration.setRepositoryName(Server.REPOSITORY);
		configuration.setCredentialsProvider(credentials); // <1>
		configuration.setUserID(claimedUser); // <2>
		try {
			session = configuration.openNet4jSession(); // <3>
		} catch (RuntimeException e) {
			container.deactivate();
			throw e;
		}
	}
	// end::client[]

	@Override
	public void close() {
		session.close();
		container.deactivate();
	}

}
