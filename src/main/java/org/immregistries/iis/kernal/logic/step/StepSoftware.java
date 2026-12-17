package org.immregistries.iis.kernal.logic.step;

import org.immregistries.vfa.connect.model.Software;

/**
 * Forecast engine settings for StepIntoCDSi. The forecast connector library has no StepIntoCDSi
 * service, so this type tells the caller to use {@link StepForecastConnector} instead.
 */
public class StepSoftware extends Software {
  private static final long serialVersionUID = 1L;

  public StepSoftware(String serviceUrl) {
    setServiceUrl(serviceUrl);
    setLabel("StepIntoCDSi");
  }
}
