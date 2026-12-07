package org.immregistries.iis.kernal.mapping.requesters;

import org.immregistries.iis.kernal.model.BusinessIdentifier;
import org.immregistries.iis.kernal.model.VaccinationMaster;
import org.junit.jupiter.api.Test;

import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Regression for a VXU followed immediately by a Z32/Z42 RSP: the
 * vaccinations just stored must be returned with no sleep, even when
 * MDM has not created GOLDEN_RECORD immunizations yet.
 */
class ImmediateVaccinationLookupTest {

	@Test
	void vxuThenQueryReturnsEveryAcceptedVaccineWithNoSleepWhenGoldenRecordsAreMissing() {
		VaccinationMaster first = shot("src-1", "ord-1", "08", day(2019, 6, 1));
		VaccinationMaster second = shot("src-2", "ord-2", "03", day(2020, 2, 1));

		// Store state immediately after VXU: source Immunizations only, no goldens.
		List<VaccinationMaster> visibleInRspAndUi = VaccinationMatchSelector.mergePreferGolden(
			List.of(), List.of(first, second));

		assertEquals(2, visibleInRspAndUi.size());
		assertSame(first, visibleInRspAndUi.get(0));
		assertSame(second, visibleInRspAndUi.get(1));
		assertEquals("08", visibleInRspAndUi.get(0).getVaccineCvxCode());
		assertEquals("03", visibleInRspAndUi.get(1).getVaccineCvxCode());
	}

	@SuppressWarnings("deprecation")
	private static Date day(int year, int month, int day) {
		return new Date(year - 1900, month - 1, day);
	}

	private static VaccinationMaster shot(String id, String fillerValue, String cvx, Date administered) {
		VaccinationMaster vaccination = new VaccinationMaster();
		vaccination.setVaccinationId(id);
		vaccination.setVaccineCvxCode(cvx);
		vaccination.setAdministeredDate(administered);
		BusinessIdentifier filler = new BusinessIdentifier();
		filler.setType(BusinessIdentifier.FILLER_TYPE_VALUE);
		filler.setValue(fillerValue);
		vaccination.addBusinessIdentifier(filler);
		return vaccination;
	}
}
