package org.immregistries.iis.kernal.logic.hl7v2.writing;

import org.immregistries.codebase.client.generated.Code;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A stored vaccination whose CVX is not in the code map is returned in a Z32/Z42 RSP, flagged, instead of skipped.
 */
class RspVaccineCodeTest {

	@Test
	void aVaccinationWithACvxMissingFromTheCodeMapIsReturnedFlaggedInsteadOfSkipped() {
		Code resolved = RspVaccineCode.resolve(null, "9999");

		assertNotNull(resolved);
		assertEquals("9999", resolved.getValue());
		assertEquals(RspVaccineCode.UNRECOGNIZED_LABEL, resolved.getLabel());
		assertTrue(RspVaccineCode.isUnrecognized(resolved));
		assertTrue(RspVaccineCode.noticeText("9999").contains("9999"));
	}

	@Test
	void aRecognizedCvxIsReturnedAsIs() {
		Code known = new Code();
		known.setValue("08");
		known.setLabel("Hep B, adolescent or pediatric");

		assertSame(known, RspVaccineCode.resolve(known, "08"));
		assertFalse(RspVaccineCode.isUnrecognized(known));
	}

	@Test
	void aVaccinationWithNoCvxAtAllIsFlaggedWithAnEmptyCode() {
		Code resolved = RspVaccineCode.resolve(null, null);

		assertEquals("", resolved.getValue());
		assertTrue(RspVaccineCode.isUnrecognized(resolved));
		assertTrue(RspVaccineCode.noticeText(null).contains("without a CVX"));
	}
}
