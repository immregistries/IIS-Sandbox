package org.immregistries.iis.kernal.logic.hl7v2.writing;

import org.apache.commons.lang3.StringUtils;
import org.immregistries.codebase.client.generated.Code;

/**
 * A stored vaccination whose CVX code is not in the code map is still returned in a Z32/Z42 RSP, with its stored code and
 * a label that says the code is not recognized (the RSP also carries an ERR notice for it), instead of being left out.
 */
public final class RspVaccineCode {
	public static final String UNRECOGNIZED_LABEL = "Unrecognized CVX code";

	private RspVaccineCode() {
	}

	/**
	 * @param recognized the code found in the code map for the stored CVX, or null when the code map has none
	 * @param storedCvx   the CVX code stored with the vaccination, possibly blank
	 * @return the recognized code, or a code carrying the stored value with the unrecognized label
	 */
	public static Code resolve(Code recognized, String storedCvx) {
		if (recognized != null) {
			return recognized;
		}
		Code unrecognized = new Code();
		unrecognized.setValue(StringUtils.defaultString(storedCvx));
		unrecognized.setLabel(UNRECOGNIZED_LABEL);
		return unrecognized;
	}

	public static boolean isUnrecognized(Code code) {
		return code != null && UNRECOGNIZED_LABEL.equals(code.getLabel());
	}

	public static String noticeText(String storedCvx) {
		if (StringUtils.isBlank(storedCvx)) {
			return "Vaccination returned without a CVX code: none is stored for it";
		}
		return "Vaccination returned with unrecognized CVX code '" + storedCvx + "'";
	}
}
