package org.immregistries.iis.kernal.logic.step;

import org.immregistries.vfa.connect.model.Admin;
import org.immregistries.vfa.connect.model.VaccineGroup;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Translates the vocabulary of the StepIntoCDSi plain-text forecast (antigen labels and status words) into the
 * vaccine groups and admin statuses the rest of the IIS uses for LoneStar and ICE results.
 * <p>
 * Step labels its rows by antigen (for example "Pertussis", "Meningococcal B", "COVID-19"), while the IIS reports
 * by vaccine group. Diphtheria, tetanus and pertussis rows map to DTaP before the seventh birthday and to Td/Tdap
 * after it (the same cut-off Step uses when it renames the tetanus row); measles, mumps and rubella map to MMR.
 */
public final class StepForecastMapping {

	/** Age, in years, at which the diphtheria/tetanus/pertussis family moves from DTaP to Td/Tdap. */
	public static final int TDAP_AGE_YEARS = 7;

	private static final Set<String> PERTUSSIS_FAMILY = new HashSet<String>(Arrays.asList("pertussis", "diphtheria", "tetanus", "dtap", "tdap", "td"));
	private static final Map<String, Integer> GROUP_BY_LABEL = new HashMap<>();

	static {
		GROUP_BY_LABEL.put("hepb", VaccineGroup.ID_HEPB);
		GROUP_BY_LABEL.put("hepa", VaccineGroup.ID_HEPA);
		GROUP_BY_LABEL.put("hib", VaccineGroup.ID_HIB);
		GROUP_BY_LABEL.put("polio", VaccineGroup.ID_POLIO);
		GROUP_BY_LABEL.put("pneumococcal", VaccineGroup.ID_PNEUMO);
		GROUP_BY_LABEL.put("rotavirus", VaccineGroup.ID_ROTA);
		GROUP_BY_LABEL.put("influenza", VaccineGroup.ID_INFLUENZA);
		GROUP_BY_LABEL.put("varicella", VaccineGroup.ID_VAR);
		GROUP_BY_LABEL.put("mmr", VaccineGroup.ID_MMR);
		GROUP_BY_LABEL.put("measles", VaccineGroup.ID_MMR);
		GROUP_BY_LABEL.put("mumps", VaccineGroup.ID_MMR);
		GROUP_BY_LABEL.put("rubella", VaccineGroup.ID_MMR);
		GROUP_BY_LABEL.put("hpv", VaccineGroup.ID_HPV);
		GROUP_BY_LABEL.put("meningococcal", VaccineGroup.ID_MENING);
		GROUP_BY_LABEL.put("meningococcal b", VaccineGroup.ID_MENINGB);
		// Step's zoster series is the recombinant vaccine, so recommend RZV (CVX 187) rather than live zoster.
		GROUP_BY_LABEL.put("zoster", VaccineGroup.ID_SHINGRIX_ZOSTER);
		GROUP_BY_LABEL.put("covid-19", VaccineGroup.ID_COVID);
		GROUP_BY_LABEL.put("rsv", VaccineGroup.ID_RSV);
	}

	private StepForecastMapping() {
	}

	/** Lower-cases a Step label and collapses whitespace, so "Pneumococcal " and "pneumococcal" match. */
	static String normalize(String label) {
		if (label == null) {
			return "";
		}
		return label.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
	}

	/**
	 * The vaccine group for a Step antigen label, or null when the IIS has no vaccine group for it (for example
	 * Typhoid or Rabies, which Step forecasts but the IIS forecast list does not carry).
	 *
	 * @param stepLabel the antigen label exactly as Step printed it
	 * @param birthDate the patient's birth date, used to choose DTaP or Td/Tdap
	 * @param onDate    the date the row applies to (the evaluation date for a forecast, the administered date for a dose)
	 */
	public static VaccineGroup vaccineGroup(String stepLabel, Date birthDate, Date onDate) {
		String label = normalize(stepLabel);
		Integer groupId;
		if (PERTUSSIS_FAMILY.contains(label)) {
			if (birthDate == null || onDate == null) {
				groupId = VaccineGroup.ID_DTAP_TDAP_TD;
			} else if (onDate.before(addYears(birthDate, TDAP_AGE_YEARS))) {
				groupId = VaccineGroup.ID_DTAP;
			} else {
				groupId = VaccineGroup.ID_TDAP_TD;
			}
		} else {
			groupId = GROUP_BY_LABEL.get(label);
		}
		if (groupId == null) {
			return null;
		}
		for (VaccineGroup vaccineGroup : VaccineGroup.getForecastItemList()) {
			if (vaccineGroup != null && vaccineGroup.getVaccineGroupId() == groupId) {
				return vaccineGroup;
			}
		}
		return null;
	}

	/**
	 * Maps a Step status to an admin status. Step prints "due" for every dose whose recommended date has passed,
	 * including doses past their overdue date, so "due" (and "not complete") become OVERDUE once the evaluation date
	 * reaches the overdue date.
	 */
	public static Admin admin(String stepStatus, Date overdueDate, Date evalDate) {
		String status = normalize(stepStatus);
		switch (status) {
			case "due":
			case "not complete": {
				if (overdueDate != null && evalDate != null && !day(evalDate).before(day(overdueDate))) {
					return Admin.OVERDUE;
				}
				return status.equals("due") ? Admin.DUE : Admin.NOT_COMPLETE;
			}
			case "due later":
				return Admin.DUE_LATER;
			case "overdue":
				return Admin.OVERDUE;
			case "complete":
				return Admin.COMPLETE;
			case "immune":
				return Admin.IMMUNE;
			case "aged out":
				return Admin.AGED_OUT;
			case "contraindicated":
				return Admin.CONTRAINDICATED;
			case "not recommended":
				return Admin.NOT_RECOMMENDED;
			default:
				return Admin.UNKNOWN;
		}
	}

	/** Whether a forecast with this status still recommends a dose, so its dose number and dates are reported. */
	static boolean recommendsDose(Admin admin) {
		return admin == Admin.DUE || admin == Admin.OVERDUE || admin == Admin.DUE_LATER || admin == Admin.NOT_COMPLETE;
	}

	private static Date addYears(Date date, int years) {
		Calendar calendar = Calendar.getInstance();
		calendar.setTime(day(date));
		calendar.add(Calendar.YEAR, years);
		return calendar.getTime();
	}

	/** Midnight of the same calendar day, so date comparisons ignore the time of day. */
	static Date day(Date date) {
		SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd");
		try {
			return sdf.parse(sdf.format(date));
		} catch (java.text.ParseException e) {
			return date;
		}
	}
}
