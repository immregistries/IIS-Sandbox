package org.immregistries.iis.kernal.mapping.mappers.resources.r4;

import org.hl7.fhir.r4.model.ImmunizationEvaluation;
import org.immregistries.iis.kernal.model.VaccinationMaster;
import org.immregistries.iis.kernal.services.CodeMapManagerService;
import org.immregistries.vfa.connect.model.EvaluationActual;
import org.immregistries.vfa.connect.model.TestEvent;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

/** A dose evaluation from the forecast engine shows up in the FHIR ImmunizationEvaluation as valid or not valid. */
class ImmunizationEvaluationMapperR4DoseStatusTest {

	private ImmunizationEvaluation map(String doseValid, String cvx) throws Exception {
		ImmunizationEvaluationMapperR4 mapper = new ImmunizationEvaluationMapperR4();
		Field field = ImmunizationEvaluationMapperR4.class.getDeclaredField("codeMapManagerService");
		field.setAccessible(true);
		field.set(mapper, new CodeMapManagerService(new DefaultResourceLoader()));

		EvaluationActual evaluationActual = new EvaluationActual();
		evaluationActual.setVaccineCvx(cvx);
		evaluationActual.setDoseValid(doseValid);
		evaluationActual.setDoseNumber("1");
		TestEvent testEvent = new TestEvent(20, new Date());
		testEvent.setEvaluationActualList(new ArrayList<>());
		testEvent.getEvaluationActualList().add(evaluationActual);
		VaccinationMaster vaccination = new VaccinationMaster();
		vaccination.setVaccineCvxCode("20");
		vaccination.setTestEvent(testEvent);
		return mapper.toFhir(vaccination, new Date());
	}

	@Test
	void validDose() throws Exception {
		ImmunizationEvaluation evaluation = map("Y", "20");
		assertEquals("valid", evaluation.getDoseStatus().getCodingFirstRep().getCode());
		assertEquals("1", evaluation.getDoseNumberStringType().getValue());
		assertEquals("20", evaluation.getTargetDisease().getCodingFirstRep().getCode());
	}

	@Test
	void notValidDose() throws Exception {
		ImmunizationEvaluation evaluation = map("N", "20");
		assertEquals("notvalid", evaluation.getDoseStatus().getCodingFirstRep().getCode());
		assertEquals(ImmunizationEvaluationMapperR4.DOSE_STATUS_SYSTEM, evaluation.getDoseStatus().getCodingFirstRep().getSystem());
	}

	@Test
	void aCvxMissingFromTheCodeSetDoesNotFail() throws Exception {
		ImmunizationEvaluation evaluation = map("Y", "999999");
		assertEquals("999999", evaluation.getTargetDisease().getCodingFirstRep().getCode());
		assertNull(evaluation.getTargetDisease().getCodingFirstRep().getDisplay());
		assertFalse(evaluation.getDoseStatus().isEmpty());
	}
}
