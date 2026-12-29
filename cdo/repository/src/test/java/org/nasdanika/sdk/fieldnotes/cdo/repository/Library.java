package org.nasdanika.sdk.fieldnotes.cdo.repository;

import java.util.List;

import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EDataType;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.ETypedElement;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.util.EcoreUtil;

/**
 * The metamodel of the note, built in code so that nothing is generated: a library with its books,
 * and a reading list, which refers to books.
 */
final class Library {

	private Library() {}

	// tag::metamodel[]
	static EPackage createPackage() {
		EPackage library = EcoreFactory.eINSTANCE.createEPackage();
		library.setName("library");
		library.setNsPrefix("library");
		library.setNsURI("urn:field-notes:library");

		EClass book = createClass(library, "Book");
		addAttribute(book, "title", EcorePackage.Literals.ESTRING);
		addAttribute(book, "copies", EcorePackage.Literals.EINT);

		EClass shelf = createClass(library, "Library");
		addAttribute(shelf, "name", EcorePackage.Literals.ESTRING);
		addReference(shelf, "books", book, true);

		EClass readingList = createClass(library, "ReadingList");
		addAttribute(readingList, "name", EcorePackage.Literals.ESTRING);
		addReference(readingList, "books", book, false);
		return library;
	}
	// end::metamodel[]

	private static EClass createClass(EPackage ePackage, String name) {
		EClass eClass = EcoreFactory.eINSTANCE.createEClass();
		eClass.setName(name);
		ePackage.getEClassifiers().add(eClass);
		return eClass;
	}

	private static void addAttribute(EClass eClass, String name, EDataType type) {
		EAttribute attribute = EcoreFactory.eINSTANCE.createEAttribute();
		attribute.setName(name);
		attribute.setEType(type);
		eClass.getEStructuralFeatures().add(attribute);
	}

	private static void addReference(EClass eClass, String name, EClass type, boolean containment) {
		EReference reference = EcoreFactory.eINSTANCE.createEReference();
		reference.setName(name);
		reference.setEType(type);
		reference.setUpperBound(ETypedElement.UNBOUNDED_MULTIPLICITY);
		reference.setContainment(containment);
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

	static List<EObject> books(EObject object) {
		return get(object, "books");
	}

	private static EStructuralFeature feature(EObject object, String name) {
		return object.eClass().getEStructuralFeature(name);
	}

}
