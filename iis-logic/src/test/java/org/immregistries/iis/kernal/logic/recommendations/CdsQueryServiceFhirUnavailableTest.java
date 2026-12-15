package org.immregistries.iis.kernal.logic.recommendations;

import ca.uhn.fhir.rest.server.exceptions.InternalErrorException;
import ca.uhn.fhir.rest.server.exceptions.UnclassifiedServerFailureException;
import com.sun.net.httpserver.HttpServer;
import org.hl7.fhir.r4.model.OperationOutcome;
import org.immregistries.iis.kernal.mapping.mappers.fields.r4.BusinessIdentifierMapperR4;
import org.immregistries.iis.kernal.mapping.mappers.fields.r5.BusinessIdentifierMapperR5;
import org.immregistries.iis.kernal.mapping.mappers.resources.r4.ImmunizationEvaluationMapperR4;
import org.immregistries.iis.kernal.mapping.mappers.resources.r4.ImmunizationRecommendationMapperR4;
import org.immregistries.iis.kernal.mapping.mappers.resources.r5.ImmunizationEvaluationMapperR5;
import org.immregistries.iis.kernal.mapping.mappers.resources.r5.ImmunizationRecommendationMapperR5;
import org.immregistries.iis.kernal.model.IisPatient;
import org.immregistries.iis.kernal.model.VaccinationMaster;
import org.immregistries.iis.kernal.persisted.entities.Tenant;
import org.immregistries.iis.kernal.services.CodeMapManagerService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The FHIR $immds-forecast path (R4 and R5) when StepIntoCDSi, the default engine, cannot be reached: a normal
 * Parameters with an empty ImmunizationRecommendation and an informational OperationOutcome, never an error and never
 * a sample forecast.
 */
class CdsQueryServiceFhirUnavailableTest {

	private HttpServer server;
	private String stepBody;
	private CodeMapManagerService codeMapManagerService;

	@BeforeEach
	void startEngine() throws IOException {
		try (InputStream in = getClass().getResourceAsStream("/step/adult.txt")) {
			stepBody = new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", exchange -> {
			byte[] bytes = stepBody.getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(200, bytes.length);
			try (OutputStream out = exchange.getResponseBody()) {
				out.write(bytes);
			}
		});
		server.start();
		codeMapManagerService = new CodeMapManagerService(new DefaultResourceLoader());
	}

	@AfterEach
	void stopEngine() {
		server.stop(0);
	}

	private String url(String path) {
		return "http://127.0.0.1:" + server.getAddress().getPort() + path;
	}

	private CdsConnectionPropertiesService propertiesService() throws Exception {
		CdsConnectionProperties properties = new CdsConnectionProperties();
		properties.setDefault_connection("test-lonestar");
		properties.setDefault_ice_connection("test-ice");
		properties.setDefault_step_connection("test-step");
		CdsConnectionProperties.CdsConnection lonestar = new CdsConnectionProperties.CdsConnection();
		lonestar.setName("test-lonestar");
		lonestar.setUrl(url("/lonestar/forecast"));
		lonestar.setService(org.immregistries.vfa.connect.model.Service.LSVF);
		CdsConnectionProperties.CdsConnection step = new CdsConnectionProperties.CdsConnection();
		step.setName("test-step");
		step.setUrl(url("/step/forecast"));
		step.setAdapter("step");
		properties.getConnections().add(lonestar);
		properties.getConnections().add(step);
		CdsConnectionPropertiesService propertiesService = new CdsConnectionPropertiesService();
		set(propertiesService, "cdsConnectionProperties", properties);
		return propertiesService;
	}

	private CdsQueryServiceR4 serviceR4() throws Exception {
		CdsQueryServiceR4 service = new CdsQueryServiceR4();
		set(service, "codeMapManagerService", codeMapManagerService);
		set(service, "cdsConnectionPropertiesService", propertiesService());
		ImmunizationRecommendationMapperR4 recommendationMapper = new ImmunizationRecommendationMapperR4();
		set(recommendationMapper, "codeMapManagerService", codeMapManagerService);
		set(recommendationMapper, "businessIdentifierMapper", new BusinessIdentifierMapperR4());
		set(service, "immunizationRecommendationMapperR4", recommendationMapper);
		ImmunizationEvaluationMapperR4 evaluationMapper = new ImmunizationEvaluationMapperR4();
		set(evaluationMapper, "codeMapManagerService", codeMapManagerService);
		set(service, "immunizationEvaluationMapperR4", evaluationMapper);
		return service;
	}

	private CdsQueryServiceR5 serviceR5() throws Exception {
		CdsQueryServiceR5 service = new CdsQueryServiceR5();
		set(service, "codeMapManagerService", codeMapManagerService);
		set(service, "cdsConnectionPropertiesService", propertiesService());
		ImmunizationRecommendationMapperR5 recommendationMapper = new ImmunizationRecommendationMapperR5();
		set(recommendationMapper, "codeMapManagerService", codeMapManagerService);
		set(recommendationMapper, "businessIdentifierMapper", new BusinessIdentifierMapperR5());
		set(service, "immunizationRecommendationMapperR5", recommendationMapper);
		ImmunizationEvaluationMapperR5 evaluationMapper = new ImmunizationEvaluationMapperR5();
		set(service, "immunizationEvaluationMapperR5", evaluationMapper);
		return service;
	}

	private static void set(Object target, String fieldName, Object value) throws Exception {
		Class<?> type = target.getClass();
		while (type != null) {
			try {
				Field field = type.getDeclaredField(fieldName);
				field.setAccessible(true);
				field.set(target, value);
				return;
			} catch (NoSuchFieldException e) {
				type = type.getSuperclass();
			}
		}
		throw new NoSuchFieldException(fieldName);
	}

	private static Date date(String yyyymmdd) throws Exception {
		return new SimpleDateFormat("yyyyMMdd").parse(yyyymmdd);
	}

	private static IisPatient patient() throws Exception {
		IisPatient patient = new IisPatient();
		patient.setBirthDate(date("19560301"));
		patient.setSex("M");
		return patient;
	}

	private static List<VaccinationMaster> adultHistory() throws Exception {
		List<VaccinationMaster> list = new ArrayList<>();
		for (String[] dose : new String[][]{{"187", "20250101"}, {"216", "20240101"}, {"113", "20200101"}}) {
			VaccinationMaster vaccination = new VaccinationMaster();
			vaccination.setVaccineCvxCode(dose[0]);
			vaccination.setAdministeredDate(date(dose[1]));
			list.add(vaccination);
		}
		return list;
	}

	private static Tenant tenant(String name) {
		Tenant tenant = new Tenant();
		tenant.setOrganizationName(name);
		return tenant;
	}

	private static void assertInformationalUnavailable(OperationOutcome outcome) {
		assertEquals(1, outcome.getIssue().size());
		OperationOutcome.OperationOutcomeIssueComponent issue = outcome.getIssueFirstRep();
		assertEquals(OperationOutcome.IssueSeverity.INFORMATION, issue.getSeverity());
		assertTrue(issue.getDiagnostics().startsWith("Evaluation and forecast not returned"), issue.getDiagnostics());
	}

	@Test
	void r4ReturnsAnEmptyRecommendationAndAnInformationalOutcomeWhenStepIsUnreachable() throws Exception {
		CdsQueryServiceR4 service = serviceR4();
		server.stop(0);

		org.hl7.fhir.r4.model.Parameters out = service.queryCds(tenant("AART TEST"), date("20261210"), patient(), adultHistory());

		org.hl7.fhir.r4.model.ImmunizationRecommendation recommendation =
			(org.hl7.fhir.r4.model.ImmunizationRecommendation) out.getParameter("recommendation").getResource();
		assertNotNull(recommendation);
		assertTrue(recommendation.getRecommendation().isEmpty(), "no forecast rows, and no sample");
		assertTrue(out.getParameters("evaluation").isEmpty(), "no dose evaluations without an engine");
		OperationOutcome outcome = (OperationOutcome) out.getParameter("outcome").getResource();
		assertInformationalUnavailable(outcome);
	}

	@Test
	void r5ReturnsAnEmptyRecommendationAndAnInformationalOutcomeWhenStepIsUnreachable() throws Exception {
		CdsQueryServiceR5 service = serviceR5();
		server.stop(0);

		org.hl7.fhir.r5.model.Parameters out = service.queryCds(tenant("AART TEST"), date("20261210"), patient(), adultHistory());

		org.hl7.fhir.r5.model.ImmunizationRecommendation recommendation =
			(org.hl7.fhir.r5.model.ImmunizationRecommendation) out.getParameter("recommendation").getResource();
		assertNotNull(recommendation);
		assertTrue(recommendation.getRecommendation().isEmpty(), "no forecast rows, and no sample");
		assertTrue(out.getParameters("evaluation").isEmpty(), "no dose evaluations without an engine");
		org.hl7.fhir.r5.model.OperationOutcome outcome = (org.hl7.fhir.r5.model.OperationOutcome) out.getParameter("outcome").getResource();
		assertEquals(1, outcome.getIssue().size());
		assertEquals(org.hl7.fhir.r5.model.OperationOutcome.IssueSeverity.INFORMATION, outcome.getIssueFirstRep().getSeverity());
		assertTrue(outcome.getIssueFirstRep().getDiagnostics().startsWith("Evaluation and forecast not returned"),
			outcome.getIssueFirstRep().getDiagnostics());
	}

	@Test
	void r4HasNoOutcomeWhenStepAnswers() throws Exception {
		List<VaccinationMaster> history = adultHistory();

		org.hl7.fhir.r4.model.Parameters out = serviceR4().queryCds(tenant("AART TEST"), date("20261210"), patient(), history);

		assertTrue(out.getParameters("outcome").isEmpty());
		org.hl7.fhir.r4.model.ImmunizationRecommendation recommendation =
			(org.hl7.fhir.r4.model.ImmunizationRecommendation) out.getParameter("recommendation").getResource();
		assertFalse(recommendation.getRecommendation().isEmpty(), "Step forecast rows expected");
	}

	@Test
	void r5HasNoOutcomeWhenStepAnswers() throws Exception {
		org.hl7.fhir.r5.model.Parameters out = serviceR5().queryCds(tenant("AART TEST"), date("20261210"), patient(), adultHistory());

		assertTrue(out.getParameters("outcome").isEmpty());
		org.hl7.fhir.r5.model.ImmunizationRecommendation recommendation =
			(org.hl7.fhir.r5.model.ImmunizationRecommendation) out.getParameter("recommendation").getResource();
		assertFalse(recommendation.getRecommendation().isEmpty(), "Step forecast rows expected");
	}

	// --- $immds-forecast (queryCdsOrFail): an engine that is down or fails is an error response, never a forecast ---

	@Test
	void r4OrFailGivesA503ErrorOutcomeAndNoRecommendationWhenStepIsUnreachable() throws Exception {
		CdsQueryServiceR4 service = serviceR4();
		server.stop(0);

		UnclassifiedServerFailureException e = assertThrows(UnclassifiedServerFailureException.class,
			() -> service.queryCdsOrFail(tenant("AART TEST"), date("20261210"), patient(), adultHistory()));

		assertEquals(503, e.getStatusCode());
		OperationOutcome outcome = (OperationOutcome) e.getOperationOutcome();
		assertNotNull(outcome, "the error body is an OperationOutcome");
		assertEquals(1, outcome.getIssue().size());
		assertEquals(OperationOutcome.IssueSeverity.ERROR, outcome.getIssueFirstRep().getSeverity());
		assertEquals(OperationOutcome.IssueType.TRANSIENT, outcome.getIssueFirstRep().getCode());
		assertTrue(outcome.getIssueFirstRep().getDiagnostics().startsWith("Evaluation and forecast not returned"),
			outcome.getIssueFirstRep().getDiagnostics());
		assertTrue(outcome.getIssueFirstRep().getDiagnostics().contains("No recommendation or evaluation was produced"));
	}

	@Test
	void r5OrFailGivesA503ErrorOutcomeAndNoRecommendationWhenStepIsUnreachable() throws Exception {
		CdsQueryServiceR5 service = serviceR5();
		server.stop(0);

		UnclassifiedServerFailureException e = assertThrows(UnclassifiedServerFailureException.class,
			() -> service.queryCdsOrFail(tenant("AART TEST"), date("20261210"), patient(), adultHistory()));

		assertEquals(503, e.getStatusCode());
		org.hl7.fhir.r5.model.OperationOutcome outcome = (org.hl7.fhir.r5.model.OperationOutcome) e.getOperationOutcome();
		assertNotNull(outcome, "the error body is an OperationOutcome");
		assertEquals(1, outcome.getIssue().size());
		assertEquals(org.hl7.fhir.r5.model.OperationOutcome.IssueSeverity.ERROR, outcome.getIssueFirstRep().getSeverity());
		assertEquals(org.hl7.fhir.r5.model.OperationOutcome.IssueType.TRANSIENT, outcome.getIssueFirstRep().getCode());
		assertTrue(outcome.getIssueFirstRep().getDiagnostics().startsWith("Evaluation and forecast not returned"),
			outcome.getIssueFirstRep().getDiagnostics());
	}

	@Test
	void orFailGivesA503WhenStepAnswersWithAnError() throws Exception {
		server.removeContext("/");
		server.createContext("/", exchange -> {
			exchange.sendResponseHeaders(500, -1);
			exchange.close();
		});

		UnclassifiedServerFailureException e = assertThrows(UnclassifiedServerFailureException.class,
			() -> serviceR4().queryCdsOrFail(tenant("AART TEST"), date("20261210"), patient(), adultHistory()));

		assertEquals(503, e.getStatusCode());
		assertNotNull(e.getOperationOutcome());
	}

	@Test
	void r4OrFailGivesA500ErrorOutcomeForAnUnexpectedFailure() throws Exception {
		CdsQueryServiceR4 service = serviceR4();
		set(service, "immunizationRecommendationMapperR4", null);

		InternalErrorException e = assertThrows(InternalErrorException.class,
			() -> service.queryCdsOrFail(tenant("AART TEST"), date("20261210"), patient(), adultHistory()));

		assertEquals(500, e.getStatusCode());
		OperationOutcome outcome = (OperationOutcome) e.getOperationOutcome();
		assertNotNull(outcome);
		assertEquals(OperationOutcome.IssueSeverity.ERROR, outcome.getIssueFirstRep().getSeverity());
		assertEquals(OperationOutcome.IssueType.EXCEPTION, outcome.getIssueFirstRep().getCode());
		assertTrue(outcome.getIssueFirstRep().getDiagnostics().contains("No recommendation or evaluation was produced"));
	}

	@Test
	void r4OrFailIsUnchangedWhenStepAnswers() throws Exception {
		org.hl7.fhir.r4.model.Parameters expected = serviceR4().queryCds(tenant("AART TEST"), date("20261210"), patient(), adultHistory());
		org.hl7.fhir.r4.model.Parameters out = serviceR4().queryCdsOrFail(tenant("AART TEST"), date("20261210"), patient(), adultHistory());

		assertTrue(out.getParameters("outcome").isEmpty());
		org.hl7.fhir.r4.model.ImmunizationRecommendation recommendation =
			(org.hl7.fhir.r4.model.ImmunizationRecommendation) out.getParameter("recommendation").getResource();
		org.hl7.fhir.r4.model.ImmunizationRecommendation expectedRecommendation =
			(org.hl7.fhir.r4.model.ImmunizationRecommendation) expected.getParameter("recommendation").getResource();
		assertFalse(recommendation.getRecommendation().isEmpty(), "Step forecast rows expected");
		assertEquals(expectedRecommendation.getRecommendation().size(), recommendation.getRecommendation().size());
		assertEquals(expected.getParameters("evaluation").size(), out.getParameters("evaluation").size());
		assertEquals(expected.getParameter().size(), out.getParameter().size());
	}

	@Test
	void r5OrFailIsUnchangedWhenStepAnswers() throws Exception {
		org.hl7.fhir.r5.model.Parameters expected = serviceR5().queryCds(tenant("AART TEST"), date("20261210"), patient(), adultHistory());
		org.hl7.fhir.r5.model.Parameters out = serviceR5().queryCdsOrFail(tenant("AART TEST"), date("20261210"), patient(), adultHistory());

		assertTrue(out.getParameters("outcome").isEmpty());
		org.hl7.fhir.r5.model.ImmunizationRecommendation recommendation =
			(org.hl7.fhir.r5.model.ImmunizationRecommendation) out.getParameter("recommendation").getResource();
		org.hl7.fhir.r5.model.ImmunizationRecommendation expectedRecommendation =
			(org.hl7.fhir.r5.model.ImmunizationRecommendation) expected.getParameter("recommendation").getResource();
		assertFalse(recommendation.getRecommendation().isEmpty(), "Step forecast rows expected");
		assertEquals(expectedRecommendation.getRecommendation().size(), recommendation.getRecommendation().size());
		assertEquals(expected.getParameters("evaluation").size(), out.getParameters("evaluation").size());
		assertEquals(expected.getParameter().size(), out.getParameter().size());
	}
}
