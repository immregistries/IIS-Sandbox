package org.immregistries.iis.kernal.logic.rb;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.immregistries.iis.kernal.logic.step.StepObservation;

/**
 * Splits the contextual conditions of a risk-based query (Z45) between StepIntoCDSi and the scripted
 * table.
 *
 * A condition is sent to Step as an observation when its code system is accepted (99CDS, 99CDC or
 * empty), its code is a CDSi observation code, and its value is Y. Condition 170 (onset of
 * pregnancy) carries a date instead of Y/N and is sent with that date.
 *
 * Every other condition stays with the scripted table, which answers it as before: a scripted row
 * for a condition the script has a rule for, a warning ERR 207/8 for a known code the script does
 * not use, and a warning ERR 207/2207 for a code or code system it does not recognize. A condition
 * sent to Step is not answered by the script and gets no scripted ERR.
 */
public class RiskBasedStepObservations {

  /** Condition 170, the onset (estimated date of conception) of pregnancy, sent with its date. */
  public static final String PREGNANCY_ONSET_CODE = "170";

  /**
   * The observation codes of the CDSi supporting data (ScheduleSupportingData, v4.65). Step rejects
   * the whole forecast when it is sent an observation code it does not know, so only these codes
   * are sent.
   */
  private static final Set<String> CDSI_OBSERVATION_CODES =
      Collections.unmodifiableSet(new HashSet<String>(Arrays.asList(
          "001", "002", "003", "004", "005", "006", "007", "008", "009", "010", "011", "012",
          "013", "014", "015", "016", "017", "018", "019", "020", "021", "022", "023", "024",
          "025", "026", "027", "028", "029", "030", "031", "032", "033", "034", "035", "036",
          "037", "038", "039", "040", "041", "042", "043", "044", "045", "046", "047", "048",
          "049", "050", "051", "052", "053", "054", "055", "056", "057", "058", "059", "060",
          "061", "062", "063", "064", "065", "066", "068", "069", "070", "071", "072", "073",
          "074", "075", "076", "077", "078", "079", "080", "081", "082", "083", "084", "085",
          "086", "087", "088", "089", "090", "091", "092", "093", "094", "095", "096", "097",
          "098", "099", "100", "101", "102", "103", "104", "105", "106", "107", "108", "109",
          "110", "111", "112", "113", "114", "115", "116", "117", "118", "119", "120", "121",
          "122", "123", "124", "125", "126", "127", "128", "129", "130", "131", "132", "133",
          "134", "135", "136", "137", "138", "139", "140", "141", "142", "143", "144", "145",
          "146", "147", "148", "149", "150", "151", "152", "153", "154", "155", "156", "157",
          "158", "159", "160", "161", "162", "163", "164", "165", "166", "167", "168", "169",
          "170", "171", "172", "173", "174", "175", "176", "177", "178", "179", "180", "181",
          "182", "183", "184", "185", "186", "187", "188", "189", "190", "191", "192", "193",
          "194", "195", "196", "197", "198", "199", "200", "201", "202", "203", "204", "205",
          "206", "207", "208", "209", "210", "211", "212", "213", "214", "215", "216", "217",
          "218", "219", "220", "221", "222", "223", "224", "225", "226", "227", "228", "229",
          "230", "231", "232", "233", "234", "235", "236", "237", "238", "239", "240", "241",
          "242", "243", "244", "245", "246", "247", "248", "249", "250", "251", "252", "253",
          "254", "256", "257", "258", "259", "260", "261", "262", "263", "264", "265", "266",
          "267", "268", "269", "270", "271", "272", "273", "274", "275", "276", "277", "278",
          "279")));

  /** The result of the split, in query order. */
  public static class Split {
    private final List<StepObservation> stepObservations = new ArrayList<StepObservation>();
    private final List<ContextualCondition> sentToStep = new ArrayList<ContextualCondition>();
    private final List<ContextualCondition> scripted = new ArrayList<ContextualCondition>();

    public List<StepObservation> getStepObservations() {
      return stepObservations;
    }

    /** The conditions that were sent to Step as observations. */
    public List<ContextualCondition> getSentToStep() {
      return sentToStep;
    }

    /** The conditions left to the scripted table. */
    public List<ContextualCondition> getScripted() {
      return scripted;
    }
  }

  private RiskBasedStepObservations() {}

  public static boolean isCdsiObservationCode(String code) {
    return code != null && CDSI_OBSERVATION_CODES.contains(code);
  }

  /** The observation Step receives for this condition, or null when Step does not get it. */
  public static StepObservation toStepObservation(ContextualCondition condition) {
    if (!RiskBasedForecast.isCodeSystemOk(condition)) {
      return null;
    }
    String code = condition.getCode();
    if (!isCdsiObservationCode(code)) {
      return null;
    }
    if (PREGNANCY_ONSET_CODE.equals(code)) {
      Date onset = condition.getDateValue();
      return onset == null ? null : new StepObservation(code, onset);
    }
    if (condition.isTrue()) {
      return new StepObservation(code, null);
    }
    return null;
  }

  public static Split split(List<ContextualCondition> conditions) {
    Split split = new Split();
    for (ContextualCondition condition : conditions) {
      StepObservation observation = toStepObservation(condition);
      if (observation != null) {
        split.stepObservations.add(observation);
        split.sentToStep.add(condition);
      } else {
        split.scripted.add(condition);
      }
    }
    return split;
  }
}
