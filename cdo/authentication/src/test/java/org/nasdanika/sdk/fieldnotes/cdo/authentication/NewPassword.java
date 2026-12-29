package org.nasdanika.sdk.fieldnotes.cdo.authentication;

import org.eclipse.net4j.util.security.CredentialsUpdateOperation;
import org.eclipse.net4j.util.security.IPasswordCredentialsUpdate;
import org.eclipse.net4j.util.security.IPasswordCredentialsUpdateProvider;
import org.eclipse.net4j.util.security.PasswordCredentialsProvider;
import org.eclipse.net4j.util.security.PasswordCredentialsUpdate;

/**
 * Credentials that know the next password as well. An application would ask the user for it.
 */
// tag::update[]
final class NewPassword extends PasswordCredentialsProvider
		implements IPasswordCredentialsUpdateProvider {

	private final IPasswordCredentialsUpdate update;

	NewPassword(String user, String password, String newPassword) {
		super(user, password);
		update = new PasswordCredentialsUpdate(user, password, newPassword);
	}

	@Override
	public IPasswordCredentialsUpdate getCredentialsUpdate(
			String user, CredentialsUpdateOperation operation) {
		return update;
	}

	@Override
	public IPasswordCredentialsUpdate getCredentialsUpdate(
			String realm, String user, CredentialsUpdateOperation operation) {
		return update;
	}

}
// end::update[]
