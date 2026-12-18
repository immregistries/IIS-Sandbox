package org.immregistries.iis.kernal.logic.rb;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the scripted risk-based forecast for a Z45 query and writes it as HL7 segments, plus the
 * ERR segments for conditions the script does not recognize.
 */
public class RiskBasedForecast {

  /** LOINC for the vaccine recommendation category. None is assigned yet: placeholder. */
  public static final String CATEGORY_LOINC = "99999-9";
  public static final String CATEGORY_LOINC_LABEL = "Vaccine Recommendation Category";
  public static final String CATEGORY_TABLE = "99VRC";
  public static final String SCHEDULE_USED_LOINC = "59779-9";
  public static final String SCHEDULE_USED_VALUE = "VXC16^ACIP^CDCPHINVS";
  public static final String REASON_LOINC = "30982-3";
  public static final String REASON_LABEL = "Reason for Recommendation";
  /** ERR-3 for a contextual condition problem, and the ERR-5 values used with it. */
  public static final String ERR3_APPLICATION_ERROR = "207^Application internal error^HL70357";
  public static final String ERR5_INVALID_VALUE_SET = "2207^Invalid value set^HL70533";
  public static final String ERR5_DATA_IGNORED = "8^Data was ignored^HL70533";

  /** One recommendation (one OBX sub-ID group in the response). */
  public static class Recommendation {
    public String cvx;
    public String cvxLabel;
    public String[] status;
    public String[] category;
    public Date earliest;
    public Date recommended;
    public Date latest;
    public List<ContextualCondition> reasons = new ArrayList<ContextualCondition>();
  }

  private RiskBasedForecast() {}

  /** Conditions that are not in the script's table. One ERR is sent per such condition. */
  public static List<ContextualCondition> findUnknown(List<ContextualCondition> conditions) {
    List<ContextualCondition> unknown = new ArrayList<ContextualCondition>();
    for (ContextualCondition condition : conditions) {
      if (!isCodeSystemOk(condition) || !RiskBasedScript.isKnownCode(condition.getCode())) {
        unknown.add(condition);
      }
    }
    return unknown;
  }

  /** 99CDC is accepted too, because the draft uses both spellings. */
  /** 99CDS, 99CDC or an empty code system. */
  public static boolean isCodeSystemOk(ContextualCondition condition) {
    String system = condition.getCodeSystem();
    return system.equals("") || system.equals(ContextualCondition.CODE_SYSTEM)
        || system.equals("99CDC");
  }

  public static List<Recommendation> build(List<ContextualCondition> conditions, Date today) {
    Map<String, Recommendation> byCvx = new LinkedHashMap<String, Recommendation>();
    for (ContextualCondition condition : conditions) {
      if (!isCodeSystemOk(condition) || !isActive(condition)) {
        continue;
      }
      for (RiskBasedScript.Rule rule : RiskBasedScript.getRulesForCondition(condition.getCode())) {
        Recommendation recommendation = byCvx.get(rule.cvx);
        if (recommendation == null) {
          recommendation = new Recommendation();
          recommendation.cvx = rule.cvx;
          recommendation.cvxLabel = rule.cvxLabel;
          recommendation.status = rule.status;
          recommendation.category = rule.category;
          applyDates(recommendation, rule, conditions, today);
          byCvx.put(rule.cvx, recommendation);
        }
        recommendation.reasons.add(condition);
        for (String echoCode : rule.alsoEchoCodes) {
          for (ContextualCondition other : conditions) {
            if (other.getCode().equals(echoCode) && !recommendation.reasons.contains(other)) {
              recommendation.reasons.add(other);
            }
          }
        }
      }
    }
    return new ArrayList<Recommendation>(byCvx.values());
  }

  /** A Y/N condition applies only when Y. Other value types (dates) apply when present. */
  private static boolean isActive(ContextualCondition condition) {
    if ("ID".equals(condition.getValueType()) || "N".equalsIgnoreCase(condition.getValue())) {
      return condition.isTrue();
    }
    return !condition.getValue().equals("");
  }

  private static void applyDates(Recommendation recommendation, RiskBasedScript.Rule rule,
      List<ContextualCondition> conditions, Date today) {
    Date base = null;
    if (rule.dateRule == RiskBasedScript.DateRule.FROM_TODAY) {
      base = today;
    } else if (rule.dateRule == RiskBasedScript.DateRule.FROM_CONDITION_DATE) {
      for (ContextualCondition condition : conditions) {
        if (condition.getCode().equals(rule.dateConditionCode)) {
          base = condition.getDateValue();
        }
      }
    }
    if (base != null) {
      recommendation.earliest = addDays(base, rule.earliestDays);
      recommendation.recommended = addDays(base, rule.recommendedDays);
      recommendation.latest = addDays(base, rule.latestDays);
    }
  }

  private static Date addDays(Date date, int days) {
    Calendar calendar = Calendar.getInstance();
    calendar.setTime(date);
    calendar.add(Calendar.DAY_OF_MONTH, days);
    return calendar.getTime();
  }

  /**
   * Writes the RXA (998, no vaccination administered) followed by the OBX segments of every
   * recommendation. The caller prints the ORC before this. Returns an empty string when there are
   * no recommendations.
   *
   * Order inside a recommendation group: vaccine type, status in series, one reason per condition,
   * category, schedule used, then the dates last.
   *
   * The date observations are 30981-5 earliest, 30980-7 recommended and 59777-3 latest. 59778-1 is
   * the overdue date; the script has no overdue rule, so it never sends it.
   */
  public static String writeForecast(List<Recommendation> recommendations, Date today,
      int obxSetId, int obsSubId) {
    if (recommendations.isEmpty()) {
      return "";
    }
    SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd");
    StringBuilder sb = new StringBuilder();
    sb.append("RXA|0|1|" + sdf.format(today) + "||998^No Vaccination Administered^CVX|999||||||||||||||NA\r");
    for (Recommendation recommendation : recommendations) {
      obsSubId++;
      obxSetId = obx(sb, obxSetId, "CE", "30956-7^Vaccine type^LN", obsSubId,
          recommendation.cvx + "^" + recommendation.cvxLabel + "^CVX");
      obxSetId = obx(sb, obxSetId, "CE", "59783-1^Status in series^LN", obsSubId,
          recommendation.status[0] + "^" + recommendation.status[1] + "^LN");
      for (ContextualCondition reason : recommendation.reasons) {
        String description = reason.getDescription();
        if (description.equals("")) {
          description = RiskBasedScript.getDescription(reason.getCode());
        }
        obxSetId = obx(sb, obxSetId, "CE", REASON_LOINC + "^" + REASON_LABEL + "^LN", obsSubId,
            reason.getCode() + "^" + description + "^" + ContextualCondition.CODE_SYSTEM);
      }
      obxSetId = obx(sb, obxSetId, "CE",
          CATEGORY_LOINC + "^" + CATEGORY_LOINC_LABEL + "^LN", obsSubId,
          recommendation.category[0] + "^" + recommendation.category[1] + "^" + CATEGORY_TABLE);
      obxSetId = obx(sb, obxSetId, "CE", SCHEDULE_USED_LOINC + "^Schedule used^LN", obsSubId,
          SCHEDULE_USED_VALUE);
      if (recommendation.earliest != null) {
        obxSetId = obx(sb, obxSetId, "DT", "30981-5^Earliest date^LN", obsSubId,
            sdf.format(recommendation.earliest));
        obxSetId = obx(sb, obxSetId, "DT", "30980-7^Recommended date^LN", obsSubId,
            sdf.format(recommendation.recommended));
        obxSetId = obx(sb, obxSetId, "DT", "59777-3^Latest date^LN", obsSubId,
            sdf.format(recommendation.latest));
      }
    }
    return sb.toString();
  }

  private static int obx(StringBuilder sb, int obxSetId, String valueType, String identifier,
      int obsSubId, String value) {
    obxSetId++;
    sb.append("OBX|" + obxSetId + "|" + valueType + "|" + identifier + "|" + obsSubId + "|" + value
        + "||||||F\r");
    return obxSetId;
  }

  /** What happened to one submitted contextual condition. */
  public enum Disposition {
    /** Understood and it changed a forecast: returned as a reason for recommendation. */
    IMPACTED,
    /** Understood and considered, but it changed no forecast: nothing is returned. */
    NO_IMPACT,
    /** Understood, but the script does not use it: returned as a warning ERR. */
    NOT_CONSIDERED,
    /** Unknown code or code system: returned as a warning ERR. */
    UNRECOGNIZED
  }

  /** Decides the disposition of a condition, given the recommendations built from the query. */
  public static Disposition classify(ContextualCondition condition,
      List<Recommendation> recommendations) {
    if (!isCodeSystemOk(condition) || !RiskBasedScript.isKnownCode(condition.getCode())) {
      return Disposition.UNRECOGNIZED;
    }
    for (Recommendation recommendation : recommendations) {
      if (recommendation.reasons.contains(condition)) {
        return Disposition.IMPACTED;
      }
    }
    if (!RiskBasedScript.isUsed(condition.getCode())) {
      return Disposition.NOT_CONSIDERED;
    }
    return Disposition.NO_IMPACT;
  }

  /**
   * One warning ERR segment per condition that was not recognized or not considered, in query
   * order. The query is not rejected. Impacted conditions are returned as reasons in the forecast
   * and conditions with no impact are not returned.
   *
   * Unrecognized: ERR-2 points at OBX-3, ERR-3 is 207, ERR-5 is 2207 (invalid value set). Not
   * considered: ERR-2 is the OBX segment, ERR-3 is 207, ERR-5 is 8 (data was ignored). ERR-6 echoes
   * the submitted OBX-3 with HL7 escaping.
   */
  public static String writeErrors(List<ContextualCondition> conditions,
      List<Recommendation> recommendations) {
    StringBuilder sb = new StringBuilder();
    for (ContextualCondition condition : conditions) {
      Disposition disposition = classify(condition, recommendations);
      if (disposition == Disposition.UNRECOGNIZED) {
        String message;
        if (!isCodeSystemOk(condition)) {
          message = "Contextual condition code system '" + condition.getCodeSystem()
              + "' is not recognized (expected 99CDS), condition '" + condition.getCode()
              + "' was ignored";
        } else {
          message = "Contextual condition code '" + condition.getCode()
              + "' is not recognized, it was ignored";
        }
        appendErr(sb, "OBX^" + condition.getObxPosition() + "^3", ERR3_APPLICATION_ERROR,
            ERR5_INVALID_VALUE_SET, condition, message);
      } else if (disposition == Disposition.NOT_CONSIDERED) {
        appendErr(sb, "OBX^" + condition.getObxPosition(), ERR3_APPLICATION_ERROR,
            ERR5_DATA_IGNORED, condition, "Contextual condition '" + condition.getCode()
                + "' is understood but is not used by this forecast, it was ignored");
      }
    }
    return sb.toString();
  }

  private static void appendErr(StringBuilder sb, String location, String hl7Error,
      String applicationError, ContextualCondition condition, String message) {
    sb.append("ERR||").append(location).append('|').append(hl7Error).append("|W|")
        .append(applicationError).append('|').append(echoCondition(condition)).append("||")
        .append(escapeHl7(message)).append('\r');
  }

  /** The submitted OBX-3 (code, description, code system) as an escaped single value. */
  static String echoCondition(ContextualCondition condition) {
    String[] parts = {condition.getCode(), condition.getDescription(), condition.getCodeSystem()};
    int last = parts.length;
    while (last > 1 && parts[last - 1].equals("")) {
      last--;
    }
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < last; i++) {
      if (i > 0) {
        sb.append("\\S\\");
      }
      sb.append(escapeHl7(parts[i]));
    }
    return sb.toString();
  }

  /** Escapes the HL7 delimiters so that a value can sit inside a single field component. */
  public static String escapeHl7(String value) {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < value.length(); i++) {
      char c = value.charAt(i);
      switch (c) {
        case '\\':
          sb.append("\\E\\");
          break;
        case '|':
          sb.append("\\F\\");
          break;
        case '^':
          sb.append("\\S\\");
          break;
        case '&':
          sb.append("\\T\\");
          break;
        case '~':
          sb.append("\\R\\");
          break;
        case '\r':
        case '\n':
          sb.append(' ');
          break;
        default:
          sb.append(c);
      }
    }
    return sb.toString();
  }
}
