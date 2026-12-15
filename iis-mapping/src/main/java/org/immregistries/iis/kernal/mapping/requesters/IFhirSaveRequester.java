package org.immregistries.iis.kernal.mapping.requesters;

import org.hl7.fhir.instance.model.api.IAnyResource;
import org.immregistries.iis.kernal.model.*;

import java.util.Collection;
import java.util.List;

/**
 * Helping service to execute Queries alongside fhir mapping
 * 
 * @param <Patient>
 * @param <Immunization>
 * @param <Location>
 * @param <Practitioner>
 * @param <Observation>
 * @param <Person>
 * @param <Organization>
 * @param <RelatedPerson>
 */
public interface IFhirSaveRequester<Patient extends IAnyResource, Immunization extends IAnyResource, Location extends IAnyResource, Practitioner extends IAnyResource, Observation extends IAnyResource, Person extends IAnyResource, Organization extends IAnyResource, RelatedPerson extends IAnyResource> {


	PatientReported savePatientReported(PatientReported patientReported);

	ModelPerson savePractitioner(ModelPerson modelPerson);

	ObservationReported saveObservationReported(ObservationReported observationReported);

	/** Saves a vaccination as the only one in its message. */
	default VaccinationReported saveVaccinationReported(VaccinationReported vaccinationReported) {
		return saveVaccinationReported(vaccinationReported, List.of());
	}

	/**
	 * Saves a vaccination of a message after {@code savedEarlierInMessage}. The
	 * Immunizations those were written to are not updated again, so two doses in
	 * one message stay two Immunizations even when they share order id, CVX and day.
	 */
	VaccinationReported saveVaccinationReported(VaccinationReported vaccinationReported,
			Collection<? extends IisVaccination> savedEarlierInMessage);

	OrgLocation saveOrgLocation(OrgLocation orgLocation);

	Organization saveOrganization(Organization organization);

}
