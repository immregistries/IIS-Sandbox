package org.immregistries.iis.kernal.logic;

import java.util.List;
import org.immregistries.vfa.connect.model.ForecastActual;

/**
 * Outcome of a forecast engine call. The forecast list is null when the engine could not be used,
 * and then {@link #isUnavailable()} is true so the query response can say the evaluation and
 * forecast are missing instead of silently leaving them out.
 */
public class ForecastQueryResult {

  private final List<ForecastActual> forecastActualList;
  private final boolean unavailable;
  private final String engineUrl;
  private final String failureReason;

  private ForecastQueryResult(List<ForecastActual> forecastActualList, boolean unavailable,
      String engineUrl, String failureReason) {
    this.forecastActualList = forecastActualList;
    this.unavailable = unavailable;
    this.engineUrl = engineUrl;
    this.failureReason = failureReason;
  }

  public static ForecastQueryResult success(List<ForecastActual> forecastActualList,
      String engineUrl) {
    return new ForecastQueryResult(forecastActualList, false, engineUrl, null);
  }

  public static ForecastQueryResult unavailable(String engineUrl, String failureReason) {
    return new ForecastQueryResult(null, true, engineUrl, failureReason);
  }

  public List<ForecastActual> getForecastActualList() {
    return forecastActualList;
  }

  public boolean isUnavailable() {
    return unavailable;
  }

  public String getEngineUrl() {
    return engineUrl;
  }

  public String getFailureReason() {
    return failureReason;
  }

  /** Text for the informational ERR segment. Free of HL7 delimiters. */
  public String unavailableNoticeText() {
    StringBuilder text = new StringBuilder("Evaluation and forecast not returned: the forecast engine");
    if (engineUrl != null && !engineUrl.trim().equals("")) {
      text.append(" at ").append(engineUrl);
    }
    text.append(" could not be used or returned an error");
    if (failureReason != null && !failureReason.trim().equals("")) {
      text.append(" (").append(failureReason).append(")");
    }
    return text.toString().replaceAll("[|^~\\\\&\\r\\n]", " ");
  }

  static String rootCauseMessage(Throwable t) {
    Throwable cause = t;
    while (cause.getCause() != null && cause.getCause() != cause) {
      cause = cause.getCause();
    }
    String message = cause.getMessage();
    if (message != null) {
      // An engine URL in the message carries the query, which holds the patient's history.
      message = message.replaceAll("\\?\\S*", "").trim();
      if (message.length() > 200) {
        message = message.substring(0, 200);
      }
    }
    return cause.getClass().getSimpleName()
        + (message == null || message.equals("") ? "" : ": " + message);
  }
}
