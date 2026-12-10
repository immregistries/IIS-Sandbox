package org.immregistries.iis.kernal.logic.recommendations.step;

import org.immregistries.vfa.connect.model.Admin;
import org.immregistries.vfa.connect.model.EvaluationActual;
import org.immregistries.vfa.connect.model.ForecastActual;
import org.immregistries.vfa.connect.model.SoftwareResult;
import org.immregistries.vfa.connect.model.TestCase;
import org.immregistries.vfa.connect.model.TestEvent;
import org.immregistries.vfa.connect.model.VaccineGroup;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the StepIntoCDSi plain-text forecast ({@code resultFormat=text}) as Step prints it today, without asking Step
 * to change its format. Example lines:
 * <pre>
 * Forecasting Polio status due dose 2 due 10/01/2026 valid 08/29/2026 overdue 11/28/2026 finished 01/01/2200
 * Forecasting Meningococcal B status due later dose 1 due 06/01/2042 valid 06/01/2042
 * Forecasting Rotavirus status Aged Out
 * Vaccination #2: DTaP given 03/15/2026 is a not valid Pertussis dose 1
 * </pre>
 * Forecast rows become one {@link ForecastActual} per vaccine group. Evaluation rows are per antigen; they are
 * combined into one {@link EvaluationActual} per vaccination and vaccine group, which is what LoneStar returns.
 */
public final class StepForecastParser {
	private static final Logger logger = LoggerFactory.getLogger(StepForecastParser.class);

	/** First line of every Step text response. */
	public static final String HEADER = "Step Into Clinical Decision Support";

	private static final String DATE = "(\\d{2}/\\d{2}/\\d{4})";
	private static final Pattern FORECAST_LINE = Pattern.compile("^Forecasting (.+?) status (.+?)"
		+ "(?: dose (\\S+)(?: due " + DATE + ")?(?: valid " + DATE + ")?(?: overdue " + DATE + ")?(?: finished " + DATE + ")?)?\\s*$");
	private static final Pattern EVALUATION_LINE = Pattern.compile(
		"^Vaccination #(\\d+): (.*) given " + DATE + " is an? (valid|not valid|invalid) (.+?) dose (\\S+)\\s*(.*)$");

	private StepForecastParser() {
	}

	/** Whether a response body is a Step text forecast, as opposed to an error page or another engine's output. */
	public static boolean isStepResponse(String body) {
		return body != null && body.stripLeading().startsWith(HEADER);
	}

	/**
	 * Parses a Step text response.
	 *
	 * @param body           the response body
	 * @param testCase       the query that was sent (evaluation date and birth date drive the status and group mapping)
	 * @param sentEvents     the vaccinations in the order they were sent; Step's "Vaccination #n" is the n-th of these
	 * @param softwareResult attached to every forecast and evaluation, as the VFC connectors do
	 * @return one forecast per vaccine group; dose evaluations are added to the sent events
	 */
	public static List<ForecastActual> parse(String body, TestCase testCase, List<TestEvent> sentEvents, SoftwareResult softwareResult) {
		Date evalDate = testCase.getEvalDate() == null ? null : StepForecastMapping.day(testCase.getEvalDate());
		Date birthDate = testCase.getPatientDob();
		Map<Integer, ForecastActual> forecasts = new LinkedHashMap<>();
		// keyed by position in sentEvents: TestEvent equality is by database id, which is 0 for every event here
		Map<Integer, Map<Integer, DoseEvaluation>> evaluations = new LinkedHashMap<>();

		for (String rawLine : body.split("\\r?\\n")) {
			String line = rawLine.trim();
			if (line.startsWith("Forecasting ")) {
				Matcher m = FORECAST_LINE.matcher(line);
				if (!m.matches()) {
					logger.warn("Unrecognized Step forecast line: {}", line);
					continue;
				}
				VaccineGroup group = StepForecastMapping.vaccineGroup(m.group(1), birthDate, evalDate);
				if (group == null) {
					logger.debug("Step forecast for {} has no IIS vaccine group, skipped", m.group(1));
					continue;
				}
				if (forecasts.containsKey(group.getVaccineGroupId())) {
					continue;
				}
				Date overdue = parseDate(m.group(6));
				Admin admin = StepForecastMapping.admin(m.group(2), overdue, evalDate);
				ForecastActual forecastActual = new ForecastActual();
				forecastActual.setSoftwareResult(softwareResult);
				forecastActual.setVaccineGroup(group);
				forecastActual.setAdmin(admin);
				if (StepForecastMapping.recommendsDose(admin)) {
					String dose = m.group(3);
					forecastActual.setDoseNumber(dose == null || "?".equals(dose) ? "" : dose);
					forecastActual.setDueDate(parseDate(m.group(4)));
					forecastActual.setValidDate(parseDate(m.group(5)));
					forecastActual.setOverdueDate(overdue);
					forecastActual.setFinishedDate(parseDate(m.group(7)));
				}
				forecasts.put(group.getVaccineGroupId(), forecastActual);
			} else if (line.startsWith("Vaccination #")) {
				Matcher m = EVALUATION_LINE.matcher(line);
				if (!m.matches()) {
					logger.warn("Unrecognized Step evaluation line: {}", line);
					continue;
				}
				int index = Integer.parseInt(m.group(1));
				if (index < 1 || index > sentEvents.size()) {
					logger.warn("Step evaluated vaccination #{} but only {} were sent", index, sentEvents.size());
					continue;
				}
				TestEvent testEvent = sentEvents.get(index - 1);
				Date given = parseDate(m.group(3));
				VaccineGroup group = StepForecastMapping.vaccineGroup(m.group(5), birthDate, given != null ? given : testEvent.getEventDate());
				if (group == null) {
					logger.debug("Step evaluation for {} has no IIS vaccine group, skipped", m.group(5));
					continue;
				}
				boolean valid = "valid".equals(m.group(4));
				evaluations.computeIfAbsent(index - 1, k -> new LinkedHashMap<>())
					.computeIfAbsent(group.getVaccineGroupId(), k -> new DoseEvaluation(group))
					.add(m.group(5).trim(), valid, m.group(6), line);
			}
		}

		for (Map.Entry<Integer, Map<Integer, DoseEvaluation>> entry : evaluations.entrySet()) {
			TestEvent testEvent = sentEvents.get(entry.getKey());
			if (testEvent.getEvaluationActualList() == null) {
				testEvent.setEvaluationActualList(new ArrayList<>());
			}
			for (DoseEvaluation doseEvaluation : entry.getValue().values()) {
				testEvent.getEvaluationActualList().add(doseEvaluation.toEvaluationActual(testEvent, softwareResult));
			}
		}
		return new ArrayList<>(forecasts.values());
	}

	static Date parseDate(String mmddyyyy) {
		if (mmddyyyy == null || mmddyyyy.isBlank()) {
			return null;
		}
		SimpleDateFormat sdf = new SimpleDateFormat("MM/dd/yyyy");
		sdf.setLenient(false);
		try {
			return sdf.parse(mmddyyyy);
		} catch (ParseException e) {
			return null;
		}
	}

	/**
	 * Step's evaluation rows for one vaccination and one vaccine group. Step can evaluate the same antigen against more
	 * than one series (an adult PCV20 dose is "not valid" in one series and "valid" in another), so an antigen counts
	 * as valid when any series accepted it. The dose is valid for the group only when every antigen in the group is
	 * valid: a DTaP given too early for pertussis is not a valid DTaP dose.
	 */
	private static final class DoseEvaluation {
		private final VaccineGroup group;
		private final Map<String, Boolean> validByAntigen = new LinkedHashMap<>();
		private final Map<String, String> doseByAntigen = new LinkedHashMap<>();
		private final Map<String, String> lineByAntigen = new LinkedHashMap<>();

		DoseEvaluation(VaccineGroup group) {
			this.group = group;
		}

		void add(String antigen, boolean valid, String dose, String line) {
			boolean alreadyValid = Boolean.TRUE.equals(validByAntigen.get(antigen));
			if (!validByAntigen.containsKey(antigen) || (valid && !alreadyValid)) {
				validByAntigen.put(antigen, valid);
				doseByAntigen.put(antigen, dose);
				lineByAntigen.put(antigen, line);
			}
		}

		EvaluationActual toEvaluationActual(TestEvent testEvent, SoftwareResult softwareResult) {
			boolean valid = !validByAntigen.containsValue(Boolean.FALSE);
			String antigen = validByAntigen.keySet().iterator().next();
			if (!valid) {
				for (Map.Entry<String, Boolean> entry : validByAntigen.entrySet()) {
					if (!entry.getValue()) {
						antigen = entry.getKey();
						break;
					}
				}
			}
			EvaluationActual evaluationActual = new EvaluationActual();
			evaluationActual.setSoftwareResult(softwareResult);
			evaluationActual.setTestEvent(testEvent);
			evaluationActual.setVaccineGroup(group);
			evaluationActual.setVaccineCvx(group.getVaccineCvx());
			evaluationActual.setSeriesUsedCode(group.getVaccineCvx());
			evaluationActual.setSeriesUsedText(String.join(", ", validByAntigen.keySet()));
			evaluationActual.setDoseNumber(doseByAntigen.get(antigen));
			evaluationActual.setDoseValid(valid ? "Y" : "N");
			evaluationActual.setEvaluationStatus(valid ? "Valid" : "Not Valid");
			if (!valid) {
				evaluationActual.setReasonCode("");
			}
			evaluationActual.setReasonText(lineByAntigen.get(antigen));
			return evaluationActual;
		}
	}
}
