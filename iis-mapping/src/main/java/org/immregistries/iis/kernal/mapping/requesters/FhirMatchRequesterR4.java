package org.immregistries.iis.kernal.mapping.requesters;

import ca.uhn.fhir.jpa.starter.annotations.OnR4Condition;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.Parameters;
import org.hl7.fhir.r4.model.Patient;
import org.immregistries.iis.kernal.mapping.IisFhirClientFactory;
import org.immregistries.iis.kernal.mapping.mappers.resources.r4.PatientMapperR4;
import org.immregistries.iis.kernal.model.IisPatient;
import org.immregistries.iis.kernal.model.PatientMaster;
import org.immregistries.iis.kernal.model.PatientReported;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Conditional;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

@Service
@Conditional(OnR4Condition.class)
public class FhirMatchRequesterR4 implements FhirMatchRequester {
	@Autowired
	private IisFhirClientFactory iisFhirClientFactory;
	@Autowired
	private PatientMapperR4 patientMapper;


	public PatientMaster matchPatient(List<PatientReported> multipleMatches, IisPatient patientForMatchQuery,
												 Date cutoff) {
		Bundle matches = iisFhirClientFactory.getOrCreateFhirClientFromContext()
			.operation().onType(Patient.class)
			.named("match")
			.withParameter(Parameters.class, "resource", patientMapper.fhirObject(patientForMatchQuery))
			.returnResourceType(Bundle.class).execute();
		List<PatientMatchSelector.Candidate> candidates = new ArrayList<>();
		for (Bundle.BundleEntryComponent entry : matches.getEntry()) {
			if (entry.getResource() instanceof Patient) {
				Patient patient = (Patient) entry.getResource();
				PatientMaster patientMaster = patientMapper.localObjectMaster(patient);
				PatientReported patientReported = patientMapper.localObjectReported(patient);
				BigDecimal score = null;
				if (entry.hasSearch() && entry.getSearch().hasScore()) {
					score = entry.getSearch().getScore();
				}
				candidates.add(new PatientMatchSelector.Candidate(
					patientMaster, patientReported, FhirRequesterUtil.isGoldenRecord(patient), score));
			}
		}
		return PatientMatchSelector.selectSingleMatch(candidates, multipleMatches, cutoff);
	}
}
