package org.immregistries.iis.kernal.mapping.requesters;

import org.apache.commons.lang3.StringUtils;
import org.immregistries.iis.kernal.model.BusinessIdentifier;
import org.immregistries.iis.kernal.model.IisVaccination;
import org.immregistries.iis.kernal.model.VaccinationReported;

import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.Set;

/**
 * How a reported vaccination should be written to the FHIR store.
 * New vaccinations are created (never a bare update with no id or
 * identifier, which can overwrite an earlier Immunization in the same
 * VXU). A later report of the same vaccination updates the existing
 * source record by filler identifier together with CVX and date, so
 * two shots that happen to share an order id are not collapsed.
 * Within one message, an Immunization that an earlier vaccination of the
 * message wrote is never updated again, so two doses that share order id,
 * CVX and day are both kept; a later message still updates them.
 */
public final class VaccinationSavePlan {
	public enum Mode {
		CREATE,
		UPDATE_BY_ID,
		UPDATE_BY_IDENTIFIER
	}

	private final Mode mode;
	private final String vaccinationId;
	private final String fillerSystem;
	private final String fillerValue;
	private final String cvxCode;
	private final Date administeredDate;
	private final Set<String> idsWrittenInMessage;

	/** Oldest first for HAPI's numeric ids: shorter id, then by text. */
	private static final Comparator<String> OLDEST_ID_FIRST =
		Comparator.comparingInt(String::length).thenComparing(Comparator.naturalOrder());

	private VaccinationSavePlan(Mode mode, String vaccinationId, String fillerSystem, String fillerValue,
			String cvxCode, Date administeredDate, Set<String> idsWrittenInMessage) {
		this.mode = mode;
		this.vaccinationId = vaccinationId;
		this.fillerSystem = fillerSystem;
		this.fillerValue = fillerValue;
		this.cvxCode = cvxCode;
		this.administeredDate = administeredDate;
		this.idsWrittenInMessage = idsWrittenInMessage;
	}

	public static VaccinationSavePlan forReported(VaccinationReported vaccinationReported) {
		return forReported(vaccinationReported, Set.of());
	}

	/**
	 * Plan for a vaccination saved after {@code savedEarlierInMessage} in the same
	 * message. The Immunizations those were written to are never updated by this one.
	 */
	public static VaccinationSavePlan forReported(VaccinationReported vaccinationReported,
			Collection<? extends IisVaccination> savedEarlierInMessage) {
		Set<String> written = new HashSet<>();
		if (savedEarlierInMessage != null) {
			for (IisVaccination earlier : savedEarlierInMessage) {
				if (earlier != null && StringUtils.isNotBlank(earlier.getVaccinationId())) {
					written.add(earlier.getVaccinationId());
				}
			}
		}
		return plan(vaccinationReported, written);
	}

	private static VaccinationSavePlan plan(VaccinationReported vaccinationReported, Set<String> written) {
		if (vaccinationReported == null) {
			return create();
		}
		String vaccinationId = blankToNull(vaccinationReported.getVaccinationId());
		if (vaccinationId != null && !written.contains(vaccinationId)) {
			return new VaccinationSavePlan(Mode.UPDATE_BY_ID, vaccinationId, null, null, null, null, written);
		}
		BusinessIdentifier filler = vaccinationReported.getFillerBusinessIdentifier();
		String fillerValue = filler == null ? null : blankToNull(filler.getValue());
		String fillerSystem = filler == null ? null : blankToNull(filler.getSystem());
		String cvxCode = blankToNull(vaccinationReported.getVaccineCvxCode());
		Date administeredDate = vaccinationReported.getAdministeredDate();
		if (fillerValue != null) {
			return new VaccinationSavePlan(Mode.UPDATE_BY_IDENTIFIER, null, fillerSystem, fillerValue, cvxCode,
					administeredDate, written);
		}
		return new VaccinationSavePlan(Mode.CREATE, null, null, null, cvxCode, administeredDate, written);
	}

	public static VaccinationSavePlan create() {
		return new VaccinationSavePlan(Mode.CREATE, null, null, null, null, null, Set.of());
	}

	/**
	 * Which Immunization matching the identifier criteria a save by identifier
	 * updates: the oldest one not written earlier in this message, or null to
	 * create a new Immunization.
	 */
	public String chooseUpdateTarget(Collection<String> matchingIds) {
		return matchingIds.stream()
			.filter(StringUtils::isNotBlank)
			.filter(id -> !idsWrittenInMessage.contains(id))
			.min(OLDEST_ID_FIRST)
			.orElse(null);
	}

	public Mode getMode() {
		return mode;
	}

	public boolean isCreateOnly() {
		return mode == Mode.CREATE;
	}

	/**
	 * True when the FHIR Immunization should not carry an id (empty string
	 * included). A blank id makes HAPI treat the write as an update.
	 */
	public boolean shouldClearId() {
		return mode != Mode.UPDATE_BY_ID;
	}

	public boolean hasIdentifierCriteria() {
		return mode == Mode.UPDATE_BY_IDENTIFIER && StringUtils.isNotBlank(fillerValue);
	}

	public String getVaccinationId() {
		return vaccinationId;
	}

	public String getFillerSystem() {
		return fillerSystem;
	}

	public String getFillerValue() {
		return fillerValue;
	}

	public String getCvxCode() {
		return cvxCode;
	}

	public Date getAdministeredDate() {
		return administeredDate;
	}

	private static String blankToNull(String value) {
		return StringUtils.isBlank(value) ? null : value;
	}
}
