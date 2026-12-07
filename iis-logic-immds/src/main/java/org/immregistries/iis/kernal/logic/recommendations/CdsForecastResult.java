package org.immregistries.iis.kernal.logic.recommendations;

import org.immregistries.vfa.connect.model.ForecastActual;

import java.util.List;

/**
 * Outcome of a CDS engine call. The forecast list is null when the engine could not be reached or failed; in that
 * case {@link #isEngineUnavailable()} is true so the caller can report it instead of returning a response that
 * silently has no evaluation or forecast.
 */
public class CdsForecastResult {

	private final List<ForecastActual> forecastActualList;
	private final boolean engineUnavailable;
	private final String engineUrl;
	private final String failureReason;

	private CdsForecastResult(List<ForecastActual> forecastActualList, boolean engineUnavailable, String engineUrl,
														String failureReason) {
		this.forecastActualList = forecastActualList;
		this.engineUnavailable = engineUnavailable;
		this.engineUrl = engineUrl;
		this.failureReason = failureReason;
	}

	public static CdsForecastResult success(List<ForecastActual> forecastActualList, String engineUrl) {
		return new CdsForecastResult(forecastActualList, false, engineUrl, null);
	}

	public static CdsForecastResult engineUnavailable(String engineUrl, String failureReason) {
		return new CdsForecastResult(null, true, engineUrl, failureReason);
	}

	public List<ForecastActual> getForecastActualList() {
		return forecastActualList;
	}

	public boolean isEngineUnavailable() {
		return engineUnavailable;
	}

	public String getEngineUrl() {
		return engineUrl;
	}

	public String getFailureReason() {
		return failureReason;
	}

	/**
	 * Text for an informational ERR segment in a query response when the engine could not be reached.
	 */
	public String unavailableNoticeText() {
		StringBuilder text = new StringBuilder("Evaluation and forecast not returned: the CDS engine");
		if (engineUrl != null && !engineUrl.isBlank()) {
			text.append(" at ").append(engineUrl);
		}
		text.append(" could not be reached or returned an error");
		if (failureReason != null && !failureReason.isBlank()) {
			text.append(" (").append(failureReason).append(")");
		}
		return text.toString();
	}
}
