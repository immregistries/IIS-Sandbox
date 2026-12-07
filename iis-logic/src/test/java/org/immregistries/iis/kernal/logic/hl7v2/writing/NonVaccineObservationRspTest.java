package org.immregistries.iis.kernal.logic.hl7v2.writing;

import org.immregistries.iis.kernal.model.ObservationMaster;
import org.immregistries.iis.kernal.persisted.entities.Tenant;
import org.junit.jupiter.api.Test;

import java.text.SimpleDateFormat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What a Z32/Z42 RSP returns for stored CVX 998 observations.
 */
class NonVaccineObservationRspTest {
	private final Hl7MessageWriter writer = new Hl7MessageWriter();
	private final SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd");

	@Test
	void noVaccinationRxaIsTheSameSegmentTheForecastAlreadyUsed() throws Exception {
		StringBuilder sb = new StringBuilder();
		writer.printNoVaccinationRxa(sb, sdf.parse("20260105"), sdf);

		assertEquals("RXA|0|1|20260105||998^No Vaccination Administered^CVX|999||||||||||||||NA\r", sb.toString());
	}

	@Test
	void aContraindicationIsReturnedUnderItsOwnNoVaccinationRxa() throws Exception {
		ObservationMaster contraindication = observation("30945-0", "Vaccination contraindication/precaution", "LN",
			"91930004", "Allergy to eggs", "SCT", "20260105");
		Tenant tenant = new Tenant();
		tenant.setOrganizationName("TEST");
		StringBuilder sb = new StringBuilder();

		writer.printORC(tenant, sb, null, false);
		writer.printNoVaccinationRxa(sb, Hl7MessageWriter.nonVaccineObservationDate(contraindication), sdf);
		writer.printObx(sb, 1, 1, contraindication);

		String[] segments = sb.toString().split("\r");
		assertEquals(3, segments.length);
		assertTrue(segments[0].startsWith("ORC|RE|"));
		assertEquals("RXA|0|1|20260105||998^No Vaccination Administered^CVX|999||||||||||||||NA", segments[1]);
		String[] obx = segments[2].split("\\|", -1);
		assertEquals("OBX", obx[0]);
		assertEquals("CE", obx[2]);
		assertEquals("30945-0^Vaccination contraindication/precaution^LN", obx[3]);
		assertEquals("1", obx[4]);
		assertEquals("91930004^Allergy to eggs^SCT", obx[5]);
		assertEquals("F", obx[11]);
		assertEquals("20260105", obx[14]);
	}

	@Test
	void missingLabelsAndStatusAreNotPrintedAsTheWordNull() {
		ObservationMaster observation = new ObservationMaster();
		observation.setIdentifierCode("30945-0");
		observation.setIdentifierLabel(null);
		observation.setIdentifierTable(null);
		observation.setValueType(null);
		observation.setValueCode("91930004");
		observation.setValueLabel(null);
		observation.setValueTable("SCT");
		observation.setResultStatus(null);
		StringBuilder sb = new StringBuilder();

		writer.printObx(sb, 1, 1, observation);

		assertFalse(sb.toString().contains("null"), sb.toString());
		assertTrue(sb.toString().contains("|30945-0^^|"), sb.toString());
	}

	@Test
	void componentsOfAnObservationShareItsSubId() {
		ObservationMaster adverseEvent = observation("31044-1", "Reaction", "LN", "39579001", "Anaphylaxis", "SCT", "20260105");
		ObservationMaster outcome = observation("30948-4", "Outcome", "LN", "LA6091-0", "Recovered", "LN", "20260105");
		adverseEvent.addComponent(outcome);
		StringBuilder sb = new StringBuilder();

		writer.printObx(sb, 1, 3, adverseEvent);
		for (ObservationMaster component : adverseEvent.getComponents()) {
			writer.printObx(sb, 2, 3, component);
		}

		String[] segments = sb.toString().split("\r");
		assertEquals(2, segments.length);
		assertEquals("3", segments[0].split("\\|", -1)[4]);
		assertEquals("3", segments[1].split("\\|", -1)[4]);
	}

	@Test
	void observationDateFallsBackToReportedDate() throws Exception {
		ObservationMaster observation = new ObservationMaster();
		observation.setReportedDate(sdf.parse("20260301"));
		assertEquals(sdf.parse("20260301"), Hl7MessageWriter.nonVaccineObservationDate(observation));

		observation.setObservationDate(sdf.parse("20260105"));
		assertEquals(sdf.parse("20260105"), Hl7MessageWriter.nonVaccineObservationDate(observation));

		assertNotNull(Hl7MessageWriter.nonVaccineObservationDate(new ObservationMaster()));
	}

	private static ObservationMaster observation(String code, String codeLabel, String codeTable, String value,
			String valueLabel, String valueTable, String date) {
		ObservationMaster observation = new ObservationMaster();
		observation.setValueType("CE");
		observation.setIdentifierCode(code);
		observation.setIdentifierLabel(codeLabel);
		observation.setIdentifierTable(codeTable);
		observation.setValueCode(value);
		observation.setValueLabel(valueLabel);
		observation.setValueTable(valueTable);
		observation.setResultStatus("F");
		try {
			observation.setObservationDate(new SimpleDateFormat("yyyyMMdd").parse(date));
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
		return observation;
	}
}
