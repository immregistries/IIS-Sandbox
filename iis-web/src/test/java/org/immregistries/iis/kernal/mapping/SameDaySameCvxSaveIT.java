package org.immregistries.iis.kernal.mapping;

import ca.uhn.fhir.jpa.api.dao.DaoRegistry;
import ca.uhn.fhir.jpa.api.dao.IFhirResourceDao;
import ca.uhn.fhir.jpa.searchparam.SearchParameterMap;
import ca.uhn.fhir.rest.api.server.IBundleProvider;
import ca.uhn.fhir.rest.api.server.SystemRequestDetails;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.hl7.fhir.r4.model.Immunization;
import org.immregistries.iis.kernal.Application;
import org.immregistries.iis.kernal.IisRequestAttribute;
import org.immregistries.iis.kernal.model.BusinessIdentifier;
import org.immregistries.iis.kernal.model.PatientReported;
import org.immregistries.iis.kernal.model.VaccinationReported;
import org.immregistries.iis.kernal.persisted.entities.Tenant;
import org.immregistries.iis.kernal.security.RequestTenantUtil;
import org.immregistries.iis.kernal.services.PartitionCreationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * Two real doses of the same CVX on the same day in one message are both stored, even when they
 * share the filler order id (ORC-3), while a later message that resubmits a dose still updates it.
 * Runs against the in-memory H2 FHIR store of this test's own Spring context; no external database
 * is used. Each test uses its own order ids because the store is shared by the tests.
 */
@ExtendWith(SpringExtension.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, classes = {Application.class}, properties =
	{
		"spring.datasource.url=jdbc:h2:mem:dbr4-sameday-cvx",
		"spring.profile.active=dev",
		"spring.batch.job.enabled=false",
		"hapi.fhir.fhir_version=r4",
		"hapi.fhir.subscription.websocket_enabled=false",
		"hapi.fhir.cr_enabled=false",
		"springdoc.swagger-ui.enabled=false",
		"hapi.fhir.mdm_enabled=true",
		"hapi.fhir.partitioning.partitioning_include_in_search_hashes=false",
		"hapi.fhir.partitioning.request_tenant_partitioning_mode=true",
		"IIS_MYSQL_URL=jdbc:h2:mem:usersTenantsSameDayCvx",
		"ENV_IIS_JWT_SECRET=0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
		"jpa.properties.hibernate.dialect=ca.uhn.fhir.jpa.model.dialect.HapiFhirH2Dialect",
		"hibernate.dialect=ca.uhn.fhir.jpa.model.dialect.HapiFhirH2Dialect",
		"server.servlet.context-path=/iis",
	})
class SameDaySameCvxSaveIT {

	private static final String TENANT = "SAMEDAY-CVX-SAVE";

	@Autowired
	private org.immregistries.iis.kernal.mapping.requesters.IFhirSaveRequester saveRequester;
	@Autowired
	private PartitionCreationService partitionCreationService;
	@Autowired
	private RequestTenantUtil requestTenantUtil;
	@Autowired
	private DaoRegistry daoRegistry;

	@BeforeEach
	void setUpTenantRequestContext() {
		partitionCreationService.getOrCreatePartitionId(TENANT);
		Tenant tenant = new Tenant();
		tenant.setOrganizationName(TENANT);
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setAttribute(IisRequestAttribute.TENANT_REQUEST_ATTRIBUTE, tenant);
		RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
	}

	@AfterEach
	void clearRequestContext() {
		RequestContextHolder.resetRequestAttributes();
	}

	@Test
	void controlTwoSameDayDosesOfTheSameCvxWithDifferentOrderIdsAreBothStored() {
		String patientId = createPatient();
		VaccinationReported first = dose(patientId, "CTL-1", "08", "LOT-A", "LT");
		VaccinationReported second = dose(patientId, "CTL-2", "08", "LOT-B", "RT");

		saveRequester.saveVaccinationReported(first);
		saveRequester.saveVaccinationReported(second);

		List<String> stored = storedForPatient(patientId);
		System.out.println("CONTROL ids: " + first.getVaccinationId() + " / " + second.getVaccinationId() + " stored=" + stored);
		assertNotEquals(first.getVaccinationId(), second.getVaccinationId());
		assertEquals(2, stored.size());
	}

	@Test
	void twoSameDayDosesOfTheSameCvxInOneMessageThatShareTheOrderIdAreBothStored() {
		String patientId = createPatient();
		VaccinationReported first = dose(patientId, "SHARED-ORC", "08", "LOT-A", "LT");
		VaccinationReported second = dose(patientId, "SHARED-ORC", "08", "LOT-B", "RT");

		saveRequester.saveVaccinationReported(first, List.of());
		saveRequester.saveVaccinationReported(second, List.of(first));

		assertNotEquals(first.getVaccinationId(), second.getVaccinationId());
		assertEquals(List.of(first.getVaccinationId() + ":LOT-A:LT", second.getVaccinationId() + ":LOT-B:RT"),
			storedForPatient(patientId));
	}

	@Test
	void aLaterMessageResubmittingTheSameDoseUpdatesItInsteadOfAddingOne() {
		String patientId = createPatient();
		VaccinationReported original = dose(patientId, "RESUBMIT-ORC", "08", "LOT-A", "LT");
		saveRequester.saveVaccinationReported(original, List.of());

		VaccinationReported corrected = dose(patientId, "RESUBMIT-ORC", "08", "LOT-A2", "LT");
		saveRequester.saveVaccinationReported(corrected, List.of());

		assertEquals(original.getVaccinationId(), corrected.getVaccinationId());
		assertEquals(List.of(original.getVaccinationId() + ":LOT-A2:LT"), storedForPatient(patientId));
	}

	@Test
	void resubmittingAMessageWithTwoSameDayDosesUpdatesBothAndAddsNone() {
		String patientId = createPatient();
		VaccinationReported first = dose(patientId, "TWICE-ORC", "08", "LOT-A", "LT");
		VaccinationReported second = dose(patientId, "TWICE-ORC", "08", "LOT-B", "RT");
		saveRequester.saveVaccinationReported(first, List.of());
		saveRequester.saveVaccinationReported(second, List.of(first));

		VaccinationReported firstAgain = dose(patientId, "TWICE-ORC", "08", "LOT-A2", "LT");
		VaccinationReported secondAgain = dose(patientId, "TWICE-ORC", "08", "LOT-B2", "RT");
		saveRequester.saveVaccinationReported(firstAgain, List.of());
		saveRequester.saveVaccinationReported(secondAgain, List.of(firstAgain));

		assertEquals(first.getVaccinationId(), firstAgain.getVaccinationId());
		assertEquals(second.getVaccinationId(), secondAgain.getVaccinationId());
		assertEquals(List.of(first.getVaccinationId() + ":LOT-A2:LT", second.getVaccinationId() + ":LOT-B2:RT"),
			storedForPatient(patientId));
	}

	/**
	 * Current behavior, recorded rather than endorsed: the save criteria (filler order id, CVX,
	 * day) do not include the patient, so another patient's dose with the same order id, CVX and
	 * day, saved in a later message, is written onto the first patient's Immunization.
	 */
	@Test
	void anotherPatientsDoseWithTheSameOrderIdCvxAndDayCurrentlyTakesOverTheFirstPatientsDose() {
		String firstPatientId = createPatient();
		String otherPatientId = createPatient();
		VaccinationReported firstPatientDose = dose(firstPatientId, "CROSS-ORC", "08", "LOT-A", "LT");
		saveRequester.saveVaccinationReported(firstPatientDose, List.of());

		VaccinationReported otherPatientDose = dose(otherPatientId, "CROSS-ORC", "08", "LOT-X", "RT");
		saveRequester.saveVaccinationReported(otherPatientDose, List.of());

		System.out.println("CROSS ids: " + firstPatientDose.getVaccinationId() + " / " + otherPatientDose.getVaccinationId()
			+ " first=" + storedForPatient(firstPatientId) + " other=" + storedForPatient(otherPatientId));
		assertEquals(firstPatientDose.getVaccinationId(), otherPatientDose.getVaccinationId());
		assertEquals(List.of(), storedForPatient(firstPatientId));
		assertEquals(List.of(otherPatientDose.getVaccinationId() + ":LOT-X:RT"), storedForPatient(otherPatientId));
	}

	/** "id:lot:site" for every Immunization of the patient in the tenant. */
	private List<String> storedForPatient(String patientId) {
		IFhirResourceDao<Immunization> dao = daoRegistry.getResourceDao(Immunization.class);
		SystemRequestDetails details = requestTenantUtil.requestDetailsWithPartitionName(TENANT);
		List<String> stored = new ArrayList<>();
		for (IBaseResource r : dao.search(new SearchParameterMap(), details).getAllResources()) {
			Immunization i = (Immunization) r;
			if (!i.getPatient().getReference().endsWith("/" + patientId)) {
				continue;
			}
			String site = i.hasSite() && !i.getSite().getCoding().isEmpty() ? i.getSite().getCodingFirstRep().getCode() : "";
			stored.add(i.getIdElement().getIdPart() + ":" + i.getLotNumber() + ":" + site);
		}
		return stored;
	}

	private String createPatient() {
		IFhirResourceDao<org.hl7.fhir.r4.model.Patient> dao = daoRegistry.getResourceDao(org.hl7.fhir.r4.model.Patient.class);
		org.hl7.fhir.r4.model.Patient patient = new org.hl7.fhir.r4.model.Patient();
		patient.addName().setFamily("SameDay").addGiven("Test");
		return dao.create(patient, requestTenantUtil.requestDetailsWithPartitionName(TENANT)).getId().getIdPart();
	}

	private VaccinationReported dose(String patientId, String filler, String cvx, String lot, String site) {
		VaccinationReported reported = new VaccinationReported();
		BusinessIdentifier fillerIdentifier = new BusinessIdentifier();
		fillerIdentifier.setType(BusinessIdentifier.FILLER_TYPE_VALUE);
		fillerIdentifier.setValue(filler);
		reported.addBusinessIdentifier(fillerIdentifier);
		PatientReported patient = new PatientReported();
		patient.setPatientId(patientId);
		reported.setPatientReported(patient);
		reported.setVaccineCvxCode(cvx);
		reported.setAdministeredDate(day(2021, 3, 4));
		reported.setReportedDate(new Date());
		reported.setLotnumber(lot);
		reported.setBodySite(site);
		reported.setActionCode("A");
		reported.setCompletionStatus("CP");
		return reported;
	}

	private static Date day(int year, int month, int day) {
		Calendar calendar = Calendar.getInstance();
		calendar.clear();
		calendar.set(year, month - 1, day);
		return calendar.getTime();
	}
}
