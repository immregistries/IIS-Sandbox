package org.immregistries.iis.kernal.logic.rb;

import java.text.SimpleDateFormat;
import java.util.List;
import junit.framework.TestCase;
import org.immregistries.iis.kernal.logic.step.StepForecastConnector;
import org.immregistries.iis.kernal.logic.step.StepObservation;
import org.immregistries.smm.tester.manager.HL7Reader;

/** Which contextual conditions of a Z45 query go to StepIntoCDSi, and how they are written. */
public class RiskBasedStepObservationsTest extends TestCase {

  private static final String QPD =
      "MSH|^~\\&|EHR|CLINIC|IIS|IIS|20261029120000-0500||QBP^Q11^QBP_Q11|Q1|P|2.5.1|||ER|AL|||||Z45^CDCPHINVS\r"
          + "QPD|Z45^Request Evaluated Immunization History and Risk-Based Forecast^CDCPHINVS|Q1|MP1001^^^RBDEMO^MR|DemoPreg^Maria^^^^^L|DemoMom^Mother^^^^^M|19950412|F\r";

  private RiskBasedStepObservations.Split split(String obx) {
    List<ContextualCondition> conditions =
        ContextualConditionParser.parse(new HL7Reader(QPD + obx + "RCP|I|\r"));
    return RiskBasedStepObservations.split(conditions);
  }

  private static String codes(List<StepObservation> observations) {
    StringBuilder sb = new StringBuilder();
    for (StepObservation observation : observations) {
      if (sb.length() > 0) {
        sb.append(',');
      }
      sb.append(observation.getCode());
    }
    return sb.toString();
  }

  public void testPregnancyAndOnsetDateGoToStep() throws Exception {
    RiskBasedStepObservations.Split split = split(
        "OBX|1|ID|007^Patient is currently pregnant^99CDS|1|Y||||||F\r"
            + "OBX|2|DT|170^Onset of pregnancy^99CDS|2|20260701||||||F\r");
    assertEquals("007,170", codes(split.getStepObservations()));
    assertNull(split.getStepObservations().get(0).getDate());
    assertEquals(new SimpleDateFormat("yyyyMMdd").parse("20260701"),
        split.getStepObservations().get(1).getDate());
    assertEquals(0, split.getScripted().size());
    assertEquals("&observationCode1=007&observationCode2=170&observationDate2=20260701",
        StepForecastConnector.createObservationQueryString(split.getStepObservations()));
  }

  public void testLowerCaseYesAndCodeSystemTypoAreAccepted() {
    RiskBasedStepObservations.Split split =
        split("OBX|1|ID|055^Healthcare personnel^99CDC|1|y||||||F\r");
    assertEquals("055", codes(split.getStepObservations()));
  }

  public void testConditionsNotSentStayWithTheScript() {
    RiskBasedStepObservations.Split split = split(
        "OBX|1|ID|007^Patient is currently pregnant^99CDS|1|N||||||F\r"
            + "OBX|2|DT|170^Onset of pregnancy^99CDS|2|notadate||||||F\r"
            + "OBX|3|ID|999^Unrecognized condition^99CDS|3|Y||||||F\r"
            + "OBX|4|ID|055^Healthcare personnel^LN|4|Y||||||F\r"
            + "OBX|5|ID|067^Not a CDSi observation^99CDS|5|Y||||||F\r");
    assertEquals(0, split.getStepObservations().size());
    assertEquals(5, split.getScripted().size());
  }

  public void testHybridSplitKeepsQueryOrder() {
    RiskBasedStepObservations.Split split = split(
        "OBX|1|ID|055^Healthcare personnel^99CDS|1|Y||||||F\r"
            + "OBX|2|ID|999^Unrecognized condition^99CDS|2|Y||||||F\r"
            + "OBX|3|ID|278^Birth mother received RSV vaccine during pregnancy^99CDS|3|Y||||||F\r"
            + "OBX|4|ID|016^Chronic heart disease^99CDS|4|N||||||F\r");
    assertEquals("055,278", codes(split.getStepObservations()));
    assertEquals(2, split.getScripted().size());
    assertEquals("999", split.getScripted().get(0).getCode());
    assertEquals("016", split.getScripted().get(1).getCode());
    assertEquals("&observationCode1=055&observationCode2=278",
        StepForecastConnector.createObservationQueryString(split.getStepObservations()));
  }

  public void testOnsetWithoutPregnancyFlagIsStillSent() {
    RiskBasedStepObservations.Split split =
        split("OBX|1|DT|170^Onset of pregnancy^99CDS|1|20260701||||||F\r");
    assertEquals("170", codes(split.getStepObservations()));
  }

  public void testCdsiObservationCodeList() {
    assertTrue(RiskBasedStepObservations.isCdsiObservationCode("001"));
    assertTrue(RiskBasedStepObservations.isCdsiObservationCode("279"));
    assertFalse(RiskBasedStepObservations.isCdsiObservationCode("067"));
    assertFalse(RiskBasedStepObservations.isCdsiObservationCode("255"));
    assertFalse(RiskBasedStepObservations.isCdsiObservationCode("999"));
    assertFalse(RiskBasedStepObservations.isCdsiObservationCode(null));
  }

  public void testNoObservationsAddNothingToTheQuery() {
    assertEquals("", StepForecastConnector.createObservationQueryString(null));
    assertEquals("", StepForecastConnector.createObservationQueryString(
        new java.util.ArrayList<StepObservation>()));
  }
}
