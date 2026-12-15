package org.immregistries.iis.kernal.mapping.requesters;

import org.immregistries.iis.kernal.model.BusinessIdentifier;
import org.immregistries.iis.kernal.model.VaccinationReported;
import org.junit.jupiter.api.Test;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VaccinationSavePlanTest {

	@Test
	void newVaccinationWithNoIdIsCreatedAndDoesNotKeepABlankFhirId() {
		VaccinationReported reported = new VaccinationReported();
		reported.setVaccineCvxCode("08");
		reported.setAdministeredDate(new Date());

		VaccinationSavePlan plan = VaccinationSavePlan.forReported(reported);

		assertEquals(VaccinationSavePlan.Mode.CREATE, plan.getMode());
		assertTrue(plan.isCreateOnly());
		assertTrue(plan.shouldClearId());
		assertFalse(plan.hasIdentifierCriteria());
	}

	@Test
	void secondVaccineInAVxuIsAlsoCreatedWhenItHasItsOwnFillerId() {
		VaccinationReported first = vaccination("ord-1", "08", day(2020, 1, 15));
		VaccinationReported second = vaccination("ord-2", "03", day(2020, 3, 1));

		VaccinationSavePlan firstPlan = VaccinationSavePlan.forReported(first);
		VaccinationSavePlan secondPlan = VaccinationSavePlan.forReported(second);

		assertEquals(VaccinationSavePlan.Mode.UPDATE_BY_IDENTIFIER, firstPlan.getMode());
		assertEquals(VaccinationSavePlan.Mode.UPDATE_BY_IDENTIFIER, secondPlan.getMode());
		assertTrue(firstPlan.shouldClearId());
		assertTrue(secondPlan.shouldClearId());
		assertEquals("ord-1", firstPlan.getFillerValue());
		assertEquals("ord-2", secondPlan.getFillerValue());
		assertEquals("08", firstPlan.getCvxCode());
		assertEquals("03", secondPlan.getCvxCode());
		// Distinct identifier+CVX+date criteria so the second save cannot
		// overwrite the first Immunization.
		assertFalse(firstPlan.getFillerValue().equals(secondPlan.getFillerValue())
			&& firstPlan.getCvxCode().equals(secondPlan.getCvxCode())
			&& firstPlan.getAdministeredDate().equals(secondPlan.getAdministeredDate()));
	}

	@Test
	void twoShotsThatShareAnOrderIdStillUseCvxAndDateSoTheyAreNotCollapsed() {
		Date sameDay = day(2020, 1, 15);
		VaccinationReported hepB = vaccination("SHARED-ORC", "08", sameDay);
		VaccinationReported mmr = vaccination("SHARED-ORC", "03", sameDay);

		VaccinationSavePlan hepBPlan = VaccinationSavePlan.forReported(hepB);
		VaccinationSavePlan mmrPlan = VaccinationSavePlan.forReported(mmr);

		assertEquals("SHARED-ORC", hepBPlan.getFillerValue());
		assertEquals("SHARED-ORC", mmrPlan.getFillerValue());
		assertEquals("08", hepBPlan.getCvxCode());
		assertEquals("03", mmrPlan.getCvxCode());
		assertFalse(hepBPlan.getCvxCode().equals(mmrPlan.getCvxCode()));
	}

	@Test
	void existingVaccinationIdIsUpdatedById() {
		VaccinationReported reported = vaccination("ord-9", "08", day(2020, 1, 15));
		reported.setVaccinationId("imm-123");

		VaccinationSavePlan plan = VaccinationSavePlan.forReported(reported);

		assertEquals(VaccinationSavePlan.Mode.UPDATE_BY_ID, plan.getMode());
		assertFalse(plan.isCreateOnly());
		assertFalse(plan.shouldClearId());
		assertFalse(plan.hasIdentifierCriteria());
		assertEquals("imm-123", plan.getVaccinationId());
	}

	@Test
	void blankVaccinationIdIsTreatedAsNew() {
		VaccinationReported reported = new VaccinationReported();
		reported.setVaccinationId("");
		reported.setVaccineCvxCode("08");

		VaccinationSavePlan plan = VaccinationSavePlan.forReported(reported);

		assertEquals(VaccinationSavePlan.Mode.CREATE, plan.getMode());
		assertTrue(plan.shouldClearId());
		assertNull(plan.getVaccinationId());
	}

	@Test
	void fillerIdentifierIsPreferredOverAPlacerIdentifier() {
		VaccinationReported reported = new VaccinationReported();
		BusinessIdentifier placer = new BusinessIdentifier();
		placer.setType(BusinessIdentifier.PLACER_TYPE_VALUE);
		placer.setValue("placer-only");
		BusinessIdentifier filler = new BusinessIdentifier();
		filler.setType(BusinessIdentifier.FILLER_TYPE_VALUE);
		filler.setSystem("urn:iis:order");
		filler.setValue("filler-99");
		reported.addBusinessIdentifier(placer);
		reported.addBusinessIdentifier(filler);
		reported.setVaccineCvxCode("08");
		reported.setAdministeredDate(day(2020, 1, 15));

		VaccinationSavePlan plan = VaccinationSavePlan.forReported(reported);

		assertTrue(plan.hasIdentifierCriteria());
		assertEquals("filler-99", plan.getFillerValue());
		assertEquals("urn:iis:order", plan.getFillerSystem());
	}

	@Test
	void nullReportedIsCreated() {
		VaccinationSavePlan plan = VaccinationSavePlan.forReported(null);
		assertEquals(VaccinationSavePlan.Mode.CREATE, plan.getMode());
		assertTrue(plan.shouldClearId());
	}

	private static VaccinationReported vaccination(String fillerValue, String cvx, Date administered) {
		VaccinationReported reported = new VaccinationReported();
		BusinessIdentifier filler = new BusinessIdentifier();
		filler.setType(BusinessIdentifier.FILLER_TYPE_VALUE);
		filler.setValue(fillerValue);
		reported.addBusinessIdentifier(filler);
		reported.setVaccineCvxCode(cvx);
		reported.setAdministeredDate(administered);
		return reported;
	}

	@Test
	void anIdWrittenEarlierInTheSameMessageIsNotUpdatedAgain() {
		VaccinationReported earlier = vaccination("SHARED-ORC", "08", day(2020, 1, 15));
		earlier.setVaccinationId("5");
		VaccinationReported later = vaccination("SHARED-ORC", "08", day(2020, 1, 15));
		later.setVaccinationId("5");

		VaccinationSavePlan plan = VaccinationSavePlan.forReported(later, java.util.List.of(earlier));

		assertEquals(VaccinationSavePlan.Mode.UPDATE_BY_IDENTIFIER, plan.getMode());
		assertTrue(plan.shouldClearId());
		assertNull(plan.chooseUpdateTarget(java.util.List.of("5")));
	}

	@Test
	void saveByIdentifierUpdatesTheOldestMatchNotWrittenEarlierInTheMessage() {
		VaccinationReported earlier = vaccination("SHARED-ORC", "08", day(2020, 1, 15));
		earlier.setVaccinationId("9");
		VaccinationReported later = vaccination("SHARED-ORC", "08", day(2020, 1, 15));

		VaccinationSavePlan plan = VaccinationSavePlan.forReported(later, java.util.List.of(earlier));

		assertEquals("10", plan.chooseUpdateTarget(java.util.List.of("12", "9", "10")));
		assertNull(plan.chooseUpdateTarget(java.util.List.of("9")));
		assertNull(plan.chooseUpdateTarget(java.util.List.of()));
	}

	@Test
	void aSaveOnItsOwnUpdatesTheOldestMatch() {
		VaccinationSavePlan plan = VaccinationSavePlan.forReported(vaccination("ord-1", "08", day(2020, 1, 15)));

		assertEquals("9", plan.chooseUpdateTarget(java.util.List.of("10", "9")));
	}

	@SuppressWarnings("deprecation")
	private static Date day(int year, int month, int day) {
		return new Date(year - 1900, month - 1, day);
	}
}
