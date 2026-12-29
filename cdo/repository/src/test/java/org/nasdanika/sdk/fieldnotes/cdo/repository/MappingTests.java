package org.nasdanika.sdk.fieldnotes.cdo.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.nasdanika.sdk.fieldnotes.cdo.repository.RepositoryTests.memory;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.eclipse.emf.cdo.eresource.CDOResource;
import org.eclipse.emf.cdo.transaction.CDOTransaction;
import org.eclipse.emf.cdo.util.CDOUtil;
import org.eclipse.emf.cdo.util.CommitException;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EEnum;
import org.eclipse.emf.ecore.EEnumLiteral;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.internal.cdo.object.CDOLegacyAdapter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import io.opentelemetry.api.OpenTelemetry;

/**
 * The evidence for the note's part about existing models: what their metamodels have to look like
 * and what their classes do not have to.
 */
@Timeout(60)
class MappingTests {

	private static final OpenTelemetry NOOP = OpenTelemetry.noop();

	private static EPackage createPackage(String name) {
		return createPackage(name, "urn:field-notes:" + name);
	}

	private static EPackage createPackage(String name, String nsURI) {
		EPackage ePackage = EcoreFactory.eINSTANCE.createEPackage();
		ePackage.setName(name);
		ePackage.setNsPrefix(name);
		ePackage.setNsURI(nsURI);
		return ePackage;
	}

	private static EClass createClass(EPackage ePackage, String name, String attribute, EClassifierType type) {
		EClass eClass = EcoreFactory.eINSTANCE.createEClass();
		eClass.setName(name);
		EAttribute eAttribute = EcoreFactory.eINSTANCE.createEAttribute();
		eAttribute.setName(attribute);
		eAttribute.setEType(type.of(ePackage));
		eClass.getEStructuralFeatures().add(eAttribute);
		ePackage.getEClassifiers().add(eClass);
		return eClass;
	}

	private interface EClassifierType {
		org.eclipse.emf.ecore.EDataType of(EPackage ePackage);
	}

	/** Side with the literals LEFT and RIGHT, and Turn with a side. */
	private static EPackage turns(int left, int right) {
		EPackage ePackage = createPackage("turns");
		EEnum side = EcoreFactory.eINSTANCE.createEEnum();
		side.setName("Side");
		for (Map.Entry<String, Integer> entry : List.of(Map.entry("LEFT", left), Map.entry("RIGHT", right))) {
			EEnumLiteral literal = EcoreFactory.eINSTANCE.createEEnumLiteral();
			literal.setName(entry.getKey());
			literal.setValue(entry.getValue());
			side.getELiterals().add(literal);
		}
		ePackage.getEClassifiers().add(side);
		createClass(ePackage, "Turn", "side", p -> side);
		return ePackage;
	}

	// tag::enumeration[]
	private static String turnRight(EPackage model) throws Exception {
		try (Server server = new Server(memory(), NOOP);
				Client client = new Client(server.port, model, NOOP)) {
			EObject turn = EcoreUtil.create((EClass) model.getEClassifier("Turn"));
			EAttribute side = (EAttribute) turn.eClass().getEStructuralFeature("side");
			turn.eSet(side, ((EEnum) side.getEType()).getEEnumLiteral("RIGHT").getInstance());
			CDOTransaction transaction = client.session.openTransaction();
			transaction.createResource("/turns").getContents().add(turn);
			transaction.commit();
			EObject read = client.session.openView().getResource("/turns").getContents().get(0);
			return read.eGet(side).toString();
		}
	}

	@Test
	void anEnumerationIsStoredByNumber() throws Exception {
		assertThat(turnRight(turns(0, 1))).isEqualTo("RIGHT");
		assertThat(turnRight(turns(0, 0))).isEqualTo("LEFT"); // <1>
	}
	// end::enumeration[]

	// tag::names[]
	private static void commitTwoRoles(Map<String, String> mappingProperties) throws Exception {
		EPackage security = createPackage("security");
		createClass(security, "Role", "permission", p -> EcorePackage.Literals.ESTRING);
		EPackage theater = createPackage("theater");
		createClass(theater, "Role", "actor", p -> EcorePackage.Literals.ESTRING);
		try (Server server = new Server(memory(), NOOP, mappingProperties);
				Client client = new Client(server.port, security, NOOP)) {
			client.session.getPackageRegistry().putEPackage(theater);
			CDOTransaction transaction = client.session.openTransaction();
			CDOResource resource = transaction.createResource("/roles");
			resource.getContents().add(EcoreUtil.create((EClass) security.getEClassifier("Role")));
			resource.getContents().add(EcoreUtil.create((EClass) theater.getEClassifier("Role")));
			transaction.commit();
		}
	}

	@Test
	void classesWithTheSameNameNeedQualifiedTables() throws Exception {
		commitTwoRoles(Map.of("qualifiedNames", "true"));
		assertThatThrownBy(() -> commitTwoRoles(Map.of())).isInstanceOf(CommitException.class); // <1>
	}
	// end::names[]

	// tag::ids[]
	private static List<String> commitTwoMenus(Map<String, String> names) throws Exception {
		EPackage web = createPackage("navigation", "urn:field-notes:web:navigation"); // <1>
		createClass(web, "Menu", "style", p -> EcorePackage.Literals.ESTRING);
		EPackage ship = createPackage("navigation", "urn:field-notes:ship:navigation");
		createClass(ship, "Menu", "chart", p -> EcorePackage.Literals.ESTRING);
		String url = memory();
		try (Server server = new Server(url, NOOP, names);
				Client client = new Client(server.port, web, NOOP)) {
			client.session.getPackageRegistry().putEPackage(ship);
			CDOTransaction transaction = client.session.openTransaction();
			CDOResource resource = transaction.createResource("/menus");
			resource.getContents().add(EcoreUtil.create((EClass) web.getEClassifier("Menu")));
			resource.getContents().add(EcoreUtil.create((EClass) ship.getEClassifier("Menu")));
			transaction.commit();
			return tables(url, "%Menu%");
		}
	}

	@Test
	void packagesWithTheSameNameNeedIdentifiers() throws Exception {
		assertThatThrownBy(() -> commitTwoMenus(Map.of("qualifiedNames", "true"))) // <2>
			.isInstanceOf(CommitException.class);

		List<String> tables = commitTwoMenus(Map.of(
				"qualifiedNames", "true",
				"forceNamesWithID", "true"));
		assertThat(tables)
			.hasSize(2)
			.allMatch(table -> table.matches("navigation_Menu_[A-Z]+\\d+")); // <3>
	}
	// end::ids[]

	private static List<String> tables(String url, String pattern) throws Exception {
		try (Connection connection = DriverManager.getConnection(url);
				ResultSet tables = connection.getMetaData().getTables(null, "PUBLIC", pattern, null)) {
			List<String> names = new ArrayList<>();
			while (tables.next()) {
				names.add(tables.getString("TABLE_NAME"));
			}
			return names;
		}
	}

	// tag::legacy[]
	@Test
	void classesThatKnowNothingAboutCdo() throws Exception {
		EPackage model = Library.createPackage(); // <1>
		try (Server server = new Server(memory(), NOOP);
				Client client = new Client(server.port, EcorePackage.eINSTANCE, NOOP)) {
			CDOTransaction transaction = client.session.openTransaction();
			transaction.createResource("/metamodels/library").getContents().add(model);
			transaction.commit();
			assertThat(CDOUtil.getCDOObject(model)).isInstanceOf(CDOLegacyAdapter.class); // <2>

			CDOResource resource = client.session.openView().getResource("/metamodels/library");
			EPackage read = (EPackage) resource.getContents().get(0);
			assertThat(EcoreUtil.equals(read, Library.createPackage())).isTrue(); // <3>
		}
	}
	// end::legacy[]

}
