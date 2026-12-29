package org.nasdanika.sdk.fieldnotes.cdo.security;

import java.util.Map;

import org.eclipse.emf.cdo.common.branch.CDOBranchPoint;
import org.eclipse.emf.cdo.common.revision.CDORevision;
import org.eclipse.emf.cdo.common.revision.CDORevisionProvider;
import org.eclipse.emf.cdo.common.security.CDOPermission;
import org.eclipse.emf.cdo.server.IRepository;
import org.eclipse.emf.cdo.server.IRepositoryProtector;
import org.eclipse.emf.cdo.server.IRepositoryProtector.AuthorizationStrategy;
import org.eclipse.emf.cdo.server.IRepositoryProtector.RevisionAuthorizer;
import org.eclipse.emf.cdo.server.IRepositoryProtector.UserAuthenticator;
import org.eclipse.emf.cdo.server.IRepositoryProtector.UserInfo;
import org.eclipse.emf.cdo.server.ISession;
import org.eclipse.emf.cdo.spi.server.InternalRepository;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.InternalEObject.EStore;
import org.eclipse.net4j.util.collection.Tree;
import org.eclipse.net4j.util.container.IManagedContainer;

/**
 * A guard made from the application's own answers: who somebody is, and what they may do with an object.
 */
final class Protector implements Server.Guard {

	/** The application's directory of people. */
	enum Person { ALICE, BOB, CAROL, DAN }

	// tag::user[]
	private static final class PersonInfo extends UserInfo { // <1>

		final Person person;

		PersonInfo(String name, Person person) {
			super(name);
			this.person = person;
		}

	}

	private static final class People extends UserAuthenticator {

		private static final Map<String, Person> PEOPLE = Map.of(
				"alice", Person.ALICE, "bob", Person.BOB, "carol", Person.CAROL, "Dan", Person.DAN);

		@Override
		public UserInfo authenticateUser(String name, char[] password) {
			Person person = name == null ? null : PEOPLE.get(name);
			return person != null && "secret".equals(String.valueOf(password)) // <2>
					? new PersonInfo(name, person)
					: null;
		}

	}
	// end::user[]

	// tag::rule[]
	/** Alice works here, Dan looks after the books, Bob visits, Carol is new. */
	private static final class LoansArePrivate extends RevisionAuthorizer {

		@Override
		public CDOPermission authorizeRevision(ISession session, UserInfo user, CDOBranchPoint point,
				CDORevisionProvider revisions, CDORevision revision) { // <1>
			Person person = ((PersonInfo) user).person;
			if (person == Person.ALICE) {
				return CDOPermission.WRITE;
			}
			if (person == Person.CAROL) {
				return CDOPermission.NONE;
			}
			EClass type = revision.getEClass();
			if (!type.getName().equals("Loan")) {
				return person == Person.DAN ? CDOPermission.WRITE : CDOPermission.READ;
			}
			EStructuralFeature feature = type.getEStructuralFeature("reader");
			Object reader = revision.data().get(feature, EStore.NO_INDEX);
			return user.userID().equals(reader) ? CDOPermission.READ : CDOPermission.NONE;
		}

	}
	// end::rule[]

	// tag::protector[]
	@Override
	public void beforeStart(IManagedContainer container, IRepository repository) { // <1>
		IRepositoryProtector protector = container.createElement(
				IRepositoryProtector.PRODUCT_GROUP,
				IRepositoryProtector.DEFAULT_TYPE,
				Tree.builder().setName("protector").build());
		protector.setUserAuthenticator(new People());
		protector.setAuthorizationStrategy(new AuthorizationStrategy.Additive()); // <2>
		protector.addRevisionAuthorizer(new LoansArePrivate());
		((InternalRepository) repository).setProtector(protector);
	}
	// end::protector[]

}
