package org.immregistries.iis.kernal.logic;

import com.sun.net.httpserver.HttpServer;
import java.io.OutputStream;
import java.net.InetSocketAddress;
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
import org.immregistries.iis.kernal.model.OrgAccess;
import org.immregistries.iis.kernal.model.OrgMaster;
import org.immregistries.iis.kernal.model.PatientMaster;
import org.immregistries.iis.kernal.model.PatientReported;
import org.immregistries.iis.kernal.model.ProcessingFlavor;
import org.immregistries.iis.kernal.model.VaccinationMaster;
import org.immregistries.iis.kernal.model.VaccinationReported;
import org.immregistries.iis.kernal.repository.HibernateSessionFactoryBuilder;
import org.immregistries.smm.tester.manager.HL7Reader;
import org.immregistries.iis.kernal.logic.step.StepSoftware;
import org.immregistries.vfa.connect.model.Service;
import org.immregistries.vfa.connect.model.Software;

/**
 * A Z44 query answered by StepIntoCDSi, the default forecast engine. The engine is a local fake
 * server that answers with Step's text format.
 */
public class IncomingMessageHandlerStepForecastTest extends TestCase {

  private static final String STEP_TEXT = String.join("\n",
      "Step Into Clinical Decision Support for Immunizations version 5.3.3",
      "",
      "VACCINATIONS RECOMMENDED 12/17/2026",
      "Forecasting Zoster status due dose 1 due 03/01/2006 valid 03/01/2006 ",
      "",
      "VACCINATIONS COMPLETE OR NOT RECOMMENDED 12/17/2026",
      "Forecasting Pneumococcal status Complete",
      "",
      "IMMUNIZATION EVALUATION",
      "Vaccination #1: Pneumococcal conjugate PCV 20 given 01/01/2024 is a valid Pneumococcal dose 1",
      "Vaccination #2: Td (adult) given 01/01/2025 is a valid Pertussis dose 1",
      "",
      "Forecast generated 12/17/2026 using knowledge base USA-CDC-CDSI v4.65.",
      "");

  private static final String Z44 = "MSH|^~\\&|TEST|TEST|IIS|IIS|20261217||QBP^Q11^QBP_Q11|MSG1|P|2.5.1|||||||||Z44^CDCPHINVS\r"
      + "QPD|Z44^Request Evaluated Immunization History and Forecast Query^CDCPHINVS|Q1|X1^^^AIRA^MR|Test^Adult||19560301|F\r"
      + "RCP|I|\r";

  private HttpServer server;
  private volatile boolean engineRejects = false;
  private final AtomicInteger engineCalls = new AtomicInteger();
  private volatile String lastQuery;
  private Session dataSession;
  private OrgAccess orgAccess;
  private PatientReported patientReported;

  public void setUp() throws Exception {
    super.setUp();
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/step/forecast", exchange -> {
      engineCalls.incrementAndGet();
      lastQuery = exchange.getRequestURI().getRawQuery();
      byte[] bytes = (engineRejects ? "java.lang.IllegalArgumentException: Unrecognized cvx code" : STEP_TEXT).getBytes(StandardCharsets.UTF_8);
      exchange.sendResponseHeaders(engineRejects ? 500 : 200, bytes.length);
      try (OutputStream out = exchange.getResponseBody()) {
        out.write(bytes);
      }
    });
    server.start();

    dataSession = HibernateSessionFactoryBuilder.buildSessionFactory().openSession();
    Transaction transaction = dataSession.beginTransaction();
    OrgMaster orgMaster = new OrgMaster();
    orgMaster.setOrganizationName("STEPFC" + System.nanoTime());
    dataSession.save(orgMaster);
    orgAccess = new OrgAccess();
    orgAccess.setOrg(orgMaster);
    orgAccess.setAccessName("step-fc-" + System.nanoTime());
    orgAccess.setAccessKey("not-a-real-key");
    dataSession.save(orgAccess);

    PatientMaster patient = new PatientMaster();
    patient.setOrgMaster(orgMaster);
    patient.setPatientExternalLink("NEWERCVX1");
    patient.setPatientBirthDate(date("19560301"));
    dataSession.save(patient);
    patientReported = new PatientReported();
    patientReported.setOrgReported(orgMaster);
    patientReported.setPatient(patient);
    patientReported.setPatientReportedExternalLink("X1");
    patientReported.setPatientBirthDate(date("19560301"));
    patientReported.setPatientSex("F");
    patientReported.setReportedDate(new Date());
    patientReported.setUpdatedDate(new Date());
    dataSession.save(patientReported);
    addVaccination(patient, "216", "20240101");
    addVaccination(patient, "113", "20250101");
    transaction.commit();
  }

  private void addVaccination(PatientMaster patient, String cvx, String given) throws Exception {
    VaccinationMaster vaccination = new VaccinationMaster();
    vaccination.setPatient(patient);
    vaccination.setVaccineCvxCode(cvx);
    vaccination.setAdministeredDate(date(given));
    dataSession.save(vaccination);
    VaccinationReported reported = new VaccinationReported();
    reported.setPatientReported(patientReported);
    reported.setVaccination(vaccination);
    reported.setVaccineCvxCode(cvx);
    reported.setAdministeredDate(date(given));
    reported.setReportedDate(new Date());
    reported.setUpdatedDate(new Date());
    reported.setActionCode("A");
    dataSession.save(reported);
    vaccination.setVaccinationReported(reported);
    dataSession.update(vaccination);
  }

  public void tearDown() throws Exception {
    server.stop(0);
    dataSession.close();
    super.tearDown();
  }

  private static Date date(String yyyymmdd) throws Exception {
    return new SimpleDateFormat("yyyyMMdd").parse(yyyymmdd);
  }

  private String respond() {
    IncomingMessageHandler handler = new IncomingMessageHandler(dataSession) {
      @Override
      public void recordMessageReceived(String message, PatientReported patientReported,
          String messageResponse, String categoryRequest, String categoryResponse,
          OrgMaster orgMaster) {
        // The test schema stores a response in 255 characters; the response is checked directly.
      }

      @Override
      protected Software forecastSoftware(Set<ProcessingFlavor> processingFlavorSet) {
        return new StepSoftware("http://127.0.0.1:" + server.getAddress().getPort() + "/step/forecast");
      }
    };
    return handler.buildRSP(new HL7Reader(Z44), Z44, patientReported, orgAccess,
        new ArrayList<PatientReported>(), new ArrayList<ProcessingException>());
  }

  public void testStepAnswersTheForecastAndEvaluation() {
    String response = respond();

    assertEquals(1, engineCalls.get());
    assertTrue(lastQuery, lastQuery.contains("patientDob=19560301"));
    assertTrue(lastQuery, lastQuery.contains("vaccineCvx1=216") || lastQuery.contains("vaccineCvx2=216"));
    assertTrue(lastQuery, lastQuery.contains("resultFormat=text"));
    assertTrue(response, response.contains("MSA|AA|MSG1"));
    assertTrue(response, response.contains("216^Pneumococcal conjugate PCV20"));
    assertTrue(response, response.contains("59781-5^Dose validity^LN|1|Y^Y^99107"));
    // Step's forecast rows: Zoster due, Pneumococcal complete.
    assertTrue(response, response.contains("187^RZV (Shingrix)^CVX"));
    assertTrue(response, response.contains("59783-1^Status in series^LN|3|D^Due^99106"));
    assertTrue(response, response.contains("152^Pneumococcal^CVX"));
    assertFalse(response, response.contains("Evaluation and forecast not returned"));
  }

  public void testAStepErrorIsReportedNotSilentlyDropped() {
    engineRejects = true;

    String response = respond();

    assertEquals(1, engineCalls.get());
    assertTrue(response, response.contains("MSA|AA|MSG1"));
    assertTrue(response, response.contains("216^Pneumococcal conjugate PCV20"));
    assertTrue(response, response.contains("ERR|||207^Application internal error^HL70357|I|"));
    assertTrue(response, response.contains("Evaluation and forecast not returned"));
    assertFalse(response, response.contains("59781-5"));
    assertFalse(response, response.contains("patientDob="));
  }

  public void testStepIsTheDefaultEngineAndFlavorsPickTheOthers() throws Exception {
    IncomingMessageHandler handler = new IncomingMessageHandler(dataSession);

    Software step = handler.forecastSoftware(ProcessingFlavor.getProcessingStyle("RBDEMO"));
    assertTrue(step instanceof StepSoftware);
    assertEquals(IncomingMessageHandler.STEP_FORECAST_URL, step.getServiceUrl());
    assertTrue(IncomingMessageHandler.forecastConnector(step)
        instanceof org.immregistries.iis.kernal.logic.step.StepForecastConnector);
    assertTrue(handler.forecastSoftware(ProcessingFlavor.getProcessingStyle("Clinic Step")) instanceof StepSoftware);

    Software loneStar = handler.forecastSoftware(ProcessingFlavor.getProcessingStyle("Clinic LoneStar"));
    assertFalse(loneStar instanceof StepSoftware);
    assertEquals(Service.LSVF, loneStar.getService());
    assertEquals(IncomingMessageHandler.LONESTAR_FORECAST_URL, loneStar.getServiceUrl());

    Software ice = handler.forecastSoftware(ProcessingFlavor.getProcessingStyle("Clinic LoneStar Ice"));
    assertEquals(Service.ICE, ice.getService());
    assertEquals(IncomingMessageHandler.ICE_FORECAST_URL, ice.getServiceUrl());
  }
}
