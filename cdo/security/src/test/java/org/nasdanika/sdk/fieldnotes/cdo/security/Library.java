package org.nasdanika.sdk.fieldnotes.cdo.security;

import java.util.List;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.ETypedElement;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceImpl;

/**
 * The metamodel of the note, built in code so that nothing is generated: a library with books, which
 * are for everybody, and with loans, which are not.
 */
final class Library {

	static final String NS_URI = "urn:field-notes:library";

	private Library() {}

	// tag::metamodel[]
	static EPackage createPackage() {
		EPackage library = EcoreFactory.eINSTANCE.createEPackage();
		library.setName("library");
		library.setNsPrefix("library");
		library.setNsURI(NS_URI);

		EClass shelf = createClass(library, "Library", "name");
		EClass book = createClass(library, "Book", "title");
		EClass loan = createClass(library, "Loan", "reader");
		addReference(shelf, "books", book, true);
		addReference(shelf, "loans", loan, true);
		addReference(loan, "book", book, false);
		return library;
	}
	// end::metamodel[]

	// tag::register[]
	/** Makes the metamodel known to the whole program, as a generated one makes itself known. */
	static EPackage register() {
		EPackage library = createPackage();
		new XMIResourceImpl(URI.createURI(NS_URI)).getContents().add(library);
		EPackage.Registry.INSTANCE.put(NS_URI, library);
		return library;
	}
	// end::register[]

	static void unregister() {
		EPackage.Registry.INSTANCE.remove(NS_URI);
	}

	private static EClass createClass(EPackage ePackage, String name, String attributeName) {
		EClass eClass = EcoreFactory.eINSTANCE.createEClass();
		eClass.setName(name);
		EAttribute attribute = EcoreFactory.eINSTANCE.createEAttribute();
		attribute.setName(attributeName);
		attribute.setEType(EcorePackage.Literals.ESTRING);
		eClass.getEStructuralFeatures().add(attribute);
		ePackage.getEClassifiers().add(eClass);
		return eClass;
	}

	private static void addReference(EClass eClass, String name, EClass type, boolean containment) {
		EReference reference = EcoreFactory.eINSTANCE.createEReference();
		reference.setName(name);
		reference.setEType(type);
		reference.setContainment(containment);
		if (containment) {
			reference.setUpperBound(ETypedElement.UNBOUNDED_MULTIPLICITY);
		}
		eClass.getEStructuralFeatures().add(reference);
	}

	static EObject create(EPackage library, String type, Object... features) {
		EObject object = EcoreUtil.create((EClass) library.getEClassifier(type));
		for (int i = 0; i < features.length; i += 2) {
			set(object, (String) features[i], features[i + 1]);
		}
		return object;
	}

	static void set(EObject object, String feature, Object value) {
		object.eSet(feature(object, feature), value);
	}

	@SuppressWarnings("unchecked")
	static <T> T get(EObject object, String feature) {
		return (T) object.eGet(feature(object, feature));
	}

	static List<EObject> list(EObject object, String feature) {
		return get(object, feature);
	}

	private static EStructuralFeature feature(EObject object, String name) {
		return object.eClass().getEStructuralFeature(name);
	}

}
