package org.immregistries.iis.kernal.logic.step;

import java.util.Date;

/** One patient observation sent to StepIntoCDSi ({@code observationCodeN} / {@code observationDateN}). */
public class StepObservation {

  private final String code;
  private final Date date;

  public StepObservation(String code, Date date) {
    this.code = code;
    this.date = date;
  }

  public String getCode() {
    return code;
  }

  /** The observation date, or null when the observation has none. */
  public Date getDate() {
    return date;
  }

  @Override
  public String toString() {
    return code + (date == null ? "" : "@" + date);
  }
}
