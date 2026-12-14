package org.immregistries.iis.kernal.logic;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import junit.framework.TestCase;
import org.immregistries.codebase.client.CodeMap;
import org.immregistries.codebase.client.generated.Code;
import org.immregistries.codebase.client.reference.CodesetType;
import org.immregistries.iis.kernal.model.OrgAccess;
import org.immregistries.iis.kernal.model.OrgMaster;
import org.immregistries.iis.kernal.model.PatientMaster;
import org.immregistries.iis.kernal.model.PatientReported;
import org.immregistries.iis.kernal.model.ProcessingFlavor;
import org.immregistries.iis.kernal.model.VaccinationMaster;
import org.immregistries.iis.kernal.model.VaccinationReported;
import org.immregistries.vfa.connect.model.Event;
import org.immregistries.vfa.connect.model.Service;
import org.immregistries.vfa.connect.model.Software;
import org.immregistries.vfa.connect.model.TestEvent;

import java.util.Set;

/**
 * Doses with CVX codes newer than the forecast connector library's own list (PCV15/PCV20 215/216,
 * the 2023 and later COVID-19 codes and the RSV codes in the 300s) must still reach LoneStar and
 * ICE. The library returns no event for those codes, and without one LoneStar never receives the
 * dose, a LoneStar evaluation line after it fails with a NullPointerException and ICE cannot build
 * its request. Every engine here is a local fake server; no public engine is called.
 */
public class IncomingMessageHandlerNewerCvxTest extends TestCase {

  /** LoneStar text answer that evaluates the first two doses sent. */
  private static final String LONESTAR_TEXT = String.join("\n",
      "Lone Star Vaccine Forecaster",
      "",
      "VACCINATIONS RECOMMENDED 12/14/2026",
      "Forecasting Zoster status not complete dose 1 due 03/01/2006 valid 03/01/2006 overdue 03/01/2006 finished 03/01/2156",
      "",
      "EVALUATION",
      "Vaccination #1: Pneumo given 01/01/2024 is a valid Pneumo dose 1.",
      "Vaccination #2: Pneumo given 01/01/2025 is an invalid Pneumo dose 2.",
      "");

  private HttpServer server;
  private final AtomicReference<String> lonestarQuery = new AtomicReference<String>();
  private final AtomicReference<String> iceBody = new AtomicReference<String>();
  private final AtomicInteger lonestarCalls = new AtomicInteger();
  /** When true the LoneStar fake rejects a request that carries a code it does not know. */
  private volatile boolean lonestarRejectsNewerCodes = false;
  /** When true the ICE fake answers 200 with a body that has no forecast payload. */
  private volatile boolean iceAnswersWithoutPayload = false;
  private CodeMap codeMap;

  public void setUp() throws Exception {
    super.setUp();
    codeMap = CodeMapManager.getCodeMap();
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/lonestar/forecast", exchange -> {
      lonestarCalls.incrementAndGet();
      String query = exchange.getRequestURI().getQuery();
      lonestarQuery.set(query);
      boolean reject = lonestarRejectsNewerCodes
          && (query.contains("vaccineCvx1=216") || query.contains("vaccineCvx2=216")
              || query.contains("=305") || query.contains("=309"));
      byte[] bytes = (reject ? "Unknown vaccine CVX code" : LONESTAR_TEXT).getBytes(StandardCharsets.UTF_8);
      exchange.sendResponseHeaders(reject ? 400 : 200, bytes.length);
      try (OutputStream out = exchange.getResponseBody()) {
        out.write(bytes);
      }
    });
    server.createContext("/ice/evaluate", exchange -> {
      iceBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
      byte[] bytes = "not an ICE answer".getBytes(StandardCharsets.UTF_8);
      exchange.sendResponseHeaders(iceAnswersWithoutPayload ? 200 : 500, bytes.length);
      try (OutputStream out = exchange.getResponseBody()) {
        out.write(bytes);
      }
    });
    server.start();
  }

  public void tearDown() throws Exception {
    server.stop(0);
    super.tearDown();
  }

  private String url(String path) {
    return "http://127.0.0.1:" + server.getAddress().getPort() + path;
  }

  /** The handler under test, with LoneStar and ICE pointed at the local fake servers. */
  private IncomingMessageHandler handler() {
    return new IncomingMessageHandler(null) {
      @Override
      protected Software forecastSoftware(Set<ProcessingFlavor> processingFlavorSet) {
        Software software = new Software();
        if (processingFlavorSet.contains(ProcessingFlavor.ICE)) {
          software.setServiceUrl(url("/ice/evaluate"));
          software.setService(Service.ICE);
        } else {
          software.setServiceUrl(url("/lonestar/forecast"));
          software.setService(Service.LSVF);
        }
        return software;
      }
    };
  }

  private static Date date(String yyyymmdd) throws Exception {
    return new SimpleDateFormat("yyyyMMdd").parse(yyyymmdd);
  }

  private static OrgAccess orgAccess(String organizationName) {
    OrgMaster orgMaster = new OrgMaster();
    orgMaster.setOrganizationName(organizationName);
    OrgAccess orgAccess = new OrgAccess();
    orgAccess.setOrg(orgMaster);
    return orgAccess;
  }

  /** A 70-year-old test patient, so PCV20, RSV and COVID-19 doses are all expected. */
  private static PatientMaster patient() throws Exception {
    PatientMaster patient = new PatientMaster();
    patient.setPatientBirthDate(date("19560301"));
    return patient;
  }

  private static PatientReported patientReported(PatientMaster patient) {
    PatientReported patientReported = new PatientReported();
    patientReported.setPatient(patient);
    patientReported.setPatientSex("F");
    return patientReported;
  }

  private static VaccinationMaster vaccination(String cvx, String given) throws Exception {
    VaccinationMaster vaccination = new VaccinationMaster();
    vaccination.setVaccineCvxCode(cvx);
    vaccination.setAdministeredDate(date(given));
    VaccinationReported reported = new VaccinationReported();
    reported.setVaccineCvxCode(cvx);
    reported.setAdministeredDate(date(given));
    vaccination.setVaccinationReported(reported);
    return vaccination;
  }

  /** PCV20 (216), RSV (305), COVID-19 2024-2025 (309) and Td (113). Only Td is in the connector library's list. */
  private static List<VaccinationMaster> history() throws Exception {
    List<VaccinationMaster> list = new ArrayList<VaccinationMaster>();
    list.add(vaccination("216", "20240101"));
    list.add(vaccination("305", "20250901"));
    list.add(vaccination("309", "20251001"));
    list.add(vaccination("113", "20200101"));
    return list;
  }

  private ForecastQueryResult forecast(String organizationName, List<VaccinationMaster> history) throws Exception {
    PatientMaster patient = patient();
    return handler().forecast(patient, patientReported(patient), codeMap, history,
        orgAccess(organizationName));
  }

  public void testTheConnectorLibraryDoesNotKnowTheNewerCodes() {
    // Documents why the IIS fills in the event itself; if a connector release adds these, this test shows it.
    assertNull(Event.getEvent(215));
    assertNull(Event.getEvent(216));
    assertNull(Event.getEvent(305));
    assertNull(Event.getEvent(309));
    assertNotNull(Event.getEvent(113));
  }

  public void testForecastTestEventForANewerCodeComesFromTheCodeMap() throws Exception {
    Code cvxCode = codeMap.getCodeForCodeset(CodesetType.VACCINATION_CVX_CODE, "216");
    assertNotNull("216 is missing from Compiled.xml", cvxCode);
    TestEvent testEvent =
        IncomingMessageHandler.forecastTestEvent(216, "216", cvxCode.getLabel(), date("20240101"));
    assertNotNull(testEvent.getEvent());
    assertEquals("216", testEvent.getEvent().getVaccineCvx());
    assertTrue(testEvent.getEvent().getLabel().startsWith("Pneumococcal conjugate PCV20"));
    assertEquals(date("20240101"), testEvent.getEventDate());
  }

  public void testForecastTestEventForAKnownCodeKeepsTheLibraryEvent() throws Exception {
    TestEvent testEvent = IncomingMessageHandler.forecastTestEvent(113, "113", "Td (adult), 5 Lf tetanus toxoid, preservative free, adsorbed",
        date("20200101"));
    assertSame(Event.getEvent(113), testEvent.getEvent());
  }

  public void testForecastTestEventWithoutALabelStillGetsAnEvent() throws Exception {
    TestEvent testEvent = IncomingMessageHandler.forecastTestEvent(305, "305", null, date("20250901"));
    assertEquals("305", testEvent.getEvent().getVaccineCvx());
    assertEquals("CVX 305", testEvent.getEvent().getLabel());
  }

  public void testALoneStarOrganizationSendsEveryDoseIncludingNewerCodes() throws Exception {
    ForecastQueryResult result = forecast("AART LoneStar", history());

    String query = lonestarQuery.get();
    assertNotNull("LoneStar was not called", query);
    assertTrue("PCV20 missing from the LoneStar request: " + query, query.contains("vaccineCvx1=216"));
    assertTrue("RSV missing from the LoneStar request: " + query, query.contains("vaccineCvx2=305"));
    assertTrue("COVID-19 missing from the LoneStar request: " + query, query.contains("vaccineCvx3=309"));
    assertTrue("Td missing from the LoneStar request: " + query, query.contains("vaccineCvx4=113"));
    assertFalse(result.getFailureReason(), result.isUnavailable());
    assertNotNull(result.getForecastActualList());
  }

  public void testALoneStarEvaluationOfANewerCodeDoseIsMatchedToThatDose() throws Exception {
    List<VaccinationMaster> history = history();

    ForecastQueryResult result = forecast("AART LoneStar", history);

    assertFalse(result.getFailureReason(), result.isUnavailable());
    TestEvent first = history.get(0).getVaccinationReported().getTestEvent();
    TestEvent second = history.get(1).getVaccinationReported().getTestEvent();
    assertNotNull(first.getEvaluationActualList());
    assertEquals(1, first.getEvaluationActualList().size());
    assertEquals("Y", first.getEvaluationActualList().get(0).getDoseValid());
    assertEquals("N", second.getEvaluationActualList().get(0).getDoseValid());
  }

  public void testANewerCodeDoseBeforeAnotherDoseDoesNotFailTheEvaluation() throws Exception {
    // The newer-code dose comes first, a known-code dose after it: the evaluation lines after the
    // first dose used to fail with a NullPointerException inside the connector.
    List<VaccinationMaster> history = new ArrayList<VaccinationMaster>();
    history.add(vaccination("216", "20240101"));
    history.add(vaccination("113", "20250101"));

    ForecastQueryResult result = forecast("AART LoneStar", history);

    assertFalse(result.getFailureReason(), result.isUnavailable());
    assertNotNull(result.getForecastActualList());
    assertEquals(1, history.get(0).getVaccinationReported().getTestEvent().getEvaluationActualList().size());
    assertEquals(1, history.get(1).getVaccinationReported().getTestEvent().getEvaluationActualList().size());
  }

  public void testALoneStarRejectionOfANewerCodeIsReportedAsUnavailable() throws Exception {
    lonestarRejectsNewerCodes = true;

    ForecastQueryResult result = forecast("AART LoneStar", history());

    assertEquals(1, lonestarCalls.get());
    assertTrue(result.isUnavailable());
    assertNull("an unavailable forecast must not carry a forecast that ignores a dose", result.getForecastActualList());
    assertNotNull(result.getFailureReason());
    // The public method keeps its old contract: null when there is no forecast.
    PatientMaster patient = patient();
    assertNull(handler().doForecast(patient, patientReported(patient), codeMap, history(), orgAccess("AART LoneStar")));
  }

  public void testAnEngineThatIsNotRunningIsReportedAsUnavailable() throws Exception {
    server.stop(0);

    ForecastQueryResult result = forecast("AART LoneStar", history());

    assertTrue(result.isUnavailable());
    assertNull(result.getForecastActualList());
  }

  public void testAnIceOrganizationSendsEveryDoseIncludingNewerCodes() throws Exception {
    ForecastQueryResult result = forecast("AART Ice", history());

    String envelope = iceBody.get();
    assertNotNull("ICE was not called: the request could not be built", envelope);
    int start = envelope.indexOf("<base64EncodedPayload>") + "<base64EncodedPayload>".length();
    int end = envelope.indexOf("</base64EncodedPayload>", start);
    String body = new String(Base64.getDecoder().decode(envelope.substring(start, end).trim()), StandardCharsets.UTF_8);
    for (String cvx : new String[] {"216", "305", "309", "113"}) {
      assertTrue("CVX " + cvx + " missing from the ICE request", body.contains("substanceCode code=\"" + cvx + "\""));
    }
    // The fake ICE answers with an error, which is reported rather than thrown.
    assertTrue(result.isUnavailable());
    assertNull(result.getForecastActualList());
  }

  public void testAnIceAnswerWithoutAForecastPayloadIsReportedAsUnavailable() throws Exception {
    iceAnswersWithoutPayload = true;

    ForecastQueryResult result = forecast("AART Ice", history());

    assertNotNull(iceBody.get());
    assertTrue("an empty ICE answer is not an empty forecast", result.isUnavailable());
    assertNull(result.getForecastActualList());
  }

  public void testAnIceRequestIsBuiltWhenTheOnlyDosesAreNewerCodes() throws Exception {
    List<VaccinationMaster> history = new ArrayList<VaccinationMaster>();
    history.add(vaccination("216", "20240101"));

    forecast("AART Ice", history);

    assertNotNull("ICE was not called: the request could not be built", iceBody.get());
  }

  public void testADoseWithACodeThatIsNotANumberIsLeftOut() throws Exception {
    List<VaccinationMaster> history = history();
    history.add(vaccination("ABC", "20260101"));
    // Not in the code map, so skipped before it reaches the engine.
    ForecastQueryResult result = forecast("AART LoneStar", history);

    assertFalse(result.getFailureReason(), result.isUnavailable());
    assertFalse(lonestarQuery.get().contains("vaccineCvx5"));
  }

  public void testTheUnavailableNoticeHasNoHl7Delimiters() {
    ForecastQueryResult result = ForecastQueryResult.unavailable("http://engine/a?b=1&c=2", "IOException: bad | thing ^ ~ \\ here");
    String text = result.unavailableNoticeText();
    assertTrue(text.startsWith("Evaluation and forecast not returned"));
    for (char c : new char[] {'|', '^', '~', '\\', '&', '\r', '\n'}) {
      assertEquals("delimiter " + c + " in: " + text, -1, text.indexOf(c));
    }
  }

  public void testTheUnavailableErrSegmentIsInformational() {
    StringBuilder sb = new StringBuilder();
    handler().printForecastUnavailableERRSegment(ForecastQueryResult.unavailable("http://engine", "down"), sb);
    String[] fields = sb.toString().split("\\|", -1);
    assertEquals("ERR", fields[0]);
    assertEquals("207^Application internal error^HL70357", fields[3]);
    assertEquals("I", fields[4]);
    assertTrue(fields[8].startsWith("Evaluation and forecast not returned"));
    assertTrue(sb.toString().endsWith("|\r"));
  }
}
