package org.immregistries.iis.kernal.logic.validation;

import org.immregistries.iis.kernal.enums.ProcessingFlavor;
import org.immregistries.iis.kernal.logic.hl7v2.ack.IisReportableUtilService;
import org.immregistries.iis.kernal.model.ModelName;
import org.immregistries.iis.kernal.model.PatientReported;
import org.immregistries.iis.kernal.services.CodeMapManagerService;
import org.springframework.core.io.DefaultResourceLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PatientNameFlavorTest {
	private PatientValidator validator;

	@BeforeEach
	void setUp() throws Exception {
		validator = new PatientValidator();
		Field f = PatientValidator.class.getDeclaredField("iisReportableUtilService");
		f.setAccessible(true);
		f.set(validator, new IisReportableUtilService());
		Field g = PatientValidator.class.getDeclaredField("codeMapManagerService");
		g.setAccessible(true);
		g.set(validator, new CodeMapManagerService(new DefaultResourceLoader()));
	}

	private ModelName process(String last, String first, String middle, ProcessingFlavor flavor) throws ProcessingException {
		PatientReported patient = new PatientReported();
		List<ModelName> names = new ArrayList<>();
		names.add(new ModelName(last, first, middle, "L"));
		patient.setPatientNames(names);
		Set<ProcessingFlavor> flavors = flavor == null ? EnumSet.noneOf(ProcessingFlavor.class) : EnumSet.of(flavor);
		validator.processAndValidatePatient(patient, new ArrayList<>(), flavors);
		return patient.getPatientNames().get(0);
	}

	@Test
	void nonAsciiRejectAcceptsAllAsciiNames() {
		ModelName name = assertDoesNotThrow(() -> process("Granta", "Elizabeth", "Ann", ProcessingFlavor.NONASCIIREJECT));
		assertEquals("Granta", name.getNameLast());
		assertEquals("Elizabeth", name.getNameFirst());
	}

	@Test
	void nonAsciiRejectAcceptsAsciiNamesWithMissingMiddleName() {
		assertDoesNotThrow(() -> process("Granta", "Elizabeth", null, ProcessingFlavor.NONASCIIREJECT));
		assertDoesNotThrow(() -> process("Granta", "Elizabeth", "", ProcessingFlavor.NONASCIIREJECT));
	}

	@Test
	void nonAsciiRejectRejectsNonAsciiInAnyNamePart() {
		for (String[] n : new String[][] { { "Mu\u00f1oz", "Jose", "" }, { "Granta", "Jos\u00e9", "" },
				{ "Granta", "Jose", "Zo\u00eb" } }) {
			ProcessingException e = assertThrows(ProcessingException.class,
					() -> process(n[0], n[1], n[2], ProcessingFlavor.NONASCIIREJECT));
			assertEquals("Illegal characters found in name", e.getMessage());
		}
	}

	@Test
	void nonAsciiDetection() {
		assertFalse(PatientValidator.containsNonAscii("O'Neil-Smith Jr."));
		assertFalse(PatientValidator.containsNonAscii(null));
		assertTrue(PatientValidator.containsNonAscii("Jos\u00e9"));
		assertTrue(PatientValidator.containsNonAscii("Jose\u0301"));
	}

	@Test
	void limitSizeNameKeepsShortNamesAndMissingMiddleName() {
		ModelName name = assertDoesNotThrow(() -> process("Granta", "Elizabeth", null, ProcessingFlavor.LIMITSIZENAME));
		assertEquals("Granta", name.getNameLast());
		assertEquals("Elizabeth", name.getNameFirst());
		assertNull(name.getNameMiddle());
		ModelName empty = assertDoesNotThrow(() -> process("Granta", "Elizabeth", "", ProcessingFlavor.LIMITSIZENAME));
		assertEquals("", empty.getNameMiddle());
	}

	@Test
	void limitSizeNameKeepsNamesOfExactlyFifteenCharacters() throws Exception {
		ModelName name = process("Abcdefghijklmno", "Elizabeth", "", ProcessingFlavor.LIMITSIZENAME);
		assertEquals("Abcdefghijklmno", name.getNameLast());
	}

	@Test
	void limitSizeNameTruncatesLongNamesWithACutoffMarker() throws Exception {
		ModelName name = process("Abcdefghijklmnopqrs", "Tuvwxyzabcdefghijklmn", "", ProcessingFlavor.LIMITSIZENAME);
		assertEquals("Abcdefghijklmn*", name.getNameLast());
		assertEquals(15, name.getNameLast().length());
		assertEquals("Tuvwxyzabcdefg*", name.getNameFirst());
	}

	@Test
	void namesAreUnchangedWithoutANameFlavor() throws Exception {
		ModelName name = process("Mu\u00f1oz", "Abcdefghijklmnopqrs", "", null);
		assertEquals("Mu\u00f1oz", name.getNameLast());
		assertEquals("Abcdefghijklmnopqrs", name.getNameFirst());
	}
}
