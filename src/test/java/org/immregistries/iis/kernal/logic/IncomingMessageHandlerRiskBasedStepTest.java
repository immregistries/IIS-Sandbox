package org.immregistries.iis.kernal.logic;

import com.sun.net.httpserver.HttpServer;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import junit.framework.TestCase;
import org.hibernate.Session;
import org.hibernate.Transaction;
import org.immregistries.iis.kernal.logic.step.StepSoftware;
import org.immregistries.iis.kernal.model.OrgAccess;
import org.immregistries.iis.kernal.model.OrgMaster;
import org.immregistries.iis.kernal.model.PatientMaster;
import org.immregistries.iis.kernal.model.PatientReported;
import org.immregistries.iis.kernal.model.ProcessingFlavor;
import org.immregistries.iis.kernal.model.VaccinationMaster;
import org.immregistries.iis.kernal.model.VaccinationReported;
import org.immregistries.iis.kernal.repository.HibernateSessionFactoryBuilder;
import org.immregistries.smm.tester.manager.HL7Reader;
import org.immregistries.vfa.connect.model.Software;

/**
 * A Z45 (risk-based) query answered by StepIntoCDSi with the Y-valued 99CDS conditions as
 * observations, plus the scripted rows for the conditions Step is not sent. The engine is a local
 * fake server that answers with Step's text format; the database is in-memory H2.
 */
public class IncomingMessageHandlerRiskBasedStepTest extends TestCase {

  private static final String STEP_TEXT = String.join("\n",
      "Step Into Clinical Decision Support for Immunizations version 5.3.3",
      "",
      "VACCINATIONS RECOMMENDED 12/18/2026",
      "Forecasting Pertussis status due dose 1 due 01/06/2027 valid 01/06/2027 ",
      "",
      "VACCINATIONS COMPLETE OR NOT RECOMMENDED 12/18/2026",
      "Forecasting MMR status Immune",
      "",
      "IMMUNIZATION EVALUATION",
      "Vaccination #1: MMR given 06/01/2015 is a valid Measles dose 2",
      "",
      "Forecast generated 12/18/2026 using knowledge base USA-CDC-CDSI v4.65.",
      "");

  private static final String PREGNANCY =
      "OBX|1|ID|007^Patient is currently pregnant^99CDS|1|Y||||||F\r"
          + "OBX|2|DT|170^Onset of pregnancy^99CDS|2|20260701||||||F\r";
  private static final String HCW = "OBX|1|ID|055^Healthcare personnel^99CDS|1|Y||||||F\r";

  private HttpServer server;
  private volatile boolean engineDown = false;
  private final AtomicInteger engineCalls = new AtomicInteger();
  private volatile String lastQuery;
  private Session dataSession;
  private OrgAccess orgAccess;
  private PatientReported patientReported;

  @Override
  public void setUp() throws Exception {
    super.setUp();
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/step/forecast", exchange -> {
      engineCalls.incrementAndGet();
      lastQuery = exchange.getRequestURI().getRawQuery();
      byte[] bytes = (engineDown ? "unavailable" : STEP_TEXT).getBytes(StandardCharsets.UTF_8);
      exchange.sendResponseHeaders(engineDown ? 503 : 200, bytes.length);
      try (OutputStream out = exchange.getResponseBody()) {
        out.write(bytes);
      }
    });
    server.start();

    dataSession = HibernateSessionFactoryBuilder.buildSessionFactory().openSession();
    Transaction transaction = dataSession.beginTransaction();
    OrgMaster orgMaster = new OrgMaster();
    orgMaster.setOrganizationName("RBSTEP" + System.nanoTime());
    dataSession.save(orgMaster);
    orgAccess = new OrgAccess();
    orgAccess.setOrg(orgMaster);
    orgAccess.setAccessName("rb-step-" + System.nanoTime());
    orgAccess.setAccessKey("not-a-real-key");
    dataSession.save(orgAccess);

    PatientMaster patient = new PatientMaster();
    patient.setOrgMaster(orgMaster);
    patient.setPatientExternalLink("RBSTEP1");
    patient.setPatientBirthDate(date("19950412"));
    dataSession.save(patient);
    patientReported = new PatientReported();
    patientReported.setOrgReported(orgMaster);
    patientReported.setPatient(patient);
    patientReported.setPatientReportedExternalLink("MP1001");
    patientReported.setPatientBirthDate(date("19950412"));
    patientReported.setPatientSex("F");
    patientReported.setReportedDate(new Date());
    patientReported.setUpdatedDate(new Date());
    dataSession.save(patientReported);

    VaccinationMaster vaccination = new VaccinationMaster();
    vaccination.setPatient(patient);
    vaccination.setVaccineCvxCode("03");
    vaccination.setAdministeredDate(date("20150601"));
    dataSession.save(vaccination);
    VaccinationReported reported = new VaccinationReported();
    reported.setPatientReported(patientReported);
    reported.setVaccination(vaccination);
    reported.setVaccineCvxCode("03");
    reported.setAdministeredDate(date("20150601"));
    reported.setReportedDate(new Date());
    reported.setUpdatedDate(new Date());
    reported.setActionCode("A");
    dataSession.save(reported);
    vaccination.setVaccinationReported(reported);
    dataSession.update(vaccination);
    transaction.commit();
  }

  @Override
  public void tearDown() throws Exception {
    server.stop(0);
    dataSession.close();
    super.tearDown();
  }

  private static Date date(String yyyymmdd) throws Exception {
    return new SimpleDateFormat("yyyyMMdd").parse(yyyymmdd);
  }

  private static String z45(String obx) {
    return "MSH|^~\\&|RBDEMO|RBDEMO-CLINIC|IIS|IIS|20261218||QBP^Q11^QBP_Q11|MSG45|P|2.5.1|||ER|AL|||||Z45^CDCPHINVS\r"
        + "QPD|Z45^Request Evaluated Immunization History and Risk-Based Forecast^CDCPHINVS|Q45|MP1001^^^RBDEMO^MR|DemoPreg^Maria^^^^^L|DemoMom^Mother^^^^^M|19950412|F\r"
        + obx + "RCP|I|1^RD&Records&HL70126\r";
  }

  private String fakeStepUrl() {
    return "http://127.0.0.1:" + server.getAddress().getPort() + "/step/forecast";
  }

  private String respond(String obx) {
    return respond(obx, patientReported);
  }

  private String respond(String obx, final PatientReported patient) {
    IncomingMessageHandler handler = new IncomingMessageHandler(dataSession) {
      @Override
      public void recordMessageReceived(String message, PatientReported patientReported,
          String messageResponse, String categoryRequest, String categoryResponse,
          OrgMaster orgMaster) {
        // The test schema stores a response in 255 characters; the response is checked directly.
      }

      @Override
      protected Software forecastSoftware(Set<ProcessingFlavor> processingFlavorSet) {
        return new StepSoftware(fakeStepUrl());
      }
    };
    String message = z45(obx);
    return handler.buildRSP(new HL7Reader(message), message, patient,
        orgAccess, new ArrayList<PatientReported>(), new ArrayList<ProcessingException>());
  }

  private String decodedQuery() throws Exception {
    return URLDecoder.decode(lastQuery == null ? "" : lastQuery, "UTF-8");
  }

  private static List<String> errLines(String response) {
    List<String> lines = new ArrayList<String>();
    for (String line : response.split("\r")) {
      if (line.startsWith("ERR|")) {
        lines.add(line);
      }
    }
    return lines;
  }

  public void testPregnancyConditionsAreSentToStepWithTheOnsetDate() throws Exception {
    String response = respond(PREGNANCY);

    assertEquals(1, engineCalls.get());
    String query = decodedQuery();
    assertTrue(query, query.contains("patientDob=19950412"));
    assertTrue(query, query.contains("vaccineCvx1=03"));
    assertTrue(query, query.contains("observationCode1=007"));
    assertTrue(query, query.contains("observationCode2=170&observationDate2=20260701"));
    assertTrue(response, response.contains("MSA|AA|MSG45"));
    assertTrue(response, response.contains("Z42^CDCPHINVS"));
  }

  public void testStepForecastAndEvaluationAreReturnedInsteadOfTheScriptedRows() {
    String response = respond(PREGNANCY);

    // Step's forecast (Pertussis due) and dose evaluation.
    assertTrue(response, response.contains("59783-1^Status in series^LN|"));
    assertTrue(response, response.contains("D^Due^99106"));
    assertTrue(response, response.contains("59781-5^Dose validity^LN|1|Y^Y^99107"));
    // The scripted Tdap row for 007/170 is not added, because Step was sent those conditions.
    assertFalse(response, response.contains("115^Tdap^CVX"));
    assertFalse(response, response.contains("99999-9^Vaccine Recommendation Category"));
    assertEquals(response, 0, errLines(response).size());
  }

  public void testHealthcareWorkerConditionIsSentToStep() throws Exception {
    String response = respond(HCW);

    assertEquals(1, engineCalls.get());
    assertTrue(decodedQuery(), decodedQuery().contains("observationCode1=055"));
    assertFalse(decodedQuery(), decodedQuery().contains("observationDate"));
    assertFalse(response, response.contains("45^HepB^CVX"));
  }

  public void testConditionsAnsweredNoAreNotSentToStep() throws Exception {
    String response = respond("OBX|1|ID|007^Patient is currently pregnant^99CDS|1|N||||||F\r");

    assertEquals(1, engineCalls.get());
    assertFalse(decodedQuery(), decodedQuery().contains("observationCode"));
    assertEquals(response, 0, errLines(response).size());
  }

  public void testKnownConditionStepIsNotSentStaysWithTheScriptedTable() throws Exception {
    // 016 answered N is not sent to Step, so the scripted table still reports it as not considered.
    String response = respond(HCW + "OBX|2|ID|016^Chronic heart disease^99CDS|2|N||||||F\r");

    String query = decodedQuery();
    assertTrue(query, query.contains("observationCode1=055"));
    assertFalse(query, query.contains("observationCode2"));
    List<String> errs = errLines(response);
    assertEquals(response, 1, errs.size());
    assertTrue(errs.get(0), errs.get(0).startsWith(
        "ERR||OBX^2|207^Application internal error^HL70357|W|8^Data was ignored^HL70533|"));
  }

  public void testKnownConditionSentToStepGetsNoScriptedNotConsideredWarning() throws Exception {
    String response = respond("OBX|1|ID|016^Chronic heart disease^99CDS|1|Y||||||F\r");

    assertTrue(decodedQuery(), decodedQuery().contains("observationCode1=016"));
    assertEquals(response, 0, errLines(response).size());
  }

  public void testHybridQueryKeepsScriptedHandlingOnlyForConditionsNotSentToStep() throws Exception {
    String response = respond(PREGNANCY
        + "OBX|3|ID|016^Chronic heart disease^99CDS|3|N||||||F\r"
        + "OBX|4|ID|999^Unrecognized condition^99CDS|4|Y||||||F\r");

    String query = decodedQuery();
    assertTrue(query, query.contains("observationCode1=007"));
    assertTrue(query, query.contains("observationCode2=170&observationDate2=20260701"));
    assertFalse(query, query.contains("observationCode3"));
    assertFalse(query, query.contains("999"));
    assertTrue(response, response.contains("D^Due^99106"));
    assertFalse(response, response.contains("115^Tdap^CVX"));
    List<String> errs = errLines(response);
    assertEquals(response, 2, errs.size());
    assertTrue(errs.get(0), errs.get(0).startsWith("ERR||OBX^3|207^Application internal error^HL70357|W|8^Data was ignored"));
    assertTrue(errs.get(1), errs.get(1).startsWith("ERR||OBX^4^3|207^Application internal error^HL70357|W|2207^Invalid value set"));
  }

  public void testUnknownConditionCodeIsNotSentAndGetsItsWarning() throws Exception {
    String response = respond(HCW + "OBX|2|ID|999^Unrecognized condition^99CDS|2|Y||||||F\r");

    String query = decodedQuery();
    assertTrue(query, query.contains("observationCode1=055"));
    assertFalse(query, query.contains("999"));
    assertTrue(response, response.contains("MSA|AA|MSG45"));
    List<String> errs = errLines(response);
    assertEquals(response, 1, errs.size());
    assertTrue(errs.get(0), errs.get(0).startsWith(
        "ERR||OBX^2^3|207^Application internal error^HL70357|W|2207^Invalid value set^HL70533|"));
  }

  public void testStepDownReturnsErr207AndTheScriptedRows() {
    engineDown = true;

    String response = respond(PREGNANCY);

    assertEquals(1, engineCalls.get());
    assertTrue(response, response.contains("MSA|AA|MSG45"));
    assertTrue(response, response.contains("ERR|||207^Application internal error^HL70357|I|"));
    assertTrue(response, response.contains("Evaluation and forecast not returned"));
    // Scripted pregnancy rows come back when Step cannot answer.
    assertTrue(response, response.contains("115^Tdap^CVX"));
    assertTrue(response, response.contains("30982-3^Reason for Recommendation^LN|1|007^"));
    assertFalse(response, response.contains("59781-5^Dose validity"));
  }

  public void testStepDownStillReportsUnknownCodes() {
    engineDown = true;

    String response = respond(HCW + "OBX|2|ID|999^Unrecognized condition^99CDS|2|Y||||||F\r");

    assertTrue(response, response.contains("ERR|||207^Application internal error^HL70357|I|"));
    assertTrue(response, response.contains("45^HepB^CVX"));
    assertTrue(response, response.contains("ERR||OBX^2^3|207^Application internal error^HL70357|W|2207^Invalid value set"));
  }

  public void testNoMatchDoesNotCallStep() {
    String response = respond(PREGNANCY, null);

    assertEquals(0, engineCalls.get());
    assertTrue(response, response.contains("Z33^CDCPHINVS"));
    assertFalse(response, response.contains("115^Tdap^CVX"));
  }
}
