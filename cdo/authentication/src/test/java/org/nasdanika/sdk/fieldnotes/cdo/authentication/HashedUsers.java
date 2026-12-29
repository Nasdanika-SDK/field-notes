package org.nasdanika.sdk.fieldnotes.cdo.authentication;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

import org.eclipse.net4j.util.security.IAuthenticator2;
import org.eclipse.net4j.util.security.NotAuthenticatedException;

/**
 * Users whose passwords are not kept, only what is computed from them.
 */
// tag::hashed[]
final class HashedUsers implements IAuthenticator2 { // <1>

	private record Secret(byte[] salt, byte[] hash) {}

	private final Map<String, Secret> secrets = new ConcurrentHashMap<>();
	private final Set<String> administrators;

	HashedUsers(String... administrators) {
		this.administrators = Set.of(administrators);
	}

	void add(String user, String password) {
		store(user, password.toCharArray());
	}

	@Override
	public void authenticate(String user, char[] password) {
		Secret secret = secrets.get(user);
		if (secret == null || password == null
				|| !MessageDigest.isEqual(secret.hash(), hash(password, secret.salt()))) {
			throw new NotAuthenticatedException("Access denied"); // <2>
		}
	}

	@Override
	public void updatePassword(String user, char[] oldPassword, char[] newPassword) { // <3>
		authenticate(user, oldPassword);
		store(user, newPassword);
	}

	@Override
	public void resetPassword(
			String administrator, char[] password, String user, char[] newPassword) {
		authenticate(administrator, password);
		if (!isAdministrator(administrator)) {
			throw new SecurityException("Only an administrator can reset a password");
		}
		store(user, newPassword);
	}

	@Override
	public boolean isAdministrator(String user) {
		return administrators.contains(user);
	}

	private void store(String user, char[] password) {
		byte[] salt = new byte[16];
		new SecureRandom().nextBytes(salt);
		secrets.put(user, new Secret(salt, hash(password, salt)));
	}

	private static byte[] hash(char[] password, byte[] salt) {
		try {
			return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
				.generateSecret(new PBEKeySpec(password, salt, 600_000, 256))
				.getEncoded();
		} catch (GeneralSecurityException e) {
			throw new SecurityException(e);
		}
	}

}
// end::hashed[]
