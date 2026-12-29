package org.nasdanika.sdk.fieldnotes.cdo.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.nasdanika.sdk.fieldnotes.cdo.repository.RepositoryTests.memory;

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
		EPackage ePackage = EcoreFactory.eINSTANCE.createEPackage();
		ePackage.setName(name);
		ePackage.setNsPrefix(name);
		ePackage.setNsURI("urn:field-notes:" + name);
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
