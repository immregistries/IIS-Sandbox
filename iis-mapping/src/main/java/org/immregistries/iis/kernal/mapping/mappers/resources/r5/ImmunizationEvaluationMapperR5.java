package org.immregistries.iis.kernal.mapping.mappers.resources.r5;

import ca.uhn.fhir.jpa.starter.annotations.OnR5Condition;
import org.hl7.fhir.r5.model.CodeableConcept;
import org.hl7.fhir.r5.model.Coding;
import org.hl7.fhir.r5.model.ImmunizationEvaluation;
import org.hl7.fhir.r5.model.Reference;
import org.immregistries.iis.kernal.mapping.mappers.fields.r5.BusinessIdentifierMapperR5;
import org.immregistries.iis.kernal.mapping.mappers.resources.ImmunizationEvaluationMapper;
import org.immregistries.iis.kernal.model.IisEvaluation;
import org.immregistries.iis.kernal.model.IisVaccination;
import org.immregistries.vfa.connect.model.EvaluationActual;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Conditional;
import org.springframework.stereotype.Service;

import java.util.Date;

/**
 * Not Complete
 */
@Service
@Conditional(OnR5Condition.class)
public class ImmunizationEvaluationMapperR5 extends ImmunizationEvaluationMapper<ImmunizationEvaluation> implements IR5ResourceMapper<IisEvaluation, ImmunizationEvaluation> {

	@Autowired
	private BusinessIdentifierMapperR5 businessIdentifierMapper;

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

	public ImmunizationEvaluation toFhir(IisVaccination vaccinationMaster, Date date) {
		ImmunizationEvaluation immunizationEvaluation = new ImmunizationEvaluation();
		if (vaccinationMaster.getPatientReported() != null) {
			immunizationEvaluation.setPatient(new Reference().setIdentifier(
					businessIdentifierMapper.fhirObject(vaccinationMaster.getPatientReported().getMainBusinessIdentifier())));
		}
		immunizationEvaluation
				.setImmunizationEvent(new Reference("Immunization/" + vaccinationMaster.getVaccinationId()));

		if (vaccinationMaster.getTestEvent() != null
				&& vaccinationMaster.getTestEvent().getEvaluationActualList() != null) {

			immunizationEvaluation.setStatus(ImmunizationEvaluation.ImmunizationEvaluationStatusCodes.COMPLETED);

			for (EvaluationActual evaluationActual : vaccinationMaster.getTestEvent().getEvaluationActualList()) {
				immunizationEvaluation.setSeries(evaluationActual.getSeriesUsedCode());
				CodeableConcept doseStatus = doseStatus(evaluationActual.getDoseValid());
				if (doseStatus != null) {
					immunizationEvaluation.setDoseStatus(doseStatus);
				}
				if (evaluationActual.getDoseNumber() != null && !evaluationActual.getDoseNumber().isBlank()) {
					immunizationEvaluation.setDoseNumber(evaluationActual.getDoseNumber());
				}
			}
		} else {
			return null;
		}
		return immunizationEvaluation;
	}

	/** FHIR dose status for an evaluation's Y/N dose validity, or null when the engine did not say. */
	static CodeableConcept doseStatus(String doseValid) {
		String system = "http://terminology.hl7.org/CodeSystem/immunization-evaluation-dose-status";
		if ("Y".equalsIgnoreCase(doseValid)) {
			return new CodeableConcept().addCoding(new Coding(system, "valid", "Valid"));
		}
		if ("N".equalsIgnoreCase(doseValid)) {
			return new CodeableConcept().addCoding(new Coding(system, "notvalid", "Not valid"));
		}
		return null;
	}
}
