package org.immregistries.iis.kernal.mapping.requesters;

import org.apache.commons.lang3.StringUtils;
import org.immregistries.iis.kernal.model.ObservationMaster;

import java.util.List;

/**
 * Decides which stored Observation, if any, a newly reported OBX should
 * update. A report replaces a stored observation only when both carry the
 * same observation code (OBX-3) and the same value code (OBX-5), so that
 * several contraindications, immunities or adverse events for one patient
 * (all reported under CVX 998) are kept side by side instead of the last
 * one overwriting the first. The caller passes only candidates from the
 * same scope: the patient's own observations for a CVX 998 report, or the
 * observations that belong to one vaccination.
 */
public final class ObservationMatchSelector {
	private ObservationMatchSelector() {
	}

	/**
	 * @return the first candidate with the same observation code and value
	 * code as the reported observation, or null when none matches (the
	 * reported observation is then a new one)
	 */
	public static <T extends ObservationMaster> T findExisting(List<T> candidates, ObservationMaster reported) {
		if (candidates == null || reported == null) {
			return null;
		}
		for (T candidate : candidates) {
			if (candidate != null && sameObservation(candidate, reported)) {
				return candidate;
			}
		}
		return null;
	}

	public static boolean sameObservation(ObservationMaster stored, ObservationMaster reported) {
		return StringUtils.equals(StringUtils.defaultString(stored.getIdentifierCode()),
			StringUtils.defaultString(reported.getIdentifierCode()))
			&& StringUtils.equals(StringUtils.defaultString(stored.getValueCode()),
			StringUtils.defaultString(reported.getValueCode()));
	}
}
