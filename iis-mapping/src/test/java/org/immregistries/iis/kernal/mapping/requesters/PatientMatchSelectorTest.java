package org.immregistries.iis.kernal.mapping.requesters;

import org.immregistries.iis.kernal.model.BusinessIdentifier;
import org.immregistries.iis.kernal.model.PatientMaster;
import org.immregistries.iis.kernal.model.PatientReported;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PatientMatchSelectorTest {

	@Test
	void snailCutoffSkipsATooRecentEntryAndContinuesToAnOlderGolden() {
		Date cutoff = minutesAgo(1);
		PatientMaster tooRecent = patient("new", "MRN-NEW", secondsAgo(10));
		PatientMaster olderGolden = patient("old", "MRN-OLD", minutesAgo(5));

		List<PatientReported> multipleMatches = new ArrayList<>();
		List<PatientMatchSelector.Candidate> candidates = List.of(
			candidate(tooRecent, true, new BigDecimal("0.95")),
			candidate(olderGolden, true, new BigDecimal("0.90"))
		);

		PatientMaster selected = PatientMatchSelector.selectSingleMatch(candidates, multipleMatches, cutoff);

		assertSame(olderGolden, selected);
		assertEquals(1, multipleMatches.size());
		assertEquals("old", multipleMatches.get(0).getPatientId());
	}

	@Test
	void sourcePatientIsSelectedImmediatelyWhenNoGoldenRecordExists() {
		// VXU just accepted: the source Patient is in the store, MDM has not
		// created a GOLDEN_RECORD yet, and there is no wait.
		PatientMaster source = patient("src-1", "MRN-123", new Date());
		List<PatientReported> multipleMatches = new ArrayList<>();

		PatientMaster selected = PatientMatchSelector.selectSingleMatch(
			List.of(candidate(source, false, null)),
			multipleMatches,
			null);

		assertSame(source, selected);
		assertEquals(1, multipleMatches.size());
	}

	@Test
	void goldenRecordIsPreferredOverASourceWithTheSameIdentifier() {
		PatientMaster source = patient("src-1", "MRN-123", new Date());
		PatientMaster golden = patient("gold-1", "MRN-123", new Date());
		List<PatientReported> multipleMatches = new ArrayList<>();

		PatientMaster selected = PatientMatchSelector.selectSingleMatch(
			List.of(candidate(source, false, new BigDecimal("0.99")),
				candidate(golden, true, new BigDecimal("0.80"))),
			multipleMatches,
			null);

		assertSame(golden, selected);
	}

	@Test
	void lowScoringGoldenIsNotASingleMatch() {
		PatientMaster golden = patient("gold-low", "MRN-LOW", new Date());
		List<PatientReported> multipleMatches = new ArrayList<>();

		PatientMaster selected = PatientMatchSelector.selectSingleMatch(
			List.of(candidate(golden, true, new BigDecimal("0.20"))),
			multipleMatches,
			null);

		assertNull(selected);
		assertEquals(1, multipleMatches.size());
	}

	@Test
	void twoQualifyingSourcesAreNotCollapsedToASingleMatch() {
		PatientMaster first = patient("s1", "MRN-A", new Date());
		PatientMaster second = patient("s2", "MRN-B", new Date());
		List<PatientReported> multipleMatches = new ArrayList<>();

		PatientMaster selected = PatientMatchSelector.selectSingleMatch(
			List.of(candidate(first, false, null), candidate(second, false, null)),
			multipleMatches,
			null);

		assertNull(selected);
		assertEquals(2, multipleMatches.size());
	}

	@Test
	void mergePreferGoldenAddsOnlyUnlinkedSources() {
		PatientMaster golden = patient("gold-1", "MRN-123", new Date());
		PatientMaster linkedSource = patient("src-linked", "MRN-123", new Date());
		PatientMaster unlinked = patient("src-new", "MRN-999", new Date());

		List<PatientMaster> merged = PatientMatchSelector.mergePreferGolden(
			List.of(golden), List.of(linkedSource, unlinked));

		assertEquals(2, merged.size());
		assertSame(golden, merged.get(0));
		assertSame(unlinked, merged.get(1));
	}

	@Test
	void snailCutoffDoesNotHideAJustAcceptedPatientWhenNoSnailFlavorIsSet() {
		PatientMaster source = patient("src-now", "MRN-NOW", new Date());
		assertFalse(PatientMatchSelector.isTooRecent(null, source.getReportedDate()));
		assertTrue(PatientMatchSelector.isTooRecent(minutesAgo(1), source.getReportedDate()));
		assertFalse(PatientMatchSelector.isTooRecent(minutesAgo(1), minutesAgo(5)));
		assertFalse(PatientMatchSelector.isTooRecent(minutesAgo(1), null));
	}

	@Test
	void applyCutoffDropsTooRecentPatientsButKeepsOlderOnes() {
		Date cutoff = minutesAgo(1);
		PatientMaster tooRecent = patient("new", "MRN-NEW", secondsAgo(10));
		PatientMaster older = patient("old", "MRN-OLD", minutesAgo(5));

		List<PatientMaster> kept = PatientMatchSelector.applyCutoff(List.of(tooRecent, older), cutoff);

		assertEquals(List.of(older), kept);
	}

	private static PatientMatchSelector.Candidate candidate(PatientMaster master, boolean golden, BigDecimal score) {
		PatientReported reported = new PatientReported();
		reported.setPatientId(master.getPatientId());
		reported.setBusinessIdentifiers(master.getBusinessIdentifiers());
		reported.setReportedDate(master.getReportedDate());
		reported.setMasterRecord(golden ? master : null);
		return new PatientMatchSelector.Candidate(master, reported, golden, score);
	}

	private static PatientMaster patient(String id, String mrn, Date reportedDate) {
		PatientMaster patient = new PatientMaster();
		patient.setPatientId(id);
		patient.setReportedDate(reportedDate);
		BusinessIdentifier identifier = new BusinessIdentifier();
		identifier.setType(BusinessIdentifier.MRN_TYPE_VALUE);
		identifier.setValue(mrn);
		patient.addBusinessIdentifier(identifier);
		return patient;
	}

	private static Date minutesAgo(int minutes) {
		Calendar calendar = Calendar.getInstance();
		calendar.add(Calendar.MINUTE, -minutes);
		return calendar.getTime();
	}

	private static Date secondsAgo(int seconds) {
		Calendar calendar = Calendar.getInstance();
		calendar.add(Calendar.SECOND, -seconds);
		return calendar.getTime();
	}
}
