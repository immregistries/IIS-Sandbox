package org.immregistries.iis.kernal.servlet;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import junit.framework.TestCase;
import org.immregistries.iis.kernal.model.MessageReceived;
import org.immregistries.iis.kernal.model.ObservationReported;
import org.immregistries.iis.kernal.model.PatientReported;

public class PatientServletTest extends TestCase {

  private static final String HOSTILE = "<script>alert(1)</script>";
  private static final String ESCAPED = "&lt;script&gt;alert(1)&lt;/script&gt;";

  public void testPrintPatientEscapesNameAndMrn() {
    PatientReported patient = new PatientReported();
    patient.setPatientReportedExternalLink("MRN" + HOSTILE);
    patient.setPatientNameLast("Last" + HOSTILE);
    patient.setPatientNameFirst("First" + HOSTILE);
    patient.setPatientNameMiddle("Middle" + HOSTILE);
    patient.setPatientBirthDate(new Date(0L));

    String html = renderPatient(patient);

    assertTrue(html.contains("MRN" + ESCAPED));
    assertTrue(html.contains("Last" + ESCAPED));
    assertTrue(html.contains("First" + ESCAPED));
    assertTrue(html.contains("Middle" + ESCAPED));
    assertFalse("raw markup must not appear in the patient table", html.contains(HOSTILE));
    assertFalse(html.contains("<script>"));
  }

  public void testPrintMessageReceivedEscapesCategoriesAndBodies() {
    MessageReceived message = new MessageReceived();
    message.setCategoryRequest("REQ" + HOSTILE);
    message.setCategoryResponse("RESP" + HOSTILE);
    message.setMessageRequest("MSH|" + HOSTILE);
    message.setMessageResponse("MSA|" + HOSTILE);
    message.setReportedDate(new Date(0L));

    String html = renderMessage(message);

    assertTrue(html.contains("REQ" + ESCAPED));
    assertTrue(html.contains("RESP" + ESCAPED));
    assertTrue(html.contains("MSH|" + ESCAPED));
    assertTrue(html.contains("MSA|" + ESCAPED));
    assertFalse("raw markup must not appear in message HTML", html.contains(HOSTILE));
    assertFalse(html.contains("<script>"));
  }

  public void testPrintObservationsEscapesLabelsAndCodes() {
    ObservationReported observation = new ObservationReported();
    observation.setIdentifierLabel("IdLabel" + HOSTILE);
    observation.setIdentifierCode("IdCode" + HOSTILE);
    observation.setIdentifierTable("");
    observation.setValueType("CE");
    observation.setValueLabel("ValLabel" + HOSTILE);
    observation.setValueCode("ValCode" + HOSTILE);
    observation.setValueTable("");

    List<ObservationReported> list = new ArrayList<>();
    list.add(observation);
    String html = renderObservations(list);

    assertTrue(html.contains("IdLabel" + ESCAPED));
    assertTrue(html.contains("IdCode" + ESCAPED));
    assertTrue(html.contains("ValLabel" + ESCAPED));
    assertTrue(html.contains("ValCode" + ESCAPED));
    assertFalse("raw markup must not appear in the observation table", html.contains(HOSTILE));
    assertFalse(html.contains("<script>"));
  }

  private static String renderPatient(PatientReported patient) {
    StringWriter sw = new StringWriter();
    PrintWriter out = new PrintWriter(sw);
    new PatientServlet().printPatient(out, patient);
    out.flush();
    return sw.toString();
  }

  private static String renderMessage(MessageReceived message) {
    StringWriter sw = new StringWriter();
    PrintWriter out = new PrintWriter(sw);
    PatientServlet.printMessageReceived(out, message);
    out.flush();
    return sw.toString();
  }

  private static String renderObservations(List<ObservationReported> list) {
    StringWriter sw = new StringWriter();
    PrintWriter out = new PrintWriter(sw);
    new PatientServlet().printObservations(out, list);
    out.flush();
    return sw.toString();
  }
}
