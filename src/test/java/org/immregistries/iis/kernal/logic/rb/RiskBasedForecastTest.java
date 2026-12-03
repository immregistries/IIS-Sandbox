package org.immregistries.iis.kernal.logic.rb;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import junit.framework.TestCase;
import org.immregistries.smm.tester.manager.HL7Reader;

public class RiskBasedForecastTest extends TestCase {

  private static final String QPD =
      "MSH|^~\\&|EHR|CLINIC|IIS|IIS|20261029120000-0500||QBP^Q11^QBP_Q11|Q1|P|2.5.1|||ER|AL|||||Z45^CDCPHINVS\r"
          + "QPD|Z45^Request Evaluated Immunization History and Risk-Based Forecast^CDCPHINVS|Q1|MP1001^^^RBDEMO^MR|DemoPreg^Maria^^^^^L|DemoMom^Mother^^^^^M|19950412|F\r";
  private static final String RCP = "RCP|I|1^RD&Records&HL70126\r";

  private Date today;

  @Override
  protected void setUp() throws Exception {
    today = new SimpleDateFormat("yyyyMMdd").parse("20261029");
  }

  private List<ContextualCondition> parse(String obx) {
    return ContextualConditionParser.parse(new HL7Reader(QPD + obx + RCP));
  }

  private String forecast(String obx) {
    List<ContextualCondition> conditions = parse(obx);
    return RiskBasedForecast.writeForecast(RiskBasedForecast.build(conditions, today), today, 0, 0);
  }

  public void testParse() {
    List<ContextualCondition> conditions =
        parse("OBX|1|ID|007^Patient is currently pregnant^99CDS|1|Y||||||F\r"
            + "OBX|2|DT|170^Onset of pregnancy^99CDS|2|20260701||||||F\r");
    assertEquals(2, conditions.size());
    assertEquals("007", conditions.get(0).getCode());
    assertEquals("Patient is currently pregnant", conditions.get(0).getDescription());
    assertEquals("99CDS", conditions.get(0).getCodeSystem());
    assertEquals("ID", conditions.get(0).getValueType());
    assertTrue(conditions.get(0).isTrue());
    assertEquals(1, conditions.get(0).getObxPosition());
    assertEquals("170", conditions.get(1).getCode());
    assertEquals("20260701", conditions.get(1).getValue());
    assertNotNull(conditions.get(1).getDateValue());
    assertEquals(2, conditions.get(1).getObxPosition());
  }

  public void testParseNoObx() {
    assertEquals(0, parse("").size());
  }

  public void testPregnancyTdap() {
    String out = forecast("OBX|1|ID|007^Patient is currently pregnant^99CDS|1|Y||||||F\r"
        + "OBX|2|DT|170^Onset of pregnancy^99CDS|2|20260701||||||F\r");
    assertTrue(out, out.startsWith("RXA|0|1|20261029||998^No Vaccination Administered^CVX|999"));
    assertTrue(out, out.contains("OBX|1|CE|30956-7^Vaccine type^LN|1|115^Tdap^CVX||||||F\r"));
    assertTrue(out, out.contains("|59783-1^Status in series^LN|1|LA13422-3^On schedule^LN||"));
    // 27 weeks (189 days) after 20260701 is 20270106; 36 weeks (252 days) is 20270310
    assertTrue(out, out.contains("|30981-5^Earliest date^LN|1|20270106||"));
    assertTrue(out, out.contains("|30980-7^Recommended date^LN|1|20270106||"));
    assertTrue(out, out.contains("|59777-3^Latest date^LN|1|20270310||"));
    assertTrue(out, out.contains("|59779-9^Schedule used^LN|1|VXC16^ACIP^CDCPHINVS||"));
    assertTrue(out, out.contains("|99999-9^Vaccine Recommendation Category^LN|1|High-Risk^High-Risk^99VRC||"));
    assertTrue(out, out.contains(
        "|30982-3^Reason for Recommendation^LN|1|007^Patient is currently pregnant^99CDS||"));
    assertTrue(out, out.contains("|30982-3^Reason for Recommendation^LN|1|170^Onset of pregnancy^99CDS||"));
  }

  public void testPregnantNoIsNoRecommendation() {
    assertEquals("", forecast("OBX|1|ID|007^Patient is currently pregnant^99CDS|1|N||||||F\r"));
  }

  public void testRsvInfant() {
    String out = forecast(
        "OBX|1|ID|278^Birth mother received RSV vaccine during pregnancy^99CDS|1|Y||||||F\r");
    assertTrue(out, out.contains("|306^RSV-mAb (nirsevimab) - not needed^CVX||"));
    assertTrue(out, out.contains("LA27183-5^Immune^LN"));
    assertFalse(out, out.contains("Earliest date"));
    assertTrue(out, out.contains("|30982-3^Reason for Recommendation^LN|1|278^Birth mother"));
  }

  public void testHealthcareWorker() {
    String out = forecast("OBX|1|ID|055^Healthcare personnel^99CDS|1|Y||||||F\r");
    assertTrue(out, out.contains("|45^HepB^CVX||"));
    assertTrue(out, out.contains("|88^Influenza^CVX||"));
    // two groups: sub-IDs 1 and 2, each with a 055 reason
    assertTrue(out, out.contains("|30982-3^Reason for Recommendation^LN|1|055^Healthcare personnel^99CDS||"));
    assertTrue(out, out.contains("|30982-3^Reason for Recommendation^LN|2|055^Healthcare personnel^99CDS||"));
    assertTrue(out, out.contains("|30981-5^Earliest date^LN|2|20261029||"));
  }

  public void testUnknownCodeGetsErrNotRecommendation() {
    List<ContextualCondition> conditions =
        parse("OBX|1|ID|055^Healthcare personnel^99CDS|1|Y||||||F\r"
            + "OBX|2|ID|999^Something odd^99CDS|2|Y||||||F\r");
    List<ContextualCondition> unknown = RiskBasedForecast.findUnknown(conditions);
    assertEquals(1, unknown.size());
    String err =
        RiskBasedForecast.writeErrors(conditions, RiskBasedForecast.build(conditions, today));
    assertEquals("ERR||OBX^2^3|207^Application internal error^HL70357|W|"
        + "2207^Invalid value set^HL70533|999\\S\\Something odd\\S\\99CDS||"
        + "Contextual condition code '999' is not recognized, it was ignored\r", err);
    // known condition still produces its forecast
    assertEquals(2, RiskBasedForecast.build(conditions, today).size());
  }

  public void testOnlyUnknownCodeGivesNoForecast() {
    List<ContextualCondition> conditions =
        parse("OBX|1|ID|999^Something odd^99CDS|1|Y||||||F\r");
    assertEquals(0, RiskBasedForecast.build(conditions, today).size());
    assertEquals(1, RiskBasedForecast.findUnknown(conditions).size());
  }

  public void testCodeSystemTypoIsAcceptedButOtherSystemIsNot() {
    assertEquals(0, RiskBasedForecast
        .findUnknown(parse("OBX|1|ID|055^Healthcare personnel^99CDC|1|Y||||||F\r")).size());
    assertEquals(1, RiskBasedForecast
        .findUnknown(parse("OBX|1|ID|055^Healthcare personnel^LN|1|Y||||||F\r")).size());
  }

  private String errors(String obx) {
    List<ContextualCondition> conditions = parse(obx);
    return RiskBasedForecast.writeErrors(conditions, RiskBasedForecast.build(conditions, today));
  }

  private RiskBasedForecast.Disposition disposition(String obx, int index) {
    List<ContextualCondition> conditions = parse(obx);
    return RiskBasedForecast.classify(conditions.get(index),
        RiskBasedForecast.build(conditions, today));
  }

  private static final String PREGNANT =
      "OBX|1|ID|007^Patient is currently pregnant^99CDS|1|Y||||||F\r"
          + "OBX|2|DT|170^Onset of pregnancy^99CDS|2|20260701||||||F\r";

  private static final String ERR_207 = "207^Application internal error^HL70357|W|";

  public void testCategoryCodesAreConceptNames() {
    assertEquals("Routine", RiskBasedScript.CATEGORY_ROUTINE[0]);
    assertEquals("Routine", RiskBasedScript.CATEGORY_ROUTINE[1]);
    assertEquals("SCDM", RiskBasedScript.CATEGORY_SCDM[0]);
    assertEquals("SCDM", RiskBasedScript.CATEGORY_SCDM[1]);
    assertEquals("High-Risk", RiskBasedScript.CATEGORY_HIGH_RISK[0]);
    assertEquals("High-Risk", RiskBasedScript.CATEGORY_HIGH_RISK[1]);
    String out = forecast("OBX|1|ID|055^Healthcare personnel^99CDS|1|Y||||||F\r");
    assertTrue(out, out.contains("|99999-9^Vaccine Recommendation Category^LN|1|High-Risk^High-Risk^99VRC||"));
    assertTrue(out, out.contains("|99999-9^Vaccine Recommendation Category^LN|2|Routine^Routine^99VRC||"));
    assertFalse(out, out.contains("|H^High-Risk^"));
    assertFalse(out, out.contains("|R^Routine^"));
  }

  public void testLatestDateUsesLatestLoincAndNeverOverdue() {
    String out = forecast(PREGNANT);
    assertTrue(out, out.contains("|59777-3^Latest date^LN|1|20270310||"));
    assertFalse(out, out.contains("59778-1"));
    String flu = forecast("OBX|1|ID|055^Healthcare personnel^99CDS|1|Y||||||F\r");
    assertTrue(flu, flu.contains("|59777-3^Latest date^LN|2|20270127||"));
    assertFalse(flu, flu.contains("59778-1"));
  }

  public void testObservationOrderInsideAGroup() {
    String out = forecast(PREGNANT);
    int type = out.indexOf("|30956-7^");
    int status = out.indexOf("|59783-1^");
    int reason1 = out.indexOf("|30982-3^Reason for Recommendation^LN|1|007^");
    int reason2 = out.indexOf("|30982-3^Reason for Recommendation^LN|1|170^");
    int category = out.indexOf("|99999-9^");
    int schedule = out.indexOf("|59779-9^");
    int earliest = out.indexOf("|30981-5^");
    int recommended = out.indexOf("|30980-7^");
    int latest = out.indexOf("|59777-3^");
    assertTrue(out, type > 0);
    assertTrue(out, type < status);
    assertTrue(out, status < reason1);
    assertTrue(out, reason1 < reason2);
    assertTrue(out, reason2 < category);
    assertTrue(out, category < schedule);
    assertTrue(out, schedule < earliest);
    assertTrue(out, earliest < recommended);
    assertTrue(out, recommended < latest);
  }

  public void testObservationOrderWithoutDatesOrReasons() {
    String out = forecast(
        "OBX|1|ID|278^Birth mother received RSV vaccine during pregnancy^99CDS|1|Y||||||F\r");
    assertTrue(out, out.indexOf("|59783-1^") < out.indexOf("|30982-3^"));
    assertTrue(out, out.indexOf("|30982-3^") < out.indexOf("|99999-9^"));
    assertTrue(out, out.indexOf("|99999-9^") < out.indexOf("|59779-9^"));
  }

  public void testEscapeHl7() {
    assertEquals("a\\F\\b\\S\\c\\T\\d\\R\\e\\E\\f", RiskBasedForecast.escapeHl7("a|b^c&d~e\\f"));
    assertEquals("plain text", RiskBasedForecast.escapeHl7("plain text"));
    assertEquals("one two", RiskBasedForecast.escapeHl7("one\rtwo"));
  }

  public void testErr6EchoesObx3Escaped() {
    ContextualCondition condition = new ContextualCondition();
    condition.setCode("999");
    condition.setDescription("Odd | ^ & ~ thing");
    condition.setCodeSystem("99CDS");
    assertEquals("999\\S\\Odd \\F\\ \\S\\ \\T\\ \\R\\ thing\\S\\99CDS",
        RiskBasedForecast.echoCondition(condition));
    condition.setDescription("");
    condition.setCodeSystem("");
    assertEquals("999", RiskBasedForecast.echoCondition(condition));
    condition.setCodeSystem("99CDS");
    assertEquals("999\\S\\\\S\\99CDS", RiskBasedForecast.echoCondition(condition));
  }

  public void testUnrecognizedCodeIsErr207Err2207() {
    assertEquals("ERR||OBX^1^3|" + ERR_207 + "2207^Invalid value set^HL70533|"
        + "999\\S\\Something odd\\S\\99CDS||"
        + "Contextual condition code '999' is not recognized, it was ignored\r",
        errors("OBX|1|ID|999^Something odd^99CDS|1|Y||||||F\r"));
    assertEquals(RiskBasedForecast.Disposition.UNRECOGNIZED,
        disposition("OBX|1|ID|999^Something odd^99CDS|1|Y||||||F\r", 0));
  }

  public void testUnrecognizedCodeSystemIsErr207Err2207() {
    String err = errors("OBX|1|ID|055^Healthcare personnel^LN|1|Y||||||F\r");
    assertEquals("ERR||OBX^1^3|" + ERR_207 + "2207^Invalid value set^HL70533|"
        + "055\\S\\Healthcare personnel\\S\\LN||"
        + "Contextual condition code system 'LN' is not recognized (expected 99CDS), condition "
        + "'055' was ignored\r", err);
  }

  public void testNotConsideredConditionGetsErr207Err8() {
    String obx = "OBX|1|ID|016^Chronic heart disease^99CDS|1|Y||||||F\r";
    assertEquals(RiskBasedForecast.Disposition.NOT_CONSIDERED, disposition(obx, 0));
    assertEquals("ERR||OBX^1|" + ERR_207 + "8^Data was ignored^HL70533|"
        + "016\\S\\Chronic heart disease\\S\\99CDS||"
        + "Contextual condition '016' is understood but is not used by this forecast, it was "
        + "ignored\r", errors(obx));
    assertEquals("", forecast(obx));
  }

  public void testEveryKnownButUnusedCodeIsNotConsidered() {
    String[] unused = {"016", "023", "024", "053", "056", "057", "058"};
    for (String code : unused) {
      String obx = "OBX|1|ID|" + code + "^" + RiskBasedScript.getDescription(code)
          + "^99CDS|1|Y||||||F\r";
      assertEquals(code, RiskBasedForecast.Disposition.NOT_CONSIDERED, disposition(obx, 0));
      assertTrue(code, errors(obx).startsWith("ERR||OBX^1|" + ERR_207 + "8^Data was ignored"));
    }
  }

  public void testNotConsideredEvenWhenAssertedNegative() {
    String obx = "OBX|1|ID|016^Chronic heart disease^99CDS|1|N||||||F\r";
    assertEquals(RiskBasedForecast.Disposition.NOT_CONSIDERED, disposition(obx, 0));
    assertTrue(errors(obx), errors(obx).startsWith("ERR||OBX^1|"));
  }

  public void testNoImpactConditionsAreOmitted() {
    String no = "OBX|1|ID|007^Patient is currently pregnant^99CDS|1|N||||||F\r";
    assertEquals(RiskBasedForecast.Disposition.NO_IMPACT, disposition(no, 0));
    assertEquals("", errors(no));
    assertEquals("", forecast(no));
    String dateOnly = "OBX|1|DT|170^Onset of pregnancy^99CDS|1|20260701||||||F\r";
    assertEquals(RiskBasedForecast.Disposition.NO_IMPACT, disposition(dateOnly, 0));
    assertEquals("", errors(dateOnly));
    assertEquals("", forecast(dateOnly));
    String rsvNo = "OBX|1|ID|278^Birth mother received RSV vaccine during pregnancy^99CDS|1|N||||||F\r";
    assertEquals(RiskBasedForecast.Disposition.NO_IMPACT, disposition(rsvNo, 0));
    assertEquals("", errors(rsvNo));
  }

  public void testImpactedConditionsAreReasonsAndHaveNoErr() {
    assertEquals(RiskBasedForecast.Disposition.IMPACTED, disposition(PREGNANT, 0));
    assertEquals(RiskBasedForecast.Disposition.IMPACTED, disposition(PREGNANT, 1));
    assertEquals("", errors(PREGNANT));
    assertTrue(forecast(PREGNANT).contains("|30982-3^Reason for Recommendation^LN|1|170^"));
  }

  public void testMixedDispositionsKeepQueryOrder() {
    String obx = "OBX|1|ID|055^Healthcare personnel^99CDS|1|Y||||||F\r"
        + "OBX|2|ID|016^Chronic heart disease^99CDS|2|Y||||||F\r"
        + "OBX|3|ID|999^Something odd^99CDS|3|Y||||||F\r"
        + "OBX|4|ID|278^Birth mother received RSV vaccine during pregnancy^99CDS|4|N||||||F\r";
    String[] lines = errors(obx).split("\r");
    assertEquals(2, lines.length);
    assertTrue(lines[0], lines[0].startsWith("ERR||OBX^2|" + ERR_207 + "8^Data was ignored"));
    assertTrue(lines[1], lines[1].startsWith("ERR||OBX^3^3|" + ERR_207 + "2207^Invalid value set"));
    String out = forecast(obx);
    assertTrue(out, out.contains("|45^HepB^CVX||"));
    assertTrue(out, out.contains("|88^Influenza^CVX||"));
    assertFalse(out, out.contains("306^"));
  }
}
