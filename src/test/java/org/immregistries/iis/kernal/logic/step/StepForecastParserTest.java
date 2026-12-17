package org.immregistries.iis.kernal.logic.step;

import org.immregistries.vfa.connect.model.Admin;
import org.immregistries.vfa.connect.model.EvaluationActual;
import org.immregistries.vfa.connect.model.Event;
import org.immregistries.vfa.connect.model.EventType;
import org.immregistries.vfa.connect.model.ForecastActual;
import org.immregistries.vfa.connect.model.SoftwareResult;
import org.immregistries.vfa.connect.model.TestCase;
import org.immregistries.vfa.connect.model.TestEvent;
import org.immregistries.vfa.connect.model.VaccineGroup;
import org.junit.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Parses real StepIntoCDSi text responses captured from the public Step endpoint on 12/10/2026 for synthetic
 * patients. Each fixture has a .query file (the query that was sent) and a .txt file (Step's answer).
 */
public class StepForecastParserTest {

	/** A parsed fixture: the query as sent, the forecasts, and the events that carry the dose evaluations. */
	private static final class Parsed {
		TestCase testCase;
		List<TestEvent> sent = new ArrayList<>();
		List<ForecastActual> forecasts;

		ForecastActual forecast(int vaccineGroupId) {
			return forecasts.stream().filter(f -> f.getVaccineGroup().getVaccineGroupId() == vaccineGroupId)
				.findFirst().orElse(null);
		}

		List<EvaluationActual> evaluations(int vaccinationNumber) {
			List<EvaluationActual> list = sent.get(vaccinationNumber - 1).getEvaluationActualList();
			return list == null ? List.of() : list;
		}
	}

	private static String resource(String path) throws IOException {
		try (InputStream in = StepForecastParserTest.class.getResourceAsStream(path)) {
			assertNotNull("missing fixture " + path, in);
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	static Date date(String yyyymmdd) throws Exception {
		return new SimpleDateFormat("yyyyMMdd").parse(yyyymmdd);
	}

	/** A vaccination event the way CdsQueryService builds it, including CVX codes the connector library lacks. */
	static TestEvent vaccination(String cvx, Date given) {
		TestEvent testEvent = new TestEvent(Integer.parseInt(cvx), given);
		if (testEvent.getEvent() == null) {
			Event event = new Event();
			event.setEventType(EventType.VACCINATION);
			event.setVaccineCvx(cvx);
			testEvent.setEvent(event);
		}
		return testEvent;
	}

	/** Rebuilds the test case from the fixture's query, sends it through the query builder, and parses the answer. */
	private static Parsed parse(String name) throws Exception {
		Map<String, String> params = new LinkedHashMap<>();
		for (String pair : resource("/step/" + name + ".query").trim().split("&")) {
			String[] kv = pair.split("=", 2);
			params.put(kv[0], kv.length > 1 ? kv[1] : "");
		}
		TestCase testCase = new TestCase();
		testCase.setEvalDate(date(params.get("evalDate")));
		testCase.setPatientDob(date(params.get("patientDob")));
		testCase.setPatientSex(params.get("patientSex"));
		List<TestEvent> events = new ArrayList<>();
		for (int i = 1; params.containsKey("vaccineCvx" + i); i++) {
			events.add(vaccination(params.get("vaccineCvx" + i), date(params.get("vaccineDate" + i))));
		}
		testCase.setTestEventList(events);

		Parsed parsed = new Parsed();
		parsed.testCase = testCase;
		String query = StepForecastConnector.createQueryString(testCase, parsed.sent);
		assertEquals("every fixture vaccination is sent: " + query, events.size(), parsed.sent.size());
		String body = resource("/step/" + name + ".txt");
		assertTrue(StepForecastParser.isStepResponse(body));
		parsed.forecasts = StepForecastParser.parse(body, testCase, parsed.sent, new SoftwareResult());
		return parsed;
	}

	private static void assertDates(ForecastActual f, String due, String valid, String overdue, String finished) throws Exception {
		SimpleDateFormat sdf = new SimpleDateFormat("MM/dd/yyyy");
		assertEquals("due", due, f.getDueDate() == null ? null : sdf.format(f.getDueDate()));
		assertEquals("valid", valid, f.getValidDate() == null ? null : sdf.format(f.getValidDate()));
		assertEquals("overdue", overdue, f.getOverdueDate() == null ? null : sdf.format(f.getOverdueDate()));
		assertEquals("finished", finished, f.getFinishedDate() == null ? null : sdf.format(f.getFinishedDate()));
	}

	@Test
	public void infantSeriesForecastsEveryGroupOnce() throws Exception {
		Parsed p = parse("infant-series");

		assertEquals("16 Step rows, all mapped to an IIS vaccine group", 16, p.forecasts.size());
		ForecastActual polio = p.forecast(VaccineGroup.ID_POLIO);
		// Step says "due"; the overdue date 11/28/2026 is before the 12/10/2026 evaluation date
		assertEquals(Admin.OVERDUE, polio.getAdmin());
		assertEquals("2", polio.getDoseNumber());
		assertDates(polio, "10/01/2026", "08/29/2026", "11/28/2026", "01/01/2200");

		ForecastActual dtap = p.forecast(VaccineGroup.ID_DTAP);
		assertNotNull("Pertussis under age 7 is DTaP", dtap);
		assertEquals("20", dtap.getVaccineGroup().getVaccineCvx());
		assertNull(p.forecast(VaccineGroup.ID_TDAP_TD));

		ForecastActual covid = p.forecast(VaccineGroup.ID_COVID);
		assertEquals("no overdue date, so still due", Admin.DUE, covid.getAdmin());
		assertDates(covid, "12/01/2026", "12/01/2026", null, null);
		assertEquals(Admin.DUE, p.forecast(VaccineGroup.ID_RSV).getAdmin());
		assertEquals(Admin.DUE_LATER, p.forecast(VaccineGroup.ID_MENINGB).getAdmin());
		assertEquals(Admin.DUE_LATER, p.forecast(VaccineGroup.ID_MENING).getAdmin());
		assertEquals(Admin.DUE_LATER, p.forecast(VaccineGroup.ID_MMR).getAdmin());
		assertEquals("187", p.forecast(VaccineGroup.ID_SHINGRIX_ZOSTER).getVaccineGroup().getVaccineCvx());
	}

	@Test
	public void infantSeriesEvaluatesEachVaccinationOncePerGroup() throws Exception {
		Parsed p = parse("infant-series");

		for (int i = 1; i <= 6; i++) {
			assertEquals("vaccination #" + i, 1, p.evaluations(i).size());
			assertEquals("Y", p.evaluations(i).get(0).getDoseValid());
		}
		EvaluationActual dtap = p.evaluations(2).get(0);
		assertEquals("20", dtap.getVaccineCvx());
		assertEquals("1", dtap.getDoseNumber());
		assertEquals("Pertussis, Diphtheria, Tetanus", dtap.getSeriesUsedText());
		assertEquals("45", p.evaluations(1).get(0).getVaccineCvx());
		assertEquals("122", p.evaluations(6).get(0).getVaccineCvx());
	}

	@Test
	public void overdueIsComputedFromTheOverdueDate() throws Exception {
		Parsed p = parse("overdue-toddler");

		assertEquals("overdue 07/28/2026", Admin.OVERDUE, p.forecast(VaccineGroup.ID_VAR).getAdmin());
		assertEquals(Admin.OVERDUE, p.forecast(VaccineGroup.ID_HEPB).getAdmin());
		assertEquals("overdue only on 03/28/2027", Admin.DUE, p.forecast(VaccineGroup.ID_HEPA).getAdmin());

		ForecastActual rota = p.forecast(VaccineGroup.ID_ROTA);
		assertEquals(Admin.AGED_OUT, rota.getAdmin());
		assertDates(rota, null, null, null, null);
	}

	@Test
	public void notValidDosesAreCarriedAsInvalidEvaluations() throws Exception {
		Parsed p = parse("invalid-dose");

		EvaluationActual earlyDtap = p.evaluations(2).get(0);
		assertEquals(1, p.evaluations(2).size());
		assertEquals("N", earlyDtap.getDoseValid());
		assertEquals("20", earlyDtap.getVaccineCvx());
		assertTrue(earlyDtap.getReasonText(), earlyDtap.getReasonText().contains("is a not valid Pertussis dose 1"));

		EvaluationActual earlyIpv = p.evaluations(3).get(0);
		assertEquals("N", earlyIpv.getDoseValid());
		assertEquals("89", earlyIpv.getVaccineCvx());

		assertEquals("Y", p.evaluations(1).get(0).getDoseValid());
		assertEquals("Y", p.evaluations(4).get(0).getDoseValid());
		assertEquals("1", p.evaluations(4).get(0).getDoseNumber());
		assertEquals("2", p.forecast(VaccineGroup.ID_DTAP).getDoseNumber());
	}

	@Test
	public void adolescentGetsTdapHpvAndMenB() throws Exception {
		Parsed p = parse("adolescent-hpv-menb");

		ForecastActual tdap = p.forecast(VaccineGroup.ID_TDAP_TD);
		assertNotNull("Pertussis at 16 is Td/Tdap", tdap);
		assertEquals("139", tdap.getVaccineGroup().getVaccineCvx());
		assertNull(p.forecast(VaccineGroup.ID_DTAP));
		assertEquals(Admin.OVERDUE, tdap.getAdmin());

		assertEquals(Admin.OVERDUE, p.forecast(VaccineGroup.ID_HPV).getAdmin());
		assertEquals("2", p.forecast(VaccineGroup.ID_HPV).getDoseNumber());
		ForecastActual menB = p.forecast(VaccineGroup.ID_MENINGB);
		assertEquals(Admin.DUE, menB.getAdmin());
		assertEquals("164", menB.getVaccineGroup().getVaccineCvx());
		assertEquals("overdue only on 07/12/2027", Admin.DUE, p.forecast(VaccineGroup.ID_MENING).getAdmin());
		assertEquals(Admin.DUE_LATER, p.forecast(VaccineGroup.ID_INFLUENZA).getAdmin());
		assertEquals(Admin.AGED_OUT, p.forecast(VaccineGroup.ID_HIB).getAdmin());

		EvaluationActual tdapDose = p.evaluations(3).get(0);
		assertEquals("Tdap given at 11 is evaluated in the Td/Tdap group", "139", tdapDose.getVaccineCvx());
		assertEquals("Y", tdapDose.getDoseValid());
		assertEquals("164", p.evaluations(4).get(0).getVaccineCvx());
		assertEquals("137", p.evaluations(1).get(0).getVaccineCvx());
		assertEquals("108", p.evaluations(2).get(0).getVaccineCvx());
	}

	@Test
	public void adultCompleteImmuneAndSeriesThatDisagree() throws Exception {
		Parsed p = parse("adult");

		assertEquals(Admin.COMPLETE, p.forecast(VaccineGroup.ID_PNEUMO).getAdmin());
		assertDates(p.forecast(VaccineGroup.ID_PNEUMO), null, null, null, null);
		assertEquals(Admin.IMMUNE, p.forecast(VaccineGroup.ID_MMR).getAdmin());
		assertEquals(Admin.OVERDUE, p.forecast(VaccineGroup.ID_SHINGRIX_ZOSTER).getAdmin());
		assertEquals(Admin.DUE_LATER, p.forecast(VaccineGroup.ID_RSV).getAdmin());

		// PCV20 (CVX 216) is "not valid" in one Step series and "valid" in another: valid wins
		List<EvaluationActual> pcv20 = p.evaluations(2);
		assertEquals(1, pcv20.size());
		assertEquals("Y", pcv20.get(0).getDoseValid());
		assertEquals("152", pcv20.get(0).getVaccineCvx());

		List<EvaluationActual> td = p.evaluations(3);
		assertEquals("diphtheria and tetanus rows are one Td/Tdap evaluation", 1, td.size());
		assertEquals("139", td.get(0).getVaccineCvx());
		assertEquals("Diphtheria, Tetanus", td.get(0).getSeriesUsedText());
		assertEquals("187", p.evaluations(1).get(0).getVaccineCvx());
		assertEquals("88", p.evaluations(4).get(0).getVaccineCvx());
	}

	@Test
	public void completeSeriesHasNoDatesAndEveryDoseEvaluated() throws Exception {
		Parsed p = parse("complete-aged-out");

		ForecastActual hepB = p.forecast(VaccineGroup.ID_HEPB);
		assertEquals(Admin.COMPLETE, hepB.getAdmin());
		assertNull(hepB.getDoseNumber());
		assertDates(hepB, null, null, null, null);
		for (int i = 1; i <= 3; i++) {
			assertEquals("Y", p.evaluations(i).get(0).getDoseValid());
			assertEquals(String.valueOf(i), p.evaluations(i).get(0).getDoseNumber());
		}
		assertEquals(Admin.AGED_OUT, p.forecast(VaccineGroup.ID_HIB).getAdmin());
		assertEquals("Pertussis at 8 is Td/Tdap", Admin.OVERDUE, p.forecast(VaccineGroup.ID_TDAP_TD).getAdmin());
	}

	@Test
	public void queryStringUsesStepParametersAndKeepsVaccinationOrder() throws Exception {
		TestCase testCase = new TestCase();
		testCase.setEvalDate(date("20261210"));
		testCase.setPatientDob(date("19560301"));
		testCase.setPatientSex("M");
		List<TestEvent> events = new ArrayList<>();
		events.add(vaccination("216", date("20240101")));
		events.add(vaccination("187", date("20250101")));
		testCase.setTestEventList(events);
		List<TestEvent> sent = new ArrayList<>();

		String query = StepForecastConnector.createQueryString(testCase, sent);

		assertTrue(query, query.startsWith("evalDate=20261210&resultFormat=text&patientDob=19560301&patientSex=M"));
		assertTrue(query, query.contains("&vaccineDate1=20240101&vaccineCvx1=216"));
		assertTrue(query, query.contains("&vaccineDate2=20250101&vaccineCvx2=187"));
		assertEquals(events, sent);
	}

	@Test
	public void unmappedAntigensAndUnknownLinesAreSkipped() throws Exception {
		TestCase testCase = new TestCase();
		testCase.setEvalDate(date("20261210"));
		testCase.setPatientDob(date("19900101"));
		List<TestEvent> sent = new ArrayList<>();
		sent.add(vaccination("25", date("20260101")));
		String body = String.join("\n",
			"Step Into Clinical Decision Support for Immunizations version 5.3.3",
			"Forecasting Typhoid status due dose 1 due 01/01/2026 valid 01/01/2026 ",
			"Forecasting HepA status something new",
			"Vaccination #1: typhoid given 01/01/2026 is a valid Typhoid dose 1",
			"Vaccination #7: HepA given 01/01/2026 is a valid HepA dose 1",
			"");

		List<ForecastActual> forecasts = StepForecastParser.parse(body, testCase, sent, new SoftwareResult());

		assertEquals(1, forecasts.size());
		assertEquals(Admin.UNKNOWN, forecasts.get(0).getAdmin());
		assertNull(sent.get(0).getEvaluationActualList());
	}

	@Test
	public void onlyStepTextIsAccepted() {
		assertTrue(StepForecastParser.isStepResponse("Step Into Clinical Decision Support for Immunizations version 5.3.3\n"));
		assertFalse(StepForecastParser.isStepResponse("Lone Star Vaccine Forecaster\n"));
		assertFalse(StepForecastParser.isStepResponse("<html><body>Error</body></html>"));
		assertFalse(StepForecastParser.isStepResponse(null));
	}
}
