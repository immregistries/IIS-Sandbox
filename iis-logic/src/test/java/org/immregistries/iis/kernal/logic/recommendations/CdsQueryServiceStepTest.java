package org.immregistries.iis.kernal.logic.recommendations;

import com.sun.net.httpserver.HttpServer;
import org.hl7.fhir.instance.model.api.IAnyResource;
import org.hl7.fhir.instance.model.api.IBaseParameters;
import org.immregistries.iis.kernal.enums.ProcessingFlavor;
import org.immregistries.iis.kernal.model.IisPatient;
import org.immregistries.iis.kernal.model.VaccinationMaster;
import org.immregistries.iis.kernal.persisted.entities.Tenant;
import org.immregistries.iis.kernal.services.CodeMapManagerService;
import org.immregistries.vfa.connect.model.Admin;
import org.immregistries.vfa.connect.model.EvaluationActual;
import org.immregistries.vfa.connect.model.ForecastActual;
import org.immregistries.vfa.connect.model.VaccineGroup;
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
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * StepIntoCDSi, through the IIS's Step adapter, is the default forecast engine. A tenant gets LoneStar only when its
 * name carries the LoneStar flavor, and ICE only when its name carries the Ice flavor. The engine is a local server
 * that answers with a captured Step response.
 */
class CdsQueryServiceStepTest {

	private HttpServer server;
	private final AtomicReference<String> lastPath = new AtomicReference<>();
	private final AtomicReference<String> lastQuery = new AtomicReference<>();
	private volatile int status = 200;
	private volatile String stepBody;
	private CodeMapManagerService codeMapManagerService;

	@BeforeEach
	void startEngine() throws IOException {
		try (InputStream in = getClass().getResourceAsStream("/step/adult.txt")) {
			stepBody = new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", exchange -> {
			lastPath.set(exchange.getRequestURI().getPath());
			lastQuery.set(exchange.getRequestURI().getQuery());
			String body = exchange.getRequestURI().getPath().startsWith("/step") ? stepBody : "Lone Star Vaccine Forecaster\n";
			byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(status, bytes.length);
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

	private CdsQueryService<IAnyResource, IBaseParameters> service() throws Exception {
		CdsConnectionProperties properties = new CdsConnectionProperties();
		properties.setDefault_connection("test-lonestar");
		properties.setDefault_ice_connection("test-ice");
		properties.setDefault_step_connection("test-step");
		CdsConnectionProperties.CdsConnection lonestar = new CdsConnectionProperties.CdsConnection();
		lonestar.setName("test-lonestar");
		lonestar.setUrl(url("/lonestar/forecast"));
		lonestar.setService(org.immregistries.vfa.connect.model.Service.LSVF);
		CdsConnectionProperties.CdsConnection ice = new CdsConnectionProperties.CdsConnection();
		ice.setName("test-ice");
		ice.setUrl("");
		ice.setService(org.immregistries.vfa.connect.model.Service.ICE);
		CdsConnectionProperties.CdsConnection step = new CdsConnectionProperties.CdsConnection();
		step.setName("test-step");
		step.setUrl(url("/step/forecast"));
		step.setAdapter("step");
		properties.getConnections().add(lonestar);
		properties.getConnections().add(ice);
		properties.getConnections().add(step);
		CdsConnectionPropertiesService propertiesService = new CdsConnectionPropertiesService();
		set(propertiesService, "cdsConnectionProperties", properties);

		CdsQueryService<IAnyResource, IBaseParameters> service = new CdsQueryService<IAnyResource, IBaseParameters>() {
			@Override
			public IAnyResource queryCds(Tenant tenant, Date date, IisPatient iisPatient) {
				return null;
			}

			@Override
			public IBaseParameters queryCds(Tenant tenant, Date date, IisPatient iisPatient, List<? extends org.immregistries.iis.kernal.model.IisVaccination> iisVaccinationList) {
				return null;
			}
		};
		set(service, "codeMapManagerService", codeMapManagerService);
		set(service, "cdsConnectionPropertiesService", propertiesService);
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

	private static VaccinationMaster vaccination(String cvx, String given) throws Exception {
		VaccinationMaster vaccination = new VaccinationMaster();
		vaccination.setVaccineCvxCode(cvx);
		vaccination.setAdministeredDate(date(given));
		return vaccination;
	}

	/** The vaccinations in the captured adult fixture, in the order they were sent. */
	private static List<VaccinationMaster> adultHistory() throws Exception {
		List<VaccinationMaster> list = new ArrayList<>();
		list.add(vaccination("187", "20250101"));
		list.add(vaccination("216", "20240101"));
		list.add(vaccination("113", "20200101"));
		list.add(vaccination("150", "20261001"));
		return list;
	}

	private static Tenant tenant(String name) {
		Tenant tenant = new Tenant();
		tenant.setOrganizationName(name);
		return tenant;
	}

	@Test
	void aStepTenantGetsForecastAndEvaluationFromStep() throws Exception {
		List<VaccinationMaster> history = adultHistory();

		CdsForecastResult result = service().forecast(patient(), history, tenant("AART Step"), date("20261210"));

		assertFalse(result.isEngineUnavailable(), result.getFailureReason());
		assertEquals("/step/forecast", lastPath.get());
		assertTrue(lastQuery.get().contains("resultFormat=text"), lastQuery.get());
		assertTrue(lastQuery.get().contains("vaccineCvx2=216"), "PCV20 is sent even though the connector library lacks it: " + lastQuery.get());
		List<ForecastActual> forecasts = result.getForecastActualList();
		ForecastActual zoster = forecasts.stream()
			.filter(f -> f.getVaccineGroup().getVaccineGroupId() == VaccineGroup.ID_SHINGRIX_ZOSTER).findFirst().orElseThrow();
		assertEquals(Admin.OVERDUE, zoster.getAdmin());
		for (VaccinationMaster vaccination : history) {
			assertNotNull(vaccination.getTestEvent().getEvaluationActualList(), vaccination.getVaccineCvxCode());
		}
		EvaluationActual pcv20 = history.get(1).getTestEvent().getEvaluationActualList().get(0);
		assertEquals("Y", pcv20.getDoseValid());
		assertEquals("152", pcv20.getVaccineCvx());
	}

	@Test
	void aTenantWithNoEngineFlavorUsesStep() throws Exception {
		CdsForecastResult result = service().forecast(patient(), adultHistory(), tenant("AART TEST"), date("20261210"));

		assertFalse(result.isEngineUnavailable(), result.getFailureReason());
		assertEquals("/step/forecast", lastPath.get());
	}

	@Test
	void aLoneStarTenantUsesLoneStar() throws Exception {
		service().forecast(patient(), adultHistory(), tenant("AART LoneStar"), date("20261210"));

		assertEquals("/lonestar/forecast", lastPath.get());
	}

	@Test
	void theLoneStarFlavorIsAWholeWordInTheTenantName() {
		assertTrue(ProcessingFlavor.getProcessingStyle("Clinic LoneStar").contains(ProcessingFlavor.LONESTAR));
		assertTrue(ProcessingFlavor.getProcessingStyle("LoneStar Clinic").contains(ProcessingFlavor.LONESTAR));
		assertTrue(ProcessingFlavor.getProcessingStyle("clinic_lonestar_test").contains(ProcessingFlavor.LONESTAR));
		// Known limit of the shared flavor matching: a tenant named exactly the keyword, or joined with a hyphen,
		// does not carry the flavor (the exact-name match is commented out in ProcessingFlavor).
		assertFalse(ProcessingFlavor.getProcessingStyle("LoneStar").contains(ProcessingFlavor.LONESTAR));
		assertFalse(ProcessingFlavor.getProcessingStyle("AART-LoneStar").contains(ProcessingFlavor.LONESTAR));
	}

	@Test
	void theLoneStarFlavorWinsOverTheStepFlavor() throws Exception {
		service().forecast(patient(), adultHistory(), tenant("AART Step LoneStar"), date("20261210"));

		assertEquals("/lonestar/forecast", lastPath.get());
	}

	@Test
	void iceWinsOverTheLoneStarFlavor() throws Exception {
		CdsForecastResult result = service().forecast(patient(), adultHistory(), tenant("AART Ice LoneStar"), date("20261210"));

		assertTrue(result.isEngineUnavailable());
		assertEquals("no CDS engine URL configured", result.getFailureReason());
		assertEquals(null, lastPath.get());
	}

	@Test
	void iceWinsWhenATenantCarriesBothFlavors() throws Exception {
		CdsForecastResult result = service().forecast(patient(), adultHistory(), tenant("AART Ice Step"), date("20261210"));

		assertTrue(result.isEngineUnavailable());
		assertEquals("no CDS engine URL configured", result.getFailureReason());
	}

	@Test
	void aStepErrorIsReportedAsUnavailable() throws Exception {
		status = 500;

		CdsForecastResult result = service().forecast(patient(), adultHistory(), tenant("AART Step"), date("20261210"));

		assertTrue(result.isEngineUnavailable());
		assertTrue(result.getFailureReason().contains("HTTP 500"), result.getFailureReason());
	}

	@Test
	void anUnreachableStepIsReportedAsUnavailableAndDoesNotFallBackToLoneStar() throws Exception {
		server.stop(0);

		CdsForecastResult result = service().forecast(patient(), adultHistory(), tenant("AART TEST"), date("20261210"));

		assertTrue(result.isEngineUnavailable());
		assertEquals(null, result.getForecastActualList());
		assertTrue(result.getEngineUrl().endsWith("/step/forecast"), result.getEngineUrl());
		assertTrue(result.unavailableNoticeText().contains("could not be reached"), result.unavailableNoticeText());
	}

	@Test
	void anAnswerThatIsNotStepIsReportedAsUnavailable() throws Exception {
		stepBody = "<html><body>Proxy error</body></html>";

		CdsForecastResult result = service().forecast(patient(), adultHistory(), tenant("AART Step"), date("20261210"));

		assertTrue(result.isEngineUnavailable());
		assertTrue(result.getFailureReason().contains("not a Step text forecast"), result.getFailureReason());
	}
}
