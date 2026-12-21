package org.immregistries.iis.kernal.mapping.mappers.resources.r4;

import ca.uhn.fhir.context.FhirContext;
import org.hl7.fhir.r4.model.DateTimeType;
import org.hl7.fhir.r4.model.DateType;
import org.hl7.fhir.r4.model.Patient;
import org.immregistries.iis.kernal.mapping.mappers.fields.r4.BusinessIdentifierMapperR4;
import org.immregistries.iis.kernal.mapping.mappers.fields.r4.ModelAddressMapperR4;
import org.immregistries.iis.kernal.mapping.mappers.fields.r4.ModelNameMapperR4;
import org.immregistries.iis.kernal.mapping.mappers.fields.r4.ModelPhoneMapperR4;
import org.immregistries.iis.kernal.mapping.mappers.resources.ImmunizationMapper;
import org.immregistries.iis.kernal.mapping.requesters.PatientMatchSelector;
import org.immregistries.iis.kernal.model.PatientReported;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SNAIL compares the stored reported time with a cutoff in seconds, so the
 * Patient mapper has to keep the time of day, not only the day.
 */
class PatientReportedDateTimeTest {
	private PatientMapperR4 mapper;

	static void set(Object target, String name, Object value) throws Exception {
		Field f = target.getClass().getDeclaredField(name);
		f.setAccessible(true);
		f.set(target, value);
	}

	@BeforeEach
	void setUp() throws Exception {
		mapper = new PatientMapperR4();
		set(mapper, "modelAddressMapper", new ModelAddressMapperR4());
		set(mapper, "modelNameMapper", new ModelNameMapperR4());
		set(mapper, "modelPhoneMapper", new ModelPhoneMapperR4());
		set(mapper, "businessIdentifierMapper", new BusinessIdentifierMapperR4());
	}

	private PatientReported readBack(Patient fhir) {
		FhirContext ctx = FhirContext.forR4();
		Patient parsed = ctx.newJsonParser().parseResource(Patient.class, ctx.newJsonParser().encodeResourceToString(fhir));
		return mapper.localObjectReported(parsed);
	}

	@Test
	void reportedTimeSurvivesTheRoundTripThroughFhir() {
		Date reported = new Date(1_700_000_000_000L);
		PatientReported p = new PatientReported();
		p.setReportedDate(reported);
		PatientReported back = readBack(mapper.fhirObject(p));
		assertEquals(reported, back.getReportedDate());
	}

	@Test
	void aJustReportedPatientIsStillTooRecentForASnailCutoffAfterReadBack() {
		Date now = new Date();
		PatientReported p = new PatientReported();
		p.setReportedDate(now);
		PatientReported back = readBack(mapper.fhirObject(p));
		Date cutoff = new Date(now.getTime() - 30_000L);
		assertTrue(PatientMatchSelector.isTooRecent(cutoff, back.getReportedDate()));
		assertFalse(PatientMatchSelector.isTooRecent(new Date(now.getTime() + 60_000L), back.getReportedDate()));
	}

	@Test
	void olderRecordsStoredAsADateOnlyStillRead() {
		Patient fhir = new Patient();
		fhir.addExtension().setUrl(ImmunizationMapper.RECORDED).setValue(new DateType("2023-11-14"));
		assertEquals(new DateType("2023-11-14").getValue(), readBack(fhir).getReportedDate());
		Patient fhirDateTime = new Patient();
		fhirDateTime.addExtension().setUrl(ImmunizationMapper.RECORDED).setValue(new DateTimeType(new Date(1_700_000_000_000L)));
		assertEquals(new Date(1_700_000_000_000L), readBack(fhirDateTime).getReportedDate());
	}
}
