package org.nasdanika.sdk.fieldnotes.cdo.security;

import org.eclipse.emf.cdo.CDOObject;
import org.eclipse.emf.cdo.common.security.CDOPermission;
import org.eclipse.emf.cdo.net4j.CDONet4jSession;
import org.eclipse.emf.cdo.net4j.CDONet4jSessionConfiguration;
import org.eclipse.emf.cdo.net4j.CDONet4jUtil;
import org.eclipse.emf.cdo.util.CDOUtil;
import org.eclipse.emf.cdo.view.CDOView;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.net4j.tcp.TCPUtil;
import org.eclipse.net4j.util.container.ContainerUtil;
import org.eclipse.net4j.util.container.IManagedContainer;
import org.eclipse.net4j.util.security.IPasswordCredentialsProvider;
import org.eclipse.net4j.util.security.PasswordCredentialsProvider;

/**
 * A CDO client that has a user.
 */
final class Client implements AutoCloseable {

	final IManagedContainer container = ContainerUtil.createInitializedContainer();
	final EPackage model = Library.createPackage();
	final CDONet4jSession session;

	Client(int port, String user, String password) {
		this(port, new PasswordCredentialsProvider(user, password), null);
	}

	/** A client that says who it is and has no password. */
	Client(int port, String claimedUser) {
		this(port, (IPasswordCredentialsProvider) null, claimedUser);
	}

	Client(int port, IPasswordCredentialsProvider credentials, String claimedUser) {
		CDONet4jSessionConfiguration configuration = CDONet4jUtil.createNet4jSessionConfiguration();
		configuration.setConnector(TCPUtil.getConnector(container, "localhost:" + port));
		configuration.setRepositoryName(Server.REPOSITORY);
		configuration.setCredentialsProvider(credentials);
		configuration.setUserID(claimedUser);
		try {
			session = configuration.openNet4jSession();
		} catch (RuntimeException e) {
			container.deactivate();
			throw e;
		}
		session.getPackageRegistry().putEPackage(model);
	}

	/** The library in a view. */
	static EObject library(CDOView view) {
		return view.getResource("/library").getContents().get(0);
	}

	static CDOPermission permission(EObject object) {
		CDOObject cdoObject = CDOUtil.getCDOObject(object);
		return cdoObject.cdoPermission();
	}

	@Override
	public void close() {
		session.close();
		container.deactivate();
	}

}
