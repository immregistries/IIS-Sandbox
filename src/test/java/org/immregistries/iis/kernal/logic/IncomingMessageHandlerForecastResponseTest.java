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
import org.immregistries.vfa.connect.model.Service;
import org.immregistries.vfa.connect.model.Software;

/**
 * A Z44 query for a patient whose history has doses with CVX codes newer than the forecast
 * connector library knows. The response must carry every dose, and when the forecast engine cannot
 * answer it must say so in an informational ERR segment instead of silently leaving the
 * evaluation and forecast out. The engine is a local fake server.
 */
public class IncomingMessageHandlerForecastResponseTest extends TestCase {

  private static final String LONESTAR_TEXT = String.join("\n",
      "Lone Star Vaccine Forecaster",
      "",
      "VACCINATIONS RECOMMENDED 12/14/2026",
      "Forecasting Zoster status not complete dose 1 due 03/01/2006 valid 03/01/2006 overdue 03/01/2006 finished 03/01/2156",
      "",
      "EVALUATION",
      "Vaccination #1: Pneumo given 01/01/2024 is a valid Pneumo dose 1.",
      "");

  private static final String Z44 = "MSH|^~\\&|TEST|TEST|IIS|IIS|20261214||QBP^Q11^QBP_Q11|MSG1|P|2.5.1|||||||||Z44^CDCPHINVS\r"
      + "QPD|Z44^Request Evaluated Immunization History and Forecast Query^CDCPHINVS|Q1|X1^^^AIRA^MR|Test^Adult||19560301|F\r"
      + "RCP|I|\r";

  private HttpServer server;
  private volatile boolean engineRejects = false;
  private final AtomicInteger engineCalls = new AtomicInteger();
  private Session dataSession;
  private OrgAccess orgAccess;
  private PatientReported patientReported;

  public void setUp() throws Exception {
    super.setUp();
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/lonestar/forecast", exchange -> {
      engineCalls.incrementAndGet();
      byte[] bytes = (engineRejects ? "Unknown vaccine CVX code" : LONESTAR_TEXT).getBytes(StandardCharsets.UTF_8);
      exchange.sendResponseHeaders(engineRejects ? 400 : 200, bytes.length);
      try (OutputStream out = exchange.getResponseBody()) {
        out.write(bytes);
      }
    });
    server.start();

    dataSession = HibernateSessionFactoryBuilder.buildSessionFactory().openSession();
    Transaction transaction = dataSession.beginTransaction();
    OrgMaster orgMaster = new OrgMaster();
    orgMaster.setOrganizationName("NEWERCVX" + System.nanoTime());
    dataSession.save(orgMaster);
    orgAccess = new OrgAccess();
    orgAccess.setOrg(orgMaster);
    orgAccess.setAccessName("newer-cvx-" + System.nanoTime());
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
        Software software = new Software();
        software.setServiceUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/lonestar/forecast");
        software.setService(Service.LSVF);
        return software;
      }
    };
    return handler.buildRSP(new HL7Reader(Z44), Z44, patientReported, orgAccess,
        new ArrayList<PatientReported>(), new ArrayList<ProcessingException>());
  }

  public void testTheResponseCarriesTheEvaluationOfANewerCodeDose() {
    String response = respond();

    assertEquals(1, engineCalls.get());
    assertTrue(response, response.contains("MSA|AA|MSG1"));
    assertTrue(response, response.contains("^CVX|") || response.contains("^CVX\r"));
    assertTrue(response, response.contains("216^Pneumococcal conjugate PCV20"));
    assertTrue(response, response.contains("113^"));
    // The LoneStar evaluation of the PCV20 dose, matched to that dose.
    assertTrue(response, response.contains("59781-5^Dose validity^LN|1|Y^Y^99107"));
    assertFalse(response, response.contains("Evaluation and forecast not returned"));
  }

  public void testAnEngineThatRejectsTheHistoryIsReportedNotSilentlyDropped() {
    engineRejects = true;

    String response = respond();

    assertEquals(1, engineCalls.get());
    // The query itself still succeeds and the doses are all returned.
    assertTrue(response, response.contains("MSA|AA|MSG1"));
    assertTrue(response, response.contains("216^Pneumococcal conjugate PCV20"));
    assertTrue(response, response.contains("113^"));
    // The missing evaluation and forecast are reported as information, not left out silently.
    assertTrue(response, response.contains("ERR|||207^Application internal error^HL70357|I|"));
    assertTrue(response, response.contains("Evaluation and forecast not returned"));
    assertFalse(response, response.contains("59781-5"));
    // The patient's query values stay out of the notice.
    assertFalse(response, response.contains("patientDob="));
  }
}
