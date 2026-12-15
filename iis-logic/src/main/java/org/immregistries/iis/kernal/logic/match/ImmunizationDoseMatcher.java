package org.immregistries.iis.kernal.logic.match;

import org.apache.commons.lang3.StringUtils;
import org.immregistries.vaccination_deduplication.Immunization;
import org.immregistries.vaccination_deduplication.computation_classes.Comparer;
import org.immregistries.vaccination_deduplication.reference.ComparisonResult;

/**
 * Decides whether two deduplication records describe the same dose, for MDM Immunization matching.
 * <p>
 * The deterministic comparer of the deduplication library only weighs the vaccine code when the lot
 * numbers differ, so on its own it calls two different vaccines given to a patient on the same day
 * (with no lot number, or the same one) the same dose, and MDM then folds them into one golden
 * Immunization. A different CVX on both records therefore always means a different dose. Records
 * with a missing CVX on one side are still left to the comparer, and lot and site are not added to
 * the match.
 * <p>
 * A record without an administration date is never matched: the comparer cannot compare it and
 * used to fail with a NullPointerException.
 */
public final class ImmunizationDoseMatcher {

	private ImmunizationDoseMatcher() {
	}

	public static boolean isSameDose(Comparer comparer, Immunization incoming, Immunization candidate) {
		if (incoming == null || candidate == null || incoming.getDate() == null || candidate.getDate() == null) {
			return false;
		}
		if (StringUtils.isNotBlank(incoming.getCVX()) && StringUtils.isNotBlank(candidate.getCVX())
			&& !incoming.getCVX().trim().equals(candidate.getCVX().trim())) {
			return false;
		}
		return comparer.compare(incoming, candidate) == ComparisonResult.EQUAL;
	}
}
