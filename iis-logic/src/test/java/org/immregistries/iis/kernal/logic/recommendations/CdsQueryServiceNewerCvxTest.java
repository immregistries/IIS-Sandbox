package org.immregistries.iis.kernal.logic.recommendations;

import com.sun.net.httpserver.HttpServer;
import org.hl7.fhir.instance.model.api.IAnyResource;
import org.hl7.fhir.instance.model.api.IBaseParameters;
import org.immregistries.iis.kernal.model.IisPatient;
import org.immregistries.iis.kernal.model.VaccinationMaster;
import org.immregistries.iis.kernal.persisted.entities.Tenant;
import org.immregistries.iis.kernal.services.CodeMapManagerService;
import org.immregistries.vfa.connect.model.Event;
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
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Doses with CVX codes newer than the forecast connector library's own list (PCV15/PCV20 215/216, the 2023+ COVID-19
 * codes and the RSV codes in the 300s) must still reach LoneStar and ICE. The library returns no event for those codes,
 * and without one LoneStar never receives the dose and ICE fails to build its request.
 */
class CdsQueryServiceNewerCvxTest {

	/** LoneStar text answer that evaluates the first dose sent. */
	private static final String LONESTAR_TEXT = String.join("\n",
		"Lone Star Vaccine Forecaster",
		"",
		"VACCINATIONS RECOMMENDED 12/14/2026",
		"Forecasting Zoster status not complete dose 1 due 03/01/2006 valid 03/01/2006 overdue 03/01/2006 finished 03/01/2156",
		"",
		"EVALUATION",
		"Vaccination #1: Pneumo given 01/01/2024 is a valid Pneumo dose 1.",
		"");

	private HttpServer server;
	private final AtomicReference<String> lonestarQuery = new AtomicReference<>();
	private final AtomicReference<String> iceBody = new AtomicReference<>();
	private CodeMapManagerService codeMapManagerService;

	@BeforeEach
	void startEngines() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/lonestar/forecast", exchange -> {
			lonestarQuery.set(exchange.getRequestURI().getQuery());
			byte[] bytes = LONESTAR_TEXT.getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(200, bytes.length);
			try (OutputStream out = exchange.getResponseBody()) {
				out.write(bytes);
			}
		});
		server.createContext("/ice/evaluate", exchange -> {
			iceBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
			byte[] bytes = "not an ICE answer".getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(500, bytes.length);
			try (OutputStream out = exchange.getResponseBody()) {
				out.write(bytes);
			}
		});
		server.start();
		codeMapManagerService = new CodeMapManagerService(new DefaultResourceLoader());
	}

	@AfterEach
	void stopEngines() {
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
		ice.setUrl(url("/ice/evaluate"));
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

	/** A 70-year-old test patient, so PCV20, RSV and COVID-19 doses are all expected. */
	private static IisPatient adult() throws Exception {
		IisPatient patient = new IisPatient();
		patient.setBirthDate(date("19560301"));
		patient.setSex("F");
		return patient;
	}

	private static VaccinationMaster vaccination(String cvx, String given) throws Exception {
		VaccinationMaster vaccination = new VaccinationMaster();
		vaccination.setVaccineCvxCode(cvx);
		vaccination.setAdministeredDate(date(given));
		return vaccination;
	}

	/** PCV20 (216), RSV (305), COVID-19 2024-2025 (309) and Td (113). Only Td is in the connector library's list. */
	private static List<VaccinationMaster> history() throws Exception {
		List<VaccinationMaster> list = new ArrayList<>();
		list.add(vaccination("216", "20240101"));
		list.add(vaccination("305", "20250901"));
		list.add(vaccination("309", "20251001"));
		list.add(vaccination("113", "20200101"));
		return list;
	}

	private static Tenant tenant(String name) {
		Tenant tenant = new Tenant();
		tenant.setOrganizationName(name);
		return tenant;
	}

	@Test
	void theConnectorLibraryDoesNotKnowTheNewerCodes() {
		// Documents why the IIS fills in the event itself; if a connector release adds these, this test shows it.
		assertNull(Event.getEvent(215));
		assertNull(Event.getEvent(216));
		assertNull(Event.getEvent(305));
		assertNull(Event.getEvent(309));
		assertNotNull(Event.getEvent(113));
	}

	@Test
	void aLoneStarTenantSendsEveryDoseIncludingNewerCodes() throws Exception {
		CdsForecastResult result = service().forecast(adult(), history(), tenant("AART LoneStar"), date("20261214"));

		String query = lonestarQuery.get();
		assertNotNull(query, "LoneStar was not called");
		assertTrue(query.contains("vaccineCvx1=216"), "PCV20 missing from the LoneStar request: " + query);
		assertTrue(query.contains("vaccineCvx2=305"), "RSV missing from the LoneStar request: " + query);
		assertTrue(query.contains("vaccineCvx3=309"), "COVID-19 missing from the LoneStar request: " + query);
		assertTrue(query.contains("vaccineCvx4=113"), "Td missing from the LoneStar request: " + query);
		assertFalse(result.isEngineUnavailable(), result.getFailureReason());
	}

	@Test
	void aLoneStarEvaluationOfANewerCodeDoseIsMatchedToThatDose() throws Exception {
		List<VaccinationMaster> history = history();

		CdsForecastResult result = service().forecast(adult(), history, tenant("AART LoneStar"), date("20261214"));

		assertFalse(result.isEngineUnavailable(), result.getFailureReason());
		assertNotNull(history.get(0).getTestEvent().getEvaluationActualList());
		assertEquals(1, history.get(0).getTestEvent().getEvaluationActualList().size());
		assertEquals("Y", history.get(0).getTestEvent().getEvaluationActualList().get(0).getDoseValid());
	}

	@Test
	void anIceTenantSendsEveryDoseIncludingNewerCodes() throws Exception {
		service().forecast(adult(), history(), tenant("AART Ice"), date("20261214"));

		String envelope = iceBody.get();
		assertNotNull(envelope, "ICE was not called: the request could not be built");
		int start = envelope.indexOf("<base64EncodedPayload>") + "<base64EncodedPayload>".length();
		int end = envelope.indexOf("</base64EncodedPayload>", start);
		String body = new String(Base64.getDecoder().decode(envelope.substring(start, end).trim()), StandardCharsets.UTF_8);
		for (String cvx : new String[] {"216", "305", "309", "113"}) {
			assertTrue(body.contains("substanceCode code=\"" + cvx + "\""), "CVX " + cvx + " missing from the ICE request");
		}
	}
}
