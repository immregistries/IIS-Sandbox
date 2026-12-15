package org.immregistries.iis.kernal.mapping.requesters;

import org.immregistries.iis.kernal.model.BusinessIdentifier;
import org.immregistries.iis.kernal.model.VaccinationMaster;
import org.immregistries.iis.kernal.model.VaccinationReported;
import org.junit.jupiter.api.Test;

import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression for "not all vaccines from a VXU are stored / visible":
 * every accepted vaccination must remain visible immediately, even when
 * MDM has not created a GOLDEN_RECORD yet, and a later shot must not
 * hide an earlier one.
 */
class VaccinationMatchSelectorTest {

	@Test
	void multiVaccineVxuIsVisibleImmediatelyWhenGoldenRecordsAreMissing() {
		VaccinationMaster hepB = vaccination("src-1", "ord-1", "08", day(2020, 1, 15));
		VaccinationMaster mmr = vaccination("src-2", "ord-2", "03", day(2020, 3, 1));
		VaccinationMaster dtaP = vaccination("src-3", "ord-3", "20", day(2020, 5, 1));

		List<VaccinationMaster> visible = VaccinationMatchSelector.mergePreferGolden(
			List.of(), List.of(hepB, mmr, dtaP));

		assertEquals(3, visible.size());
		assertSame(hepB, visible.get(0));
		assertSame(mmr, visible.get(1));
		assertSame(dtaP, visible.get(2));
	}

	@Test
	void twoVaccinesThatShareAnOrderIdAreBothKept() {
		Date sameDay = day(2020, 1, 15);
		VaccinationMaster hepB = vaccination("src-1", "SHARED", "08", sameDay);
		VaccinationMaster mmr = vaccination("src-2", "SHARED", "03", sameDay);

		List<VaccinationMaster> visible = VaccinationMatchSelector.mergePreferGolden(
			List.of(), List.of(hepB, mmr));

		assertEquals(2, visible.size());
	}

	@Test
	void sourceIsHiddenWhenAGoldenRecordAlreadyRepresentsTheSameShot() {
		Date administered = day(2020, 1, 15);
		VaccinationMaster source = vaccination("src-1", "ord-1", "08", administered);
		VaccinationMaster golden = vaccination("gold-1", "ord-1", "08", administered);

		List<VaccinationMaster> visible = VaccinationMatchSelector.mergePreferGolden(
			List.of(golden), List.of(source));

		assertEquals(1, visible.size());
		assertSame(golden, visible.get(0));
	}

	@Test
	void sourceWithTheSameOrderIdButADifferentCvxStaysVisibleBesideTheGolden() {
		Date administered = day(2020, 1, 15);
		VaccinationMaster goldenHepB = vaccination("gold-1", "SHARED", "08", administered);
		VaccinationMaster sourceMmr = vaccination("src-2", "SHARED", "03", administered);

		List<VaccinationMaster> visible = VaccinationMatchSelector.mergePreferGolden(
			List.of(goldenHepB), List.of(sourceMmr));

		assertEquals(2, visible.size());
		assertSame(goldenHepB, visible.get(0));
		assertSame(sourceMmr, visible.get(1));
	}

	@Test
	void asMasterCopiesAReportedVaccinationForHistoryDisplay() {
		VaccinationReported reported = new VaccinationReported();
		reported.setVaccinationId("src-9");
		reported.setVaccineCvxCode("08");
		reported.setAdministeredDate(day(2020, 1, 15));
		reported.setActionCode("A");
		BusinessIdentifier filler = new BusinessIdentifier();
		filler.setType(BusinessIdentifier.FILLER_TYPE_VALUE);
		filler.setValue("ord-9");
		reported.addBusinessIdentifier(filler);

		VaccinationMaster master = VaccinationMatchSelector.asMaster(reported);

		assertEquals("src-9", master.getVaccinationId());
		assertEquals("08", master.getVaccineCvxCode());
		assertEquals("A", master.getActionCode());
		assertEquals("ord-9", master.getFillerBusinessIdentifier().getValue());
		assertTrue(master.getAdministeredDate().equals(reported.getAdministeredDate()));
	}

	@Test
	void fillerIdentifierIsReadFromTheFillTypeNotThePlacer() {
		VaccinationMaster vaccination = new VaccinationMaster();
		BusinessIdentifier placer = new BusinessIdentifier();
		placer.setType(BusinessIdentifier.PLACER_TYPE_VALUE);
		placer.setValue("placer-id");
		BusinessIdentifier filler = new BusinessIdentifier();
		filler.setType(BusinessIdentifier.FILLER_TYPE_VALUE);
		filler.setValue("filler-id");
		vaccination.addBusinessIdentifier(placer);
		vaccination.addBusinessIdentifier(filler);

		assertEquals("filler-id", vaccination.getFillerBusinessIdentifier().getValue());
	}

	@Test
	void twoSourceDosesOfTheSameCvxOnTheSameDayWithDifferentOrderIdsAreBothKept() {
		Date sameDay = day(2020, 1, 15);
		VaccinationMaster first = vaccination("src-1", "ord-1", "08", sameDay);
		VaccinationMaster second = vaccination("src-2", "ord-2", "08", sameDay);

		List<VaccinationMaster> visible = VaccinationMatchSelector.mergePreferGolden(
			List.of(), List.of(first, second));

		assertEquals(2, visible.size());
		assertSame(first, visible.get(0));
		assertSame(second, visible.get(1));
	}

	@Test
	void twoSourceDosesOfTheSameCvxOnDifferentDaysWithTheSameOrderIdAreBothKept() {
		VaccinationMaster first = vaccination("src-1", "ord-1", "08", day(2020, 1, 15));
		VaccinationMaster second = vaccination("src-2", "ord-1", "08", day(2020, 3, 15));

		List<VaccinationMaster> visible = VaccinationMatchSelector.mergePreferGolden(
			List.of(), List.of(first, second));

		assertEquals(2, visible.size());
	}

	@Test
	void twoSourceDosesWithTheSameOrderIdCvxAndDayAreBothKept() {
		Date sameDay = day(2020, 1, 15);
		VaccinationMaster first = vaccination("src-1", "SHARED", "08", sameDay);
		VaccinationMaster second = vaccination("src-2", "SHARED", "08", sameDay);

		List<VaccinationMaster> visible = VaccinationMatchSelector.mergePreferGolden(
			List.of(), List.of(first, second));

		assertEquals(2, visible.size());
		assertSame(first, visible.get(0));
		assertSame(second, visible.get(1));
	}

	@Test
	void theSameSourceResourceListedTwiceIsShownOnce() {
		VaccinationMaster first = vaccination("src-1", "SHARED", "08", day(2020, 1, 15));
		VaccinationMaster again = vaccination("src-1", "SHARED", "08", day(2020, 1, 15));

		List<VaccinationMaster> visible = VaccinationMatchSelector.mergePreferGolden(
			List.of(), List.of(first, again));

		assertEquals(1, visible.size());
	}

	@Test
	void oneGoldenStandsInForOnlyOneOfTwoSameDayDosesThatShareAnOrderId() {
		Date sameDay = day(2020, 1, 15);
		VaccinationMaster golden = vaccination("gold-1", "SHARED", "08", sameDay);
		VaccinationMaster first = vaccination("src-1", "SHARED", "08", sameDay);
		VaccinationMaster second = vaccination("src-2", "SHARED", "08", sameDay);

		List<VaccinationMaster> visible = VaccinationMatchSelector.mergePreferGolden(
			List.of(golden), List.of(first, second));

		assertEquals(2, visible.size());
		assertSame(golden, visible.get(0));
		assertSame(second, visible.get(1));
	}

	@Test
	void twoGoldensRepresentTwoSameDayDosesThatShareAnOrderId() {
		Date sameDay = day(2020, 1, 15);
		VaccinationMaster goldenA = vaccination("gold-1", "SHARED", "08", sameDay);
		VaccinationMaster goldenB = vaccination("gold-2", "SHARED", "08", sameDay);
		VaccinationMaster first = vaccination("src-1", "SHARED", "08", sameDay);
		VaccinationMaster second = vaccination("src-2", "SHARED", "08", sameDay);

		List<VaccinationMaster> visible = VaccinationMatchSelector.mergePreferGolden(
			List.of(goldenA, goldenB), List.of(first, second));

		assertEquals(List.of(goldenA, goldenB), visible);
	}

	@SuppressWarnings("deprecation")
	private static Date day(int year, int month, int day) {
		return new Date(year - 1900, month - 1, day);
	}

	private static VaccinationMaster vaccination(String id, String fillerValue, String cvx, Date administered) {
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
