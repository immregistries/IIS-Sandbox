package org.immregistries.iis.kernal.logic.match;

import ca.uhn.fhir.mdm.api.MdmMatchOutcome;
import org.hl7.fhir.instance.model.api.IAnyResource;
import org.immregistries.mismo.match.PatientMatchResult;
import org.immregistries.mismo.match.model.Patient;

public interface PatientMismoConversionService<FhirPatient extends IAnyResource> {

	Patient convert(FhirPatient patient);

	Patient convertIncludingLink(FhirPatient patient);

	/**
	 * HAPI sorts Patient $match results by the outcome score and fails with a
	 * NullPointerException when two or more results have no score, so every outcome
	 * returned here carries a score. The shared EID_MATCH, POSSIBLE_MATCH and NO_MATCH
	 * constants are not changed.
	 */
	default MdmMatchOutcome mismoResultToMdmMatchOutcome(PatientMatchResult patientMatchResult) {
		switch (patientMatchResult.getDetermination()) {
			case MATCH: {
				return scoredOutcome(MdmMatchOutcome.EID_MATCH, 1.0);
//				return MdmMatchOutcome.NEW_GOLDEN_RESOURCE_MATCH;
			}
			case POSSIBLE_MATCH: {
				return scoredOutcome(MdmMatchOutcome.POSSIBLE_MATCH, 0.5);
			}
			case NO_MATCH:
			default: {
				return scoredOutcome(MdmMatchOutcome.NO_MATCH, 0.0);
			}
		}
	}

	private static MdmMatchOutcome scoredOutcome(MdmMatchOutcome template, double score) {
		MdmMatchOutcome outcome = new MdmMatchOutcome(template.getVector(), score);
		outcome.setMatchResultEnum(template.getMatchResultEnum());
		outcome.setEidMatch(template.isEidMatch());
		return outcome;
	}


}
