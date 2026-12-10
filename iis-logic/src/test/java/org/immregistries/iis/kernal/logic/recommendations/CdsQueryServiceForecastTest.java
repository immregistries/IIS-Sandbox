package org.immregistries.iis.kernal.logic.recommendations;

import com.sun.net.httpserver.HttpServer;
import org.hl7.fhir.instance.model.api.IAnyResource;
import org.hl7.fhir.instance.model.api.IBaseParameters;
import org.immregistries.iis.kernal.model.IisPatient;
import org.immregistries.iis.kernal.model.VaccinationMaster;
import org.immregistries.iis.kernal.persisted.entities.Tenant;
import org.immregistries.iis.kernal.services.CodeMapManagerService;
import org.immregistries.vfa.connect.model.ForecastActual;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import java.io.IOException;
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
 * The CDS call behind the evaluation and forecast in a Z42: a reachable engine returns forecast and dose evaluation,
 * and an engine that is down or not configured is reported as unavailable instead of silently returning nothing.
 */
class CdsQueryServiceForecastTest {

	/** LoneStar text-format answer for a child born 01/15/2024 with one MMR (CVX 03) given 03/15/2024. */
	private static final String LONESTAR_TEXT = String.join("\n",
		"Lone Star Vaccine Forecaster",
		"",
		"VACCINATIONS RECOMMENDED 12/07/2026",
		"Forecasting HepB status not complete dose 1 due 01/15/2024 valid 01/15/2024 overdue 02/12/2024 finished 01/15/2224",
		"Forecasting DTaP status not complete dose 1 due 03/15/2024 valid 02/26/2024 overdue 04/15/2024 finished 01/15/2174",
		"Forecasting MMR status not complete dose 1 due 01/15/2025 valid 01/15/2025 overdue 05/15/2025 finished 01/15/2074",
		"",
		"EVALUATION",
		"Vaccination #1: MMR given 03/15/2024 is an invalid MMR dose 1 because MMR given 03/15/2024 is invalid before valid date. Dose 1 valid at 1 year of age, 01/15/2025.",
		"");

	private HttpServer server;
	private final AtomicReference<String> lastQuery = new AtomicReference<>();
	private volatile int status = 200;
	private volatile String body = LONESTAR_TEXT;

	private CodeMapManagerService codeMapManagerService;

	@BeforeEach
	void startEngine() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/lonestar/forecast", exchange -> {
			lastQuery.set(exchange.getRequestURI().getQuery());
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

	private String engineUrl() {
		return "http://127.0.0.1:" + server.getAddress().getPort() + "/lonestar/forecast";
	}

	private CdsQueryService<IAnyResource, IBaseParameters> service(String url) throws Exception {
		CdsConnectionProperties properties = new CdsConnectionProperties();
		properties.setDefault_connection("test-lonestar");
		properties.setDefault_ice_connection("test-ice");
		CdsConnectionProperties.CdsConnection lonestar = new CdsConnectionProperties.CdsConnection();
		lonestar.setName("test-lonestar");
		lonestar.setUrl(url);
		lonestar.setService(org.immregistries.vfa.connect.model.Service.LSVF);
		CdsConnectionProperties.CdsConnection ice = new CdsConnectionProperties.CdsConnection();
		ice.setName("test-ice");
		ice.setUrl("");
		ice.setService(org.immregistries.vfa.connect.model.Service.ICE);
		properties.getConnections().add(lonestar);
		properties.getConnections().add(ice);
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
		patient.setBirthDate(date("20240115"));
		patient.setSex("F");
		return patient;
	}

	private static List<VaccinationMaster> mmr() throws Exception {
		VaccinationMaster vaccination = new VaccinationMaster();
		vaccination.setVaccineCvxCode("03");
		vaccination.setAdministeredDate(date("20240315"));
		List<VaccinationMaster> list = new ArrayList<>();
		list.add(vaccination);
		return list;
	}

	/** A tenant that asks for LoneStar, so these tests exercise the LoneStar connector (StepIntoCDSi is the default). */
	private static Tenant tenant() {
		Tenant tenant = new Tenant();
		tenant.setOrganizationName("AART LoneStar");
		return tenant;
	}

	@Test
	void aReachableEngineReturnsForecastAndDoseEvaluation() throws Exception {
		List<VaccinationMaster> vaccinations = mmr();

		CdsForecastResult result = service(engineUrl()).forecast(patient(), vaccinations, tenant(), date("20261207"));

		assertFalse(result.isEngineUnavailable(), result.getFailureReason());
		List<ForecastActual> forecasts = result.getForecastActualList();
		assertNotNull(forecasts);
		assertFalse(forecasts.isEmpty(), "forecast rows expected");
		assertNotNull(vaccinations.get(0).getTestEvent());
		assertNotNull(vaccinations.get(0).getTestEvent().getEvaluationActualList(), "dose evaluation expected");
		assertFalse(vaccinations.get(0).getTestEvent().getEvaluationActualList().isEmpty());
		assertTrue(lastQuery.get().contains("patientDob=20240115"), lastQuery.get());
		assertTrue(lastQuery.get().contains("vaccineCvx1=3") || lastQuery.get().contains("vaccineCvx1=03"), lastQuery.get());
	}

	@Test
	void anEngineErrorIsReportedAsUnavailable() throws Exception {
		status = 500;
		body = "error";

		CdsForecastResult result = service(engineUrl()).forecast(patient(), mmr(), tenant(), date("20261207"));

		assertTrue(result.isEngineUnavailable());
		assertEquals(engineUrl(), result.getEngineUrl());
		assertTrue(result.unavailableNoticeText().startsWith("Evaluation and forecast not returned"), result.unavailableNoticeText());
	}

	@Test
	void anUnreachableEngineIsReportedAsUnavailable() throws Exception {
		int closedPort;
		try (java.net.ServerSocket socket = new java.net.ServerSocket(0)) {
			closedPort = socket.getLocalPort();
		}
		String url = "http://127.0.0.1:" + closedPort + "/lonestar/forecast";

		CdsForecastResult result = service(url).forecast(patient(), mmr(), tenant(), date("20261207"));

		assertTrue(result.isEngineUnavailable());
		assertNotNull(result.getFailureReason());
	}

	@Test
	void aMissingEngineUrlIsReportedAsUnavailable() throws Exception {
		CdsForecastResult result = service("").forecast(patient(), mmr(), tenant(), date("20261207"));

		assertTrue(result.isEngineUnavailable());
		assertEquals("no CDS engine URL configured", result.getFailureReason());
	}

	@Test
	void doForecastStillReturnsTheForecastList() throws Exception {
		List<ForecastActual> forecasts = service(engineUrl()).doForecast(patient(), mmr(), tenant(), date("20261207"));

		assertNotNull(forecasts);
		assertFalse(forecasts.isEmpty());
	}
}
