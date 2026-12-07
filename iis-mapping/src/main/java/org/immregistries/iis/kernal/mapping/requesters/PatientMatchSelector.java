package org.immregistries.iis.kernal.mapping.requesters;

import org.apache.commons.lang3.StringUtils;
import org.immregistries.iis.kernal.model.BusinessIdentifier;
import org.immregistries.iis.kernal.model.IisPatient;
import org.immregistries.iis.kernal.model.PatientMaster;
import org.immregistries.iis.kernal.model.PatientReported;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Shared QBP/UI match selection. Prefers a GOLDEN_RECORD when MDM has one,
 * but will use a source patient so a just-accepted VXU can be found before
 * (or without) a golden record. SNAIL cutoffs skip a too-recent entry
 * instead of stopping the scan.
 */
public final class PatientMatchSelector {
	private PatientMatchSelector() {
	}

	public static class Candidate {
		private final PatientMaster master;
		private final PatientReported reported;
		private final boolean golden;
		private final BigDecimal score;

		public Candidate(PatientMaster master, PatientReported reported, boolean golden, BigDecimal score) {
			this.master = master;
			this.reported = reported;
			this.golden = golden;
			this.score = score;
		}

		public PatientMaster getMaster() {
			return master;
		}

		public PatientReported getReported() {
			return reported;
		}

		public boolean isGolden() {
			return golden;
		}

		public BigDecimal getScore() {
			return score;
		}

		public Date getReportedDate() {
			if (master != null && master.getReportedDate() != null) {
				return master.getReportedDate();
			}
			if (reported != null) {
				return reported.getReportedDate();
			}
			return null;
		}
	}

	/**
	 * True when a SNAIL cutoff is in effect and the record was reported after
	 * the cutoff (too recent to return). A missing reported date is not treated
	 * as too recent, which also avoids a null-pointer on the date comparison.
	 */
	public static boolean isTooRecent(Date cutoff, Date reportedDate) {
		return cutoff != null && reportedDate != null && cutoff.before(reportedDate);
	}

	public static boolean meetsMinimalScore(BigDecimal score) {
		if (score == null) {
			return true;
		}
		return score.compareTo(BigDecimal.valueOf(FhirMatchRequester.MINIMAL_MATCHING_SCORE)) >= 0;
	}

	/**
	 * Walk $match (or store-search) candidates: skip too-recent SNAIL rows,
	 * collect reported records, prefer the first qualifying golden, and if
	 * none exists return the source patient when there is exactly one
	 * qualifying source.
	 */
	public static PatientMaster selectSingleMatch(List<Candidate> candidates, List<PatientReported> multipleMatches,
																 Date cutoff) {
		PatientMaster goldenMatch = null;
		List<PatientMaster> sourceMatches = new ArrayList<>();
		if (candidates == null) {
			return null;
		}
		for (Candidate candidate : candidates) {
			if (candidate == null || candidate.getMaster() == null) {
				continue;
			}
			if (isTooRecent(cutoff, candidate.getReportedDate())) {
				continue;
			}
			if (candidate.getReported() != null && multipleMatches != null) {
				addReportedIfNew(multipleMatches, candidate.getReported());
			}
			if (!meetsMinimalScore(candidate.getScore())) {
				continue;
			}
			if (candidate.isGolden()) {
				if (goldenMatch == null) {
					goldenMatch = candidate.getMaster();
				}
			} else {
				sourceMatches.add(candidate.getMaster());
			}
		}
		if (goldenMatch != null) {
			return goldenMatch;
		}
		if (sourceMatches.size() == 1) {
			return sourceMatches.get(0);
		}
		return null;
	}

	/**
	 * Goldens first, then source patients that are not already represented by
	 * a golden with the same FHIR id or identifier. Used by the UI list/search
	 * and by the QBP store fallback.
	 */
	public static List<PatientMaster> mergePreferGolden(List<PatientMaster> goldens, List<PatientMaster> sources) {
		List<PatientMaster> result = new ArrayList<>();
		Set<String> seenIds = new HashSet<>();
		Set<String> seenIdentifiers = new HashSet<>();
		if (goldens != null) {
			for (PatientMaster golden : goldens) {
				if (golden == null) {
					continue;
				}
				result.add(golden);
				remember(golden, seenIds, seenIdentifiers);
			}
		}
		if (sources != null) {
			for (PatientMaster source : sources) {
				if (source == null) {
					continue;
				}
				if (alreadyRepresented(source, seenIds, seenIdentifiers)) {
					continue;
				}
				result.add(source);
				remember(source, seenIds, seenIdentifiers);
			}
		}
		return result;
	}

	public static List<PatientMaster> applyCutoff(List<PatientMaster> patients, Date cutoff) {
		List<PatientMaster> result = new ArrayList<>();
		if (patients == null) {
			return result;
		}
		for (PatientMaster patient : patients) {
			if (patient != null && !isTooRecent(cutoff, patient.getReportedDate())) {
				result.add(patient);
			}
		}
		return result;
	}

	public static PatientMaster selectSingleFromMasters(List<PatientMaster> patients, List<PatientReported> multipleMatches) {
		if (patients == null || patients.isEmpty()) {
			return null;
		}
		if (multipleMatches != null) {
			for (PatientMaster patient : patients) {
				addReportedIfNew(multipleMatches, asReported(patient));
			}
		}
		if (patients.size() == 1) {
			return patients.get(0);
		}
		return null;
	}

	public static boolean alreadyRepresented(IisPatient patient, Set<String> seenIds, Set<String> seenIdentifiers) {
		if (patient == null) {
			return false;
		}
		if (StringUtils.isNotBlank(patient.getPatientId()) && seenIds.contains(patient.getPatientId())) {
			return true;
		}
		for (String key : identifierKeys(patient)) {
			if (seenIdentifiers.contains(key)) {
				return true;
			}
		}
		return false;
	}

	public static void remember(IisPatient patient, Set<String> seenIds, Set<String> seenIdentifiers) {
		if (patient == null) {
			return;
		}
		if (StringUtils.isNotBlank(patient.getPatientId())) {
			seenIds.add(patient.getPatientId());
		}
		seenIdentifiers.addAll(identifierKeys(patient));
	}

	public static Set<String> identifierKeys(IisPatient patient) {
		Set<String> keys = new HashSet<>();
		if (patient == null || patient.getBusinessIdentifiers() == null) {
			return keys;
		}
		for (BusinessIdentifier identifier : patient.getBusinessIdentifiers()) {
			if (identifier == null || StringUtils.isBlank(identifier.getValue())) {
				continue;
			}
			keys.add(identifier.getValue());
			if (StringUtils.isNotBlank(identifier.getSystem())) {
				keys.add(identifier.getSystem() + "|" + identifier.getValue());
			}
		}
		return keys;
	}

	private static void addReportedIfNew(List<PatientReported> multipleMatches, PatientReported reported) {
		if (reported == null) {
			return;
		}
		String id = reported.getPatientId();
		if (StringUtils.isNotBlank(id)) {
			for (PatientReported existing : multipleMatches) {
				if (existing != null && id.equals(existing.getPatientId())) {
					return;
				}
			}
		}
		multipleMatches.add(reported);
	}

	/**
	 * Presents a source (non-golden) patient as a PatientMaster so it can be
	 * listed and returned while MDM has not created a golden record for it.
	 */
	public static PatientMaster asMaster(IisPatient patient) {
		if (patient instanceof PatientMaster) {
			return (PatientMaster) patient;
		}
		if (patient == null) {
			return null;
		}
		PatientMaster master = new PatientMaster();
		copyFields(patient, master);
		return master;
	}

	public static void copyFields(IisPatient from, IisPatient to) {
		if (from == null || to == null) {
			return;
		}
		to.setPatientId(from.getPatientId());
		to.setTenant(from.getTenant());
		if (from.getBusinessIdentifiers() != null) {
			to.setBusinessIdentifiers(new ArrayList<>(from.getBusinessIdentifiers()));
		}
		to.setReportedDate(from.getReportedDate());
		to.setUpdatedDate(from.getUpdatedDate());
		if (from.getPatientNames() != null) {
			to.setPatientNames(new ArrayList<>(from.getPatientNames()));
		}
		to.setMotherMaidenName(from.getMotherMaidenName());
		to.setBirthDate(from.getBirthDate());
		to.setSex(from.getSex());
		if (from.getRaces() != null) {
			to.setRaces(new ArrayList<>(from.getRaces()));
		}
		if (from.getAddresses() != null) {
			to.setAddresses(new ArrayList<>(from.getAddresses()));
		}
		if (from.getPhones() != null) {
			to.setPhones(new ArrayList<>(from.getPhones()));
		}
		to.setEmail(from.getEmail());
		to.setEthnicity(from.getEthnicity());
		to.setBirthFlag(from.getBirthFlag());
		to.setBirthOrder(from.getBirthOrder());
		to.setDeathFlag(from.getDeathFlag());
		to.setDeathDate(from.getDeathDate());
		to.setPublicityIndicator(from.getPublicityIndicator());
		to.setPublicityIndicatorDate(from.getPublicityIndicatorDate());
		to.setProtectionIndicator(from.getProtectionIndicator());
		to.setProtectionIndicatorDate(from.getProtectionIndicatorDate());
		to.setRegistryStatusIndicator(from.getRegistryStatusIndicator());
		to.setRegistryStatusIndicatorDate(from.getRegistryStatusIndicatorDate());
		if (from.getPatientGuardians() != null) {
			to.setPatientGuardians(new ArrayList<>(from.getPatientGuardians()));
		}
		to.setManagingOrganizationId(from.getManagingOrganizationId());
		to.setGeneralPractitionerId(from.getGeneralPractitionerId());
	}

	private static PatientReported asReported(PatientMaster master) {
		PatientReported reported = new PatientReported();
		reported.setPatientId(master.getPatientId());
		reported.setBusinessIdentifiers(master.getBusinessIdentifiers());
		reported.setPatientNames(master.getPatientNames());
		reported.setBirthDate(master.getBirthDate());
		reported.setReportedDate(master.getReportedDate());
		reported.setSex(master.getSex());
		reported.setMasterRecord(master);
		return reported;
	}
}
