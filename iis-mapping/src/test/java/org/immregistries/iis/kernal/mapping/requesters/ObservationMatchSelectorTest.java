package org.immregistries.iis.kernal.mapping.requesters;

import org.immregistries.iis.kernal.model.ObservationReported;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

class ObservationMatchSelectorTest {
	private static final String CONTRAINDICATION = "30945-0";
	private static final String IMMUNITY = "59784-9";

	@Test
	void sameCodeAndValueIsTheSameObservation() {
		ObservationReported stored = observation("1", CONTRAINDICATION, "91930004");
		ObservationReported reported = observation("", CONTRAINDICATION, "91930004");

		assertSame(stored, ObservationMatchSelector.findExisting(List.of(stored), reported));
	}

	@Test
	void sameCodeWithADifferentValueIsANewObservationSoTheFirstIsNotOverwritten() {
		ObservationReported eggAllergy = observation("1", CONTRAINDICATION, "91930004");
		ObservationReported reported = observation("", CONTRAINDICATION, "294847001");

		assertNull(ObservationMatchSelector.findExisting(List.of(eggAllergy), reported));
	}

	@Test
	void differentCodeWithTheSameValueIsANewObservation() {
		ObservationReported stored = observation("1", CONTRAINDICATION, "38907003");
		ObservationReported reported = observation("", IMMUNITY, "38907003");

		assertNull(ObservationMatchSelector.findExisting(List.of(stored), reported));
	}

	@Test
	void picksTheMatchingObservationOutOfSeveral() {
		ObservationReported contraindication = observation("1", CONTRAINDICATION, "91930004");
		ObservationReported immunity = observation("2", IMMUNITY, "38907003");
		ObservationReported reported = observation("", IMMUNITY, "38907003");

		assertSame(immunity, ObservationMatchSelector.findExisting(List.of(contraindication, immunity), reported));
	}

	@Test
	void missingCodesAndValuesAreTreatedAsEmpty() {
		ObservationReported stored = observation("1", null, null);
		ObservationReported reported = observation("", "", "");

		assertTrue(ObservationMatchSelector.sameObservation(stored, reported));
		assertFalse(ObservationMatchSelector.sameObservation(stored, observation("", CONTRAINDICATION, "")));
	}

	@Test
	void nothingToMatchAgainstIsANewObservation() {
		ObservationReported reported = observation("", CONTRAINDICATION, "91930004");

		assertNull(ObservationMatchSelector.findExisting(List.of(), reported));
		assertNull(ObservationMatchSelector.findExisting(null, reported));
		assertNull(ObservationMatchSelector.findExisting(List.of(reported), null));
	}

	private static ObservationReported observation(String id, String code, String valueCode) {
		ObservationReported observation = new ObservationReported();
		observation.setObservationId(id);
		observation.setIdentifierCode(code);
		observation.setValueCode(valueCode);
		return observation;
	}
}
