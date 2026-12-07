package org.immregistries.iis.kernal.mapping.requesters;

import org.apache.commons.lang3.StringUtils;
import org.immregistries.iis.kernal.model.BusinessIdentifier;
import org.immregistries.iis.kernal.model.IisVaccination;
import org.immregistries.iis.kernal.model.VaccinationMaster;
import org.immregistries.iis.kernal.model.VaccinationReported;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Prefers a GOLDEN_RECORD immunization when MDM has one, but keeps
 * source immunizations that are not already represented so a
 * just-accepted VXU history is visible before (or without) golden
 * records. Distinct vaccines are not collapsed just because they
 * share an order identifier.
 */
public final class VaccinationMatchSelector {
	private VaccinationMatchSelector() {
	}

	/**
	 * Goldens first, then source vaccinations that are not already
	 * represented by a golden with the same FHIR id or the same
	 * identifier+CVX+administration-date key.
	 */
	public static List<VaccinationMaster> mergePreferGolden(List<VaccinationMaster> goldens,
			List<VaccinationMaster> sources) {
		List<VaccinationMaster> result = new ArrayList<>();
		Set<String> seenIds = new HashSet<>();
		Set<String> seenKeys = new HashSet<>();
		if (goldens != null) {
			for (VaccinationMaster golden : goldens) {
				if (golden == null) {
					continue;
				}
				result.add(golden);
				remember(golden, seenIds, seenKeys);
			}
		}
		if (sources != null) {
			for (VaccinationMaster source : sources) {
				if (source == null) {
					continue;
				}
				if (alreadyRepresented(source, seenIds, seenKeys)) {
					continue;
				}
				result.add(source);
				remember(source, seenIds, seenKeys);
			}
		}
		return result;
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

	public static boolean alreadyRepresented(IisVaccination vaccination, Set<String> seenIds, Set<String> seenKeys) {
		if (vaccination == null) {
			return false;
		}
		if (StringUtils.isNotBlank(vaccination.getVaccinationId()) && seenIds.contains(vaccination.getVaccinationId())) {
			return true;
		}
		for (String key : identityKeys(vaccination)) {
			if (seenKeys.contains(key)) {
				return true;
			}
		}
		return false;
	}

	public static void remember(IisVaccination vaccination, Set<String> seenIds, Set<String> seenKeys) {
		if (vaccination == null) {
			return;
		}
		if (StringUtils.isNotBlank(vaccination.getVaccinationId())) {
			seenIds.add(vaccination.getVaccinationId());
		}
		seenKeys.addAll(identityKeys(vaccination));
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
