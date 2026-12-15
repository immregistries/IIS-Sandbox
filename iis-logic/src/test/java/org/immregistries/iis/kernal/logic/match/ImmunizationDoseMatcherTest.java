package org.immregistries.iis.kernal.logic.match;

import org.immregistries.vaccination_deduplication.Immunization;
import org.immregistries.vaccination_deduplication.computation_classes.Deterministic;
import org.immregistries.vaccination_deduplication.reference.ComparisonResult;
import org.immregistries.vaccination_deduplication.reference.ImmunizationSource;
import org.junit.jupiter.api.Test;

import java.util.Calendar;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImmunizationDoseMatcherTest {

	private final Deterministic comparer = new Deterministic();

	@Test
	void differentVaccinesOnTheSameDayWithoutLotAreDifferentDoses() {
		Immunization dtap = record("20", day(4), null);
		Immunization ipv = record("10", day(4), null);
		// The library alone calls these the same dose; this is what used to merge them.
		assertEquals(ComparisonResult.EQUAL, comparer.compare(dtap, ipv));
		assertFalse(ImmunizationDoseMatcher.isSameDose(comparer, dtap, ipv));
	}

	@Test
	void differentVaccinesOnTheSameDayWithTheSameLotAreDifferentDoses() {
		assertFalse(ImmunizationDoseMatcher.isSameDose(comparer, record("20", day(4), "L1"), record("10", day(4), "L1")));
	}

	@Test
	void theSameVaccineOnTheSameDayIsTheSameDose() {
		assertTrue(ImmunizationDoseMatcher.isSameDose(comparer, record("08", day(4), null), record("08", day(4), null)));
		assertTrue(ImmunizationDoseMatcher.isSameDose(comparer, record("08", day(4), "L1"), record("08", day(4), "L1")));
	}

	@Test
	void theSameVaccineOnTheSameDayWithADifferentLotLetsTheComparerDecide() {
		Immunization a = record("08", day(4), "L1");
		Immunization b = record("08", day(4), "L2");
		assertEquals(comparer.compare(a, b) == ComparisonResult.EQUAL, ImmunizationDoseMatcher.isSameDose(comparer, a, b));
	}

	@Test
	void theSameVaccineOnDifferentDaysIsNotTheSameDose() {
		assertFalse(ImmunizationDoseMatcher.isSameDose(comparer, record("08", day(4), null), record("08", day(5), null)));
	}

	@Test
	void aMissingCvxOnOneSideLeavesTheDecisionToTheComparer() {
		Immunization a = record("08", day(4), null);
		Immunization b = record(null, day(4), null);
		assertEquals(comparer.compare(a, b) == ComparisonResult.EQUAL, ImmunizationDoseMatcher.isSameDose(comparer, a, b));
	}

	@Test
	void aRecordWithoutAnAdministrationDateIsNeverMatched() {
		assertFalse(ImmunizationDoseMatcher.isSameDose(comparer, record("08", null, null), record("08", day(4), null)));
		assertFalse(ImmunizationDoseMatcher.isSameDose(comparer, record("08", day(4), null), record("08", null, null)));
		assertFalse(ImmunizationDoseMatcher.isSameDose(comparer, null, record("08", day(4), null)));
	}

	private static Immunization record(String cvx, Date date, String lot) {
		Immunization immunization = new Immunization();
		immunization.setCVX(cvx);
		immunization.setDate(date);
		immunization.setLotNumber(lot);
		immunization.setSource(ImmunizationSource.HISTORICAL);
		immunization.setOrganisationID("TENANT");
		return immunization;
	}

	private static Date day(int dayOfMonth) {
		Calendar calendar = Calendar.getInstance();
		calendar.clear();
		calendar.set(2021, Calendar.MARCH, dayOfMonth);
		return calendar.getTime();
	}
}
