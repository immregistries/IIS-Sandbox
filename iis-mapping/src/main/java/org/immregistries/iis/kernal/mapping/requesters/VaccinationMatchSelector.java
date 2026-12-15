package org.immregistries.iis.kernal.mapping.requesters;

import org.apache.commons.lang3.StringUtils;
import org.immregistries.iis.kernal.model.BusinessIdentifier;
import org.immregistries.iis.kernal.model.IisVaccination;
import org.immregistries.iis.kernal.model.VaccinationMaster;
import org.immregistries.iis.kernal.model.VaccinationReported;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * Prefers a GOLDEN_RECORD immunization when MDM has one, but keeps
 * source immunizations that are not already represented so a
 * just-accepted VXU history is visible before (or without) golden
 * records. Distinct vaccines are not collapsed just because they
 * share an order identifier, and two source Immunizations are two doses
 * even when they share order id, CVX and day.
 */
public final class VaccinationMatchSelector {
	private VaccinationMatchSelector() {
	}

	/**
	 * Goldens first, then source vaccinations that are not already
	 * represented. A golden represents a source with the same FHIR id, or
	 * one source with the same identifier+CVX+administration-date key; it
	 * cannot stand in for a second same-day dose. Sources never hide each
	 * other unless they are the same FHIR resource.
	 */
	public static List<VaccinationMaster> mergePreferGolden(List<VaccinationMaster> goldens,
			List<VaccinationMaster> sources) {
		List<VaccinationMaster> result = new ArrayList<>();
		Set<String> seenIds = new HashSet<>();
		List<Set<String>> unclaimedGoldenKeys = new ArrayList<>();
		if (goldens != null) {
			for (VaccinationMaster golden : goldens) {
				if (golden == null) {
					continue;
				}
				result.add(golden);
				if (StringUtils.isNotBlank(golden.getVaccinationId())) {
					seenIds.add(golden.getVaccinationId());
				}
				unclaimedGoldenKeys.add(identityKeys(golden));
			}
		}
		if (sources != null) {
			for (VaccinationMaster source : sources) {
				if (source == null) {
					continue;
				}
				if (StringUtils.isNotBlank(source.getVaccinationId()) && !seenIds.add(source.getVaccinationId())) {
					continue;
				}
				if (claimGolden(source, unclaimedGoldenKeys)) {
					continue;
				}
				result.add(source);
			}
		}
		return result;
	}

	/** Uses up the first unclaimed golden with a key of the source; false if none. */
	private static boolean claimGolden(IisVaccination source, List<Set<String>> unclaimedGoldenKeys) {
		Set<String> keys = identityKeys(source);
		for (Iterator<Set<String>> goldenKeys = unclaimedGoldenKeys.iterator(); goldenKeys.hasNext(); ) {
			if (!Collections.disjoint(goldenKeys.next(), keys)) {
				goldenKeys.remove();
				return true;
			}
		}
		return false;
	}

	public static VaccinationMaster asMaster(IisVaccination vaccination) {
		if (vaccination instanceof VaccinationMaster) {
			return (VaccinationMaster) vaccination;
		}
		if (vaccination == null) {
			return null;
		}
		VaccinationMaster master = new VaccinationMaster();
		copyFields(vaccination, master);
		return master;
	}

	public static void copyFields(IisVaccination from, IisVaccination to) {
		if (from == null || to == null) {
			return;
		}
		if (from.getBusinessIdentifiers() != null) {
			to.setBusinessIdentifiers(new ArrayList<>(from.getBusinessIdentifiers()));
		}
		to.setVaccinationId(from.getVaccinationId());
		to.setPatientReported(from.getPatientReported());
		to.setPatientReportedId(from.getPatientReportedId());
		to.setReportedDate(from.getReportedDate());
		to.setUpdatedDate(from.getUpdatedDate());
		to.setAdministeredDate(from.getAdministeredDate());
		to.setVaccineCvxCode(from.getVaccineCvxCode());
		to.setVaccineNdcCode(from.getVaccineNdcCode());
		to.setVaccineMvxCode(from.getVaccineMvxCode());
		to.setAdministeredAmount(from.getAdministeredAmount());
		to.setInformationSource(from.getInformationSource());
		to.setLotnumber(from.getLotnumber());
		to.setExpirationDate(from.getExpirationDate());
		to.setCompletionStatus(from.getCompletionStatus());
		to.setActionCode(from.getActionCode());
		to.setRefusalReasonCode(from.getRefusalReasonCode());
		to.setBodySite(from.getBodySite());
		to.setBodyRoute(from.getBodyRoute());
		to.setFundingSource(from.getFundingSource());
		to.setFundingEligibility(from.getFundingEligibility());
		to.setTestEvent(from.getTestEvent());
		to.setOrgLocation(from.getOrgLocation());
		to.setEnteredBy(from.getEnteredBy());
		to.setOrderingProvider(from.getOrderingProvider());
		to.setAdministeringProvider(from.getAdministeringProvider());
	}

	/**
	 * Keys that identify the same vaccination report, not merely the same
	 * order id. Identifier alone is not enough: two RXAs in one VXU can
	 * share an ORC-3 value and must still both appear in history.
	 */
	public static Set<String> identityKeys(IisVaccination vaccination) {
		Set<String> keys = new HashSet<>();
		if (vaccination == null) {
			return keys;
		}
		String cvx = StringUtils.defaultString(vaccination.getVaccineCvxCode());
		String day = dayKey(vaccination.getAdministeredDate());
		String shot = cvx + "|" + day;
		if (vaccination.getBusinessIdentifiers() != null) {
			for (BusinessIdentifier identifier : vaccination.getBusinessIdentifiers()) {
				if (identifier == null || StringUtils.isBlank(identifier.getValue())) {
					continue;
				}
				keys.add(identifier.getValue() + "|" + shot);
				if (StringUtils.isNotBlank(identifier.getSystem())) {
					keys.add(identifier.getSystem() + "|" + identifier.getValue() + "|" + shot);
				}
			}
		}
		return keys;
	}

	public static VaccinationReported asReported(VaccinationMaster master) {
		if (master == null) {
			return null;
		}
		VaccinationReported reported = new VaccinationReported();
		copyFields(master, reported);
		reported.setMasterRecord(master);
		return reported;
	}

	private static String dayKey(Date administeredDate) {
		if (administeredDate == null) {
			return "";
		}
		return new SimpleDateFormat("yyyy-MM-dd").format(administeredDate);
	}
}
