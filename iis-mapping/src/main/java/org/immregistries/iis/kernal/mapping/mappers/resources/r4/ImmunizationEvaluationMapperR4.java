package org.immregistries.iis.kernal.mapping.mappers.resources.r4;

import ca.uhn.fhir.jpa.starter.annotations.OnR4Condition;
import org.apache.commons.lang3.StringUtils;
import org.hl7.fhir.r4.model.*;
import org.immregistries.codebase.client.CodeMap;
import org.immregistries.codebase.client.generated.Code;
import org.immregistries.codebase.client.reference.CodesetType;
import org.immregistries.iis.kernal.mapping.mappers.fields.BusinessIdentifierMapper;
import org.immregistries.iis.kernal.mapping.mappers.resources.ImmunizationEvaluationMapper;
import org.immregistries.iis.kernal.mapping.mappers.resources.ImmunizationMapper;
import org.immregistries.iis.kernal.model.IisEvaluation;
import org.immregistries.iis.kernal.model.IisVaccination;
import org.immregistries.iis.kernal.services.CodeMapManagerService;
import org.immregistries.vfa.connect.model.EvaluationActual;
import org.immregistries.vfa.connect.model.TestEvent;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Conditional;
import org.springframework.stereotype.Service;

import java.util.Date;

/**
 * Not complete
 */
@Service
@Conditional(OnR4Condition.class)
public class ImmunizationEvaluationMapperR4 extends ImmunizationEvaluationMapper<ImmunizationEvaluation> implements IR4ResourceMapper<IisEvaluation, ImmunizationEvaluation> {

	static final String DOSE_STATUS_SYSTEM = "http://terminology.hl7.org/CodeSystem/immunization-evaluation-dose-status";

	@Autowired
	private ImmunizationMapper<Immunization> immunizationMapper;
	@Autowired
	private BusinessIdentifierMapper<Identifier> businessIdentifierMapper;
	@Autowired
	private CodeMapManagerService codeMapManagerService;


	public IisEvaluation localObject(ImmunizationEvaluation immunizationEvaluation) {
		IisEvaluation iisEvaluation = new IisEvaluation();
		return iisEvaluation;
	}

	@Override
	public Class<ImmunizationEvaluation> fhirType() {
		return ImmunizationEvaluation.class;
	}

	public ImmunizationEvaluation fhirObject(IisEvaluation iisEvaluation) {
		IisVaccination iisVaccination = iisEvaluation.getIisVaccination();
		Date date = iisEvaluation.getDate();
		return toFhir(iisVaccination, date);
	}

	public ImmunizationEvaluation toFhir(IisVaccination iisVaccination, Date date) {
		CodeMap codeMap = codeMapManagerService.getCodeMap();
		ImmunizationEvaluation immunizationEvaluation = new ImmunizationEvaluation();
		if (iisVaccination.getPatientReported() != null) {
			immunizationEvaluation.setPatient(new Reference().setIdentifier(
				businessIdentifierMapper.fhirObject(iisVaccination.getPatientReported().getMainBusinessIdentifier())));
		}
		immunizationEvaluation
			.setImmunizationEvent(new Reference("Immunization/" + iisVaccination.getVaccinationId()));

		if (iisVaccination.getTestEvent() != null
			&& iisVaccination.getTestEvent().getEvaluationActualList() != null) {
			TestEvent testEvent = iisVaccination.getTestEvent();
			immunizationEvaluation.setStatus(ImmunizationEvaluation.ImmunizationEvaluationStatus.COMPLETED);
			for (EvaluationActual evaluationActual : testEvent.getEvaluationActualList()) {
				immunizationEvaluation.setSeries(evaluationActual.getSeriesUsedCode());
				String cvx = evaluationActual.getVaccineCvx();
				if (StringUtils.isBlank(cvx) && evaluationActual.getVaccineGroup() != null) {
					cvx = evaluationActual.getVaccineGroup().getVaccineCvx();
				}
				Code cvxCode = codeMap.getCodeForCodeset(CodesetType.VACCINATION_CVX_CODE, cvx);
				immunizationEvaluation
						.setTargetDisease(new CodeableConcept().addCoding(new Coding("cvx", cvx, cvxCode == null ? null : cvxCode.getLabel())));
				CodeableConcept doseStatus = doseStatus(evaluationActual.getDoseValid());
				if (doseStatus != null) {
					immunizationEvaluation.setDoseStatus(doseStatus);
				}
				if (StringUtils.isNotBlank(evaluationActual.getDoseNumber())) {
					immunizationEvaluation.setDoseNumber(new StringType(evaluationActual.getDoseNumber()));
				}
			}
			// immunizationEvaluation.setDoseStatusReason()
			immunizationEvaluation.setDescription(testEvent.getLabelScreen());
		} else {
			return null;
		}
		return immunizationEvaluation;
	}

	/** FHIR dose status for an evaluation's Y/N dose validity, or null when the engine did not say. */
	static CodeableConcept doseStatus(String doseValid) {
		if ("Y".equalsIgnoreCase(doseValid)) {
			return new CodeableConcept().addCoding(new Coding(DOSE_STATUS_SYSTEM, "valid", "Valid"));
		}
		if ("N".equalsIgnoreCase(doseValid)) {
			return new CodeableConcept().addCoding(new Coding(DOSE_STATUS_SYSTEM, "notvalid", "Not valid"));
		}
		return null;
	}
}
