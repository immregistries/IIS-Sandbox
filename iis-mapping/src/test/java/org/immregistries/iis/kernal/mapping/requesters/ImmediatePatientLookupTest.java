package org.immregistries.iis.kernal.mapping.requesters;

import org.immregistries.iis.kernal.model.BusinessIdentifier;
import org.immregistries.iis.kernal.model.IisPatient;
import org.immregistries.iis.kernal.model.ModelName;
import org.immregistries.iis.kernal.model.PatientMaster;
import org.immregistries.iis.kernal.model.PatientReported;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Regression for "query too soon after an accepted VXU": a source patient
 * that has just been stored must be found in the same process with no sleep,
 * even when a GOLDEN_RECORD does not exist yet.
 */
class ImmediatePatientLookupTest {

	@Test
	void vxuThenQbpFindsThePatientWithNoSleepWhenGoldenRecordIsMissing() {
		PatientMaster justStored = new PatientMaster();
		justStored.setPatientId("src-immediate");
		justStored.setReportedDate(new Date());
		justStored.addPatientName(new ModelName("SORENSON", "ALEX", "", "L"));
		BusinessIdentifier mrn = new BusinessIdentifier();
		mrn.setType(BusinessIdentifier.MRN_TYPE_VALUE);
		mrn.setValue("MRN-IMMEDIATE");
		justStored.addBusinessIdentifier(mrn);

		// Store state immediately after VXU: source patient only, no golden.
		List<PatientMaster> goldens = List.of();
		List<PatientMaster> sources = List.of(justStored);

		List<PatientMaster> visibleInUi = PatientMatchSelector.mergePreferGolden(goldens, sources);
		assertEquals(1, visibleInUi.size());
		assertSame(justStored, visibleInUi.get(0));

		IisPatient qbpQuery = new IisPatient();
		qbpQuery.addBusinessIdentifier(mrn);
		qbpQuery.addPatientName(new ModelName("SORENSON", "ALEX", "", "L"));

		List<PatientReported> multipleMatches = new ArrayList<>();
		List<PatientMaster> storeHits = PatientMatchSelector.mergePreferGolden(goldens, sources);
		storeHits = PatientMatchSelector.applyCutoff(storeHits, null);
		PatientMaster qbpMatch = PatientMatchSelector.selectSingleFromMasters(storeHits, multipleMatches);

		assertNotNull(qbpMatch);
		assertEquals("src-immediate", qbpMatch.getPatientId());
		assertEquals("MRN-IMMEDIATE", qbpMatch.getMainBusinessIdentifier().getValue());
		assertEquals(1, multipleMatches.size());
	}

	@Test
	void snailFlavorStillHidesAPatientReportedAfterTheCutoff() {
		PatientMaster justStored = new PatientMaster();
		justStored.setPatientId("src-snail");
		justStored.setReportedDate(new Date());
		BusinessIdentifier mrn = new BusinessIdentifier();
		mrn.setType(BusinessIdentifier.MRN_TYPE_VALUE);
		mrn.setValue("MRN-SNAIL");
		justStored.addBusinessIdentifier(mrn);

		Date cutoff = new Date(System.currentTimeMillis() - 30_000L);
		List<PatientMaster> storeHits = PatientMatchSelector.mergePreferGolden(List.of(), List.of(justStored));
		storeHits = PatientMatchSelector.applyCutoff(storeHits, cutoff);

		assertEquals(0, storeHits.size());
		assertEquals(null, PatientMatchSelector.selectSingleFromMasters(storeHits, new ArrayList<>()));
	}
}
