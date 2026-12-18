package org.immregistries.iis.kernal.logic.step;

import org.immregistries.vfa.connect.ConnectorInterface;
import org.immregistries.vfa.connect.model.EventType;
import org.immregistries.vfa.connect.model.ForecastActual;
import org.immregistries.vfa.connect.model.SoftwareResult;
import org.immregistries.vfa.connect.model.SoftwareResultStatus;
import org.immregistries.vfa.connect.model.TestCase;
import org.immregistries.vfa.connect.model.TestEvent;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.time.Duration;
import java.util.List;

/**
 * Forecast connector for StepIntoCDSi. It calls Step's plain-text GET forecast endpoint (the same query parameters
 * LoneStar takes) and reads Step's own output with {@link StepForecastParser}, so Step does not have to imitate
 * LoneStar's wording. Step's FHIR $immds-forecast is not used because it does not return dose evaluations.
 */
public class StepForecastConnector implements ConnectorInterface {

	/** Value of {@code iis.cds.connections[].adapter} that selects this connector. */
	public static final String ADAPTER = "step";

	private static final Duration TIMEOUT = Duration.ofSeconds(30);
	private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
		.connectTimeout(Duration.ofSeconds(10))
		.followRedirects(HttpClient.Redirect.NORMAL)
		.build();

	private final String serviceUrl;
	private boolean logText = false;

	public StepForecastConnector(String serviceUrl) {
		this.serviceUrl = serviceUrl;
	}

	@Override
	public List<ForecastActual> queryForForecast(TestCase testCase, SoftwareResult softwareResult) throws Exception {
		return queryForForecast(testCase, softwareResult, null);
	}

	/**
	 * As {@link #queryForForecast(TestCase, SoftwareResult)}, with patient observations (for example the
	 * contextual conditions of a risk-based query) added to Step's query.
	 */
	public List<ForecastActual> queryForForecast(TestCase testCase, SoftwareResult softwareResult,
			List<StepObservation> observations) throws Exception {
		List<TestEvent> sentEvents = new java.util.ArrayList<>();
		String url = serviceUrl + (serviceUrl.contains("?") ? "&" : "?") + createQueryString(testCase, sentEvents)
				+ createObservationQueryString(observations);
		HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(TIMEOUT).GET().build();
		HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
		String body = response.body();
		if (logText) {
			softwareResult.setLogText("Query " + url + "\n\n" + body);
		}
		if (response.statusCode() != 200) {
			softwareResult.setSoftwareResultStatus(SoftwareResultStatus.PROBLEM);
			throw new IOException("Step returned HTTP " + response.statusCode());
		}
		if (!StepForecastParser.isStepResponse(body)) {
			softwareResult.setSoftwareResultStatus(SoftwareResultStatus.PROBLEM);
			throw new IOException("Response is not a Step text forecast");
		}
		softwareResult.setSoftwareResultStatus(SoftwareResultStatus.OK);
		return StepForecastParser.parse(body, testCase, sentEvents, softwareResult);
	}

	/**
	 * Builds Step's query string. Every vaccination with a date and a CVX code is sent, in order, and added to
	 * {@code sentEvents} so Step's "Vaccination #n" lines can be matched back to it.
	 */
	public static String createQueryString(TestCase testCase, List<TestEvent> sentEvents) {
		SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd");
		StringBuilder sb = new StringBuilder();
		sb.append("evalDate=").append(sdf.format(testCase.getEvalDate()));
		sb.append("&resultFormat=text");
		if (testCase.getPatientDob() != null) {
			sb.append("&patientDob=").append(sdf.format(testCase.getPatientDob()));
		}
		if (testCase.getPatientSex() != null && !testCase.getPatientSex().trim().isEmpty()) {
			sb.append("&patientSex=").append(encode(testCase.getPatientSex()));
		}
		int count = 0;
		if (testCase.getTestEventList() != null) {
			for (TestEvent testEvent : testCase.getTestEventList()) {
				if (testEvent.getEvent() == null || testEvent.getEventDate() == null
					|| (testEvent.getEvent().getEventType() != null && testEvent.getEvent().getEventType() != EventType.VACCINATION)) {
					continue;
				}
				String cvx = testEvent.getEvent().getVaccineCvx();
				if (cvx == null || cvx.trim().isEmpty()) {
					continue;
				}
				count++;
				sentEvents.add(testEvent);
				sb.append("&vaccineDate").append(count).append("=").append(sdf.format(testEvent.getEventDate()));
				sb.append("&vaccineCvx").append(count).append("=").append(encode(cvx));
				String mvx = testEvent.getEvent().getVaccineMvx();
				if (mvx != null && !mvx.trim().isEmpty()) {
					sb.append("&vaccineMvx").append(count).append("=").append(encode(mvx));
				}
			}
		}
		return sb.toString();
	}

	/**
	 * Step's observation parameters, numbered from 1 without gaps: {@code observationCodeN}, plus
	 * {@code observationDateN} when the observation has a date.
	 */
	public static String createObservationQueryString(List<StepObservation> observations) {
		if (observations == null || observations.isEmpty()) {
			return "";
		}
		SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd");
		StringBuilder sb = new StringBuilder();
		int count = 0;
		for (StepObservation observation : observations) {
			if (observation == null || observation.getCode() == null || observation.getCode().trim().isEmpty()) {
				continue;
			}
			count++;
			sb.append("&observationCode").append(count).append("=").append(encode(observation.getCode()));
			if (observation.getDate() != null) {
				sb.append("&observationDate").append(count).append("=").append(sdf.format(observation.getDate()));
			}
		}
		return sb.toString();
	}

	private static String encode(String value) {
		return URLEncoder.encode(value, StandardCharsets.UTF_8);
	}

	@Override
	public void setLogText(boolean logText) {
		this.logText = logText;
	}

	@Override
	public boolean isLogText() {
		return logText;
	}
}
