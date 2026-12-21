package org.immregistries.iis.kernal.logic.hl7v2.writing;

import org.immregistries.iis.kernal.enums.ProcessingFlavor;
import org.immregistries.iis.kernal.model.BusinessIdentifier;
import org.immregistries.iis.kernal.model.ModelName;
import org.immregistries.iis.kernal.model.PatientMaster;
import org.immregistries.iis.kernal.model.PatientReported;
import org.immregistries.iis.kernal.services.CodeMapManagerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import java.lang.reflect.Field;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.EnumSet;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PunkinRaceEthnicityRspTest {
	private Hl7MessageWriter writer;

	@BeforeEach
	void setUp() throws Exception {
		writer = new Hl7MessageWriter();
		Field f = Hl7MessageWriter.class.getDeclaredField("codeMapManagerService");
		f.setAccessible(true);
		f.set(writer, new CodeMapManagerService(new DefaultResourceLoader()));
	}

	private String[] pid(String race, String ethnicity, ProcessingFlavor flavor) {
		PatientMaster master = new PatientMaster();
		master.getPatientNames().add(new ModelName("Granta", "Elizabeth", "", "L"));
		master.setBirthDate(new Date(0));
		BusinessIdentifier id = new BusinessIdentifier();
		id.setValue("MRN1");
		id.setSystem("AIRA-TEST");
		id.setType("MR");
		master.getBusinessIdentifiers().add(id);
		PatientReported reported = new PatientReported();
		reported.setSex("F");
		reported.getBusinessIdentifiers().add(id);
		reported.setRaces(race == null ? new java.util.ArrayList<>() : new java.util.ArrayList<>(java.util.List.of(race)));
		reported.setEthnicity(ethnicity);
		StringBuilder sb = new StringBuilder();
		writer.printQueryPID(reported, flavor == null ? EnumSet.noneOf(ProcessingFlavor.class) : EnumSet.of(flavor),
				sb, master, new SimpleDateFormat("yyyyMMdd"), 1);
		return sb.toString().split("\\|", -1);
	}

	@Test
	void punkinReturnsUnknownWhenRaceAndEthnicityWereNeverSent() {
		String[] pid = pid(null, null, ProcessingFlavor.PUNKIN);
		assertEquals("UNK^Unknown^CDCREC", pid[10]);
		assertEquals("UNK^Unknown^CDCREC", pid[22]);
	}

	@Test
	void punkinReturnsUnknownForInvalidRaceAndEthnicity() {
		String[] pid = pid("BADRACE", "BADETH", ProcessingFlavor.PUNKIN);
		assertEquals("UNK^Unknown^CDCREC", pid[10]);
		assertEquals("UNK^Unknown^CDCREC", pid[22]);
	}

	@Test
	void punkinReturnsValidRaceAndEthnicity() {
		String[] pid = pid("2106-3", "2186-5", ProcessingFlavor.PUNKIN);
		assertEquals("2106-3^White^CDCREC", pid[10]);
		assertEquals("2186-5^not Hispanic or Latino^CDCREC", pid[22]);
	}

	@Test
	void missingRaceAndEthnicityStayBlankWithoutPunkin() {
		String[] pid = pid(null, null, null);
		assertEquals("", pid[10]);
		assertEquals("", pid[22]);
	}
}
