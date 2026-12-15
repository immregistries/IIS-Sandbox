package org.immregistries.iis.kernal.mapping;

import ca.uhn.fhir.jpa.api.dao.DaoRegistry;
import ca.uhn.fhir.jpa.api.dao.IFhirResourceDao;
import ca.uhn.fhir.jpa.searchparam.SearchParameterMap;
import ca.uhn.fhir.rest.api.server.SystemRequestDetails;
import ca.uhn.fhir.rest.param.TokenParam;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.hl7.fhir.r4.model.Immunization;
import org.immregistries.iis.kernal.Application;
import org.immregistries.iis.kernal.IisRequestAttribute;
import org.immregistries.iis.kernal.mapping.requesters.FhirSaveRequester;
import org.immregistries.iis.kernal.mapping.requesters.IFhirSaveRequester;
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
import java.util.Collections;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * MDM must not fold two different shots of the same patient into one golden Immunization: not when
 * they share a filler order id (ORC-3), and not when they were given the same day without a lot
 * number. A resend of the same shot still updates the one Immunization and keeps one golden record.
 * Runs against the in-memory H2 FHIR store of this test's own Spring context with MDM enabled; no
 * external database is used. Each test uses its own patient and order ids because the store is
 * shared by the tests.
 */
@ExtendWith(SpringExtension.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, classes = {Application.class}, properties =
	{
		"spring.datasource.url=jdbc:h2:mem:dbr4-mdm-dose-match",
		"spring.profile.active=dev",
		"spring.batch.job.enabled=false",
		"hapi.fhir.fhir_version=r4",
		"hapi.fhir.subscription.websocket_enabled=false",
		"hapi.fhir.cr_enabled=false",
		"springdoc.swagger-ui.enabled=false",
		"hapi.fhir.mdm_enabled=true",
		"hapi.fhir.partitioning.partitioning_include_in_search_hashes=false",
		"hapi.fhir.partitioning.request_tenant_partitioning_mode=true",
		"IIS_MYSQL_URL=jdbc:h2:mem:usersTenantsMdmDoseMatch",
		"ENV_IIS_JWT_SECRET=0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
		"jpa.properties.hibernate.dialect=ca.uhn.fhir.jpa.model.dialect.HapiFhirH2Dialect",
		"hibernate.dialect=ca.uhn.fhir.jpa.model.dialect.HapiFhirH2Dialect",
		"server.servlet.context-path=/iis",
	})
class MdmImmunizationDoseMatchIT {

	private static final String TENANT = "MDM-DOSE-MATCH";
	/** ORC-3.2 as a real message carries it. */
	private static final String FILLER_SYSTEM = "urn:oid:2.16.840.1.113883.3.9999";
	private static final long MDM_WAIT_MILLIS = 25000;

	@Autowired
	private IFhirSaveRequester saveRequester;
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
	void twoVaccinesGivenTheSameDayWithTheSameOrderIdKeepTwoGoldenRecords() throws Exception {
		String patientId = createPatient();
		VaccinationReported first = dose(patientId, "MDM-SAME-ORC", "08", day(2021, 3, 4));
		VaccinationReported second = dose(patientId, "MDM-SAME-ORC", "10", day(2021, 3, 4));
		saveRequester.saveVaccinationReported(first, List.of());
		letMdmFinishTheFirstShot();
		saveRequester.saveVaccinationReported(second, List.of());

		assertNotEquals(first.getVaccinationId(), second.getVaccinationId());
		assertEquals(List.of("08", "10"), goldenCvxCodes(2, "MDM-SAME-ORC"));
	}

	@Test
	void twoVaccinesGivenTheSameDayWithDifferentOrderIdsKeepTwoGoldenRecords() throws Exception {
		String patientId = createPatient();
		saveRequester.saveVaccinationReported(dose(patientId, "MDM-ORC-1", "08", day(2021, 3, 4)), List.of());
		letMdmFinishTheFirstShot();
		saveRequester.saveVaccinationReported(dose(patientId, "MDM-ORC-2", "10", day(2021, 3, 4)), List.of());

		assertEquals(List.of("08", "10"), goldenCvxCodes(2, "MDM-ORC-1", "MDM-ORC-2"));
	}

	@Test
	void theSameVaccineOnTwoDatesWithTheSameOrderIdKeepsTwoGoldenRecords() throws Exception {
		String patientId = createPatient();
		VaccinationReported first = dose(patientId, "MDM-TWO-DATES", "08", day(2021, 3, 4));
		VaccinationReported second = dose(patientId, "MDM-TWO-DATES", "08", day(2021, 4, 5));
		saveRequester.saveVaccinationReported(first, List.of());
		letMdmFinishTheFirstShot();
		saveRequester.saveVaccinationReported(second, List.of());

		assertNotEquals(first.getVaccinationId(), second.getVaccinationId());
		assertEquals(List.of("08", "08"), goldenCvxCodes(2, "MDM-TWO-DATES"));
	}

	@Test
	void aResendOfTheSameShotUpdatesItAndKeepsOneGoldenRecord() throws Exception {
		String patientId = createPatient();
		VaccinationReported original = dose(patientId, "MDM-RESEND", "08", day(2021, 3, 4));
		saveRequester.saveVaccinationReported(original, List.of());
		letMdmFinishTheFirstShot();
		VaccinationReported resend = dose(patientId, "MDM-RESEND", "08", day(2021, 3, 4));
		saveRequester.saveVaccinationReported(resend, List.of());

		assertEquals(original.getVaccinationId(), resend.getVaccinationId());
		assertEquals(List.of("08"), goldenCvxCodes(1, "MDM-RESEND"));
	}

	/**
	 * MDM runs asynchronously after a save; a second shot saved before MDM has made the first shot's
	 * golden record would get a golden record of its own whatever the matching does.
	 */
	private static void letMdmFinishTheFirstShot() throws InterruptedException {
		Thread.sleep(3000);
	}

	/**
	 * Sorted CVX codes of the golden Immunizations carrying any of the order ids. Waits for MDM until
	 * the expected count shows up, then a little longer so extra or merged records would show.
	 */
	private List<String> goldenCvxCodes(int expected, String... orderIds) throws InterruptedException {
		long deadline = System.currentTimeMillis() + MDM_WAIT_MILLIS;
		List<String> codes = searchGoldenCvxCodes(orderIds);
		while (System.currentTimeMillis() < deadline && codes.size() < expected) {
			Thread.sleep(500);
			codes = searchGoldenCvxCodes(orderIds);
		}
		Thread.sleep(3000);
		return searchGoldenCvxCodes(orderIds);
	}

	private List<String> searchGoldenCvxCodes(String... orderIds) {
		IFhirResourceDao<Immunization> dao = daoRegistry.getResourceDao(Immunization.class);
		SystemRequestDetails details = requestTenantUtil.requestDetailsWithPartitionName(TENANT);
		List<String> codes = new ArrayList<>();
		List<String> seen = new ArrayList<>();
		for (String orderId : orderIds) {
			SearchParameterMap map = new SearchParameterMap();
			map.add("_tag", new TokenParam(FhirSaveRequester.GOLDEN_SYSTEM_TAG, FhirSaveRequester.GOLDEN_RECORD));
			map.add("identifier", new TokenParam(FILLER_SYSTEM, orderId));
			for (IBaseResource r : dao.search(map, details).getAllResources()) {
				if (seen.contains(r.getIdElement().getIdPart())) {
					continue;
				}
				seen.add(r.getIdElement().getIdPart());
				codes.add(((Immunization) r).getVaccineCode().getCodingFirstRep().getCode());
			}
		}
		Collections.sort(codes);
		return codes;
	}

	private String createPatient() {
		IFhirResourceDao<org.hl7.fhir.r4.model.Patient> dao = daoRegistry.getResourceDao(org.hl7.fhir.r4.model.Patient.class);
		org.hl7.fhir.r4.model.Patient patient = new org.hl7.fhir.r4.model.Patient();
		patient.addName().setFamily("MdmDose").addGiven("Test");
		return dao.create(patient, requestTenantUtil.requestDetailsWithPartitionName(TENANT)).getId().getIdPart();
	}

	/** A historical-style dose without a lot number, which is when the merge used to happen. */
	private VaccinationReported dose(String patientId, String filler, String cvx, Date administered) {
		VaccinationReported reported = new VaccinationReported();
		BusinessIdentifier fillerIdentifier = new BusinessIdentifier();
		fillerIdentifier.setType(BusinessIdentifier.FILLER_TYPE_VALUE);
		fillerIdentifier.setSystem(FILLER_SYSTEM);
		fillerIdentifier.setValue(filler);
		reported.addBusinessIdentifier(fillerIdentifier);
		PatientReported patient = new PatientReported();
		patient.setPatientId(patientId);
		reported.setPatientReported(patient);
		reported.setVaccineCvxCode(cvx);
		reported.setAdministeredDate(administered);
		reported.setReportedDate(new Date());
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
