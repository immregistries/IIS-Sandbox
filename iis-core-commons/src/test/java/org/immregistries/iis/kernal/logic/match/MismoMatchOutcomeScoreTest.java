package org.immregistries.iis.kernal.logic.match;

import ca.uhn.fhir.mdm.api.MdmMatchOutcome;
import org.hl7.fhir.instance.model.api.IAnyResource;
import org.immregistries.mismo.match.PatientMatchDetermination;
import org.immregistries.mismo.match.PatientMatchResult;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MismoMatchOutcomeScoreTest {

	static class Result extends PatientMatchResult {
		Result(PatientMatchDetermination determination) {
			setDetermination(determination);
		}
	}

	private final PatientMismoConversionService<IAnyResource> service = new PatientMismoConversionService<IAnyResource>() {
		@Override
		public org.immregistries.mismo.match.model.Patient convert(IAnyResource patient) {
			return null;
		}

		@Override
		public org.immregistries.mismo.match.model.Patient convertIncludingLink(IAnyResource patient) {
			return null;
		}
	};

	private MdmMatchOutcome outcome(PatientMatchDetermination determination) {
		return service.mismoResultToMdmMatchOutcome(new Result(determination));
	}

	@Test
	void everyMismoOutcomeHasAScoreSoHapiCanSortSeveralCandidates() {
		List<MdmMatchOutcome> outcomes = new ArrayList<>();
		for (PatientMatchDetermination d : PatientMatchDetermination.values()) {
			MdmMatchOutcome o = outcome(d);
			assertNotNull(o.getScore(), d.name());
			assertNotNull(o.getNormalizedScore(), d.name());
			outcomes.add(o);
		}
		// Same comparator key HAPI's $match uses: the normalized score, descending.
		outcomes.sort(Comparator.comparing(MdmMatchOutcome::getNormalizedScore).reversed());
		assertEquals(outcomes.size(), PatientMatchDetermination.values().length);
	}

	@Test
	void matchResultsKeepTheirMeaning() {
		MdmMatchOutcome match = outcome(PatientMatchDetermination.MATCH);
		assertTrue(match.isMatch());
		assertTrue(match.isEidMatch());
		assertEquals(1.0, match.getNormalizedScore());

		MdmMatchOutcome possible = outcome(PatientMatchDetermination.POSSIBLE_MATCH);
		assertTrue(possible.isPossibleMatch());
		assertFalse(possible.isMatch());
		assertEquals(0.5, possible.getNormalizedScore());

		MdmMatchOutcome noMatch = outcome(PatientMatchDetermination.NO_MATCH);
		assertFalse(noMatch.isMatch());
		assertFalse(noMatch.isPossibleMatch());
		assertEquals(0.0, noMatch.getNormalizedScore());
	}

	@Test
	void sharedHapiConstantsAreNotMutated() {
		outcome(PatientMatchDetermination.POSSIBLE_MATCH);
		outcome(PatientMatchDetermination.NO_MATCH);
		assertEquals(null, MdmMatchOutcome.POSSIBLE_MATCH.getScore());
		assertEquals(null, MdmMatchOutcome.NO_MATCH.getScore());
	}
}
