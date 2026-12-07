package org.immregistries.iis.kernal.mapping.requesters;

import org.apache.commons.lang3.StringUtils;
import org.immregistries.iis.kernal.model.BusinessIdentifier;
import org.immregistries.iis.kernal.model.VaccinationReported;

import java.util.Date;

/**
 * How a reported vaccination should be written to the FHIR store.
 * New vaccinations are created (never a bare update with no id or
 * identifier, which can overwrite an earlier Immunization in the same
 * VXU). A later report of the same vaccination updates the existing
 * source record by filler identifier together with CVX and date, so
 * two shots that happen to share an order id are not collapsed.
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

	private VaccinationSavePlan(Mode mode, String vaccinationId, String fillerSystem, String fillerValue,
			String cvxCode, Date administeredDate) {
		this.mode = mode;
		this.vaccinationId = vaccinationId;
		this.fillerSystem = fillerSystem;
		this.fillerValue = fillerValue;
		this.cvxCode = cvxCode;
		this.administeredDate = administeredDate;
	}

	public static VaccinationSavePlan forReported(VaccinationReported vaccinationReported) {
		if (vaccinationReported == null) {
			return create();
		}
		String vaccinationId = blankToNull(vaccinationReported.getVaccinationId());
		if (vaccinationId != null) {
			return new VaccinationSavePlan(Mode.UPDATE_BY_ID, vaccinationId, null, null, null, null);
		}
		BusinessIdentifier filler = vaccinationReported.getFillerBusinessIdentifier();
		String fillerValue = filler == null ? null : blankToNull(filler.getValue());
		String fillerSystem = filler == null ? null : blankToNull(filler.getSystem());
		String cvxCode = blankToNull(vaccinationReported.getVaccineCvxCode());
		Date administeredDate = vaccinationReported.getAdministeredDate();
		if (fillerValue != null) {
			return new VaccinationSavePlan(Mode.UPDATE_BY_IDENTIFIER, null, fillerSystem, fillerValue, cvxCode,
					administeredDate);
		}
		return new VaccinationSavePlan(Mode.CREATE, null, null, null, cvxCode, administeredDate);
	}

	public static VaccinationSavePlan create() {
		return new VaccinationSavePlan(Mode.CREATE, null, null, null, null, null);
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
