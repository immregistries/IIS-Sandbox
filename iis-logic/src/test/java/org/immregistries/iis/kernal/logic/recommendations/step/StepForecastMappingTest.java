package org.immregistries.iis.kernal.logic.recommendations.step;

import org.immregistries.vfa.connect.model.Admin;
import org.immregistries.vfa.connect.model.VaccineGroup;
import org.junit.jupiter.api.Test;

import static org.immregistries.iis.kernal.logic.recommendations.step.StepForecastParserTest.date;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Step status words and antigen labels, mapped to the admin statuses and vaccine groups the IIS reports. */
class StepForecastMappingTest {

	@Test
	void statusWords() throws Exception {
		assertEquals(Admin.DUE, StepForecastMapping.admin("due", null, date("20261210")));
		assertEquals(Admin.DUE_LATER, StepForecastMapping.admin("due later", date("20200101"), date("20261210")));
		assertEquals(Admin.DUE_LATER, StepForecastMapping.admin("Due Later", null, date("20261210")));
		assertEquals(Admin.COMPLETE, StepForecastMapping.admin("Complete", null, date("20261210")));
		assertEquals(Admin.IMMUNE, StepForecastMapping.admin("Immune", null, date("20261210")));
		assertEquals(Admin.AGED_OUT, StepForecastMapping.admin("Aged Out", null, date("20261210")));
		assertEquals(Admin.CONTRAINDICATED, StepForecastMapping.admin("Contraindicated", null, date("20261210")));
		assertEquals(Admin.NOT_RECOMMENDED, StepForecastMapping.admin("Not Recommended", null, date("20261210")));
		assertEquals(Admin.NOT_COMPLETE, StepForecastMapping.admin("Not Complete", date("20271210"), date("20261210")));
		assertEquals(Admin.UNKNOWN, StepForecastMapping.admin("null", null, date("20261210")));
		assertEquals(Admin.UNKNOWN, StepForecastMapping.admin("not complete yet", null, date("20261210")));
	}

	@Test
	void dueBecomesOverdueOnTheOverdueDate() throws Exception {
		assertEquals(Admin.DUE, StepForecastMapping.admin("due", date("20261211"), date("20261210")));
		assertEquals(Admin.OVERDUE, StepForecastMapping.admin("due", date("20261210"), date("20261210")));
		assertEquals(Admin.OVERDUE, StepForecastMapping.admin("due", date("20261201"), date("20261210")));
		assertEquals(Admin.OVERDUE, StepForecastMapping.admin("Not Complete", date("20261201"), date("20261210")));
		// the time of day on the evaluation date does not matter
		java.util.Date lateOnTheDay = new java.util.Date(date("20261210").getTime() + 23L * 3600 * 1000);
		assertEquals(Admin.OVERDUE, StepForecastMapping.admin("due", date("20261210"), lateOnTheDay));
	}

	private static int group(String label) throws Exception {
		VaccineGroup vaccineGroup = StepForecastMapping.vaccineGroup(label, date("20200101"), date("20261210"));
		return vaccineGroup == null ? -1 : vaccineGroup.getVaccineGroupId();
	}

	@Test
	void antigenLabels() throws Exception {
		assertEquals(VaccineGroup.ID_HEPB, group("HepB"));
		assertEquals(VaccineGroup.ID_HEPA, group("HepA"));
		assertEquals(VaccineGroup.ID_HIB, group("Hib"));
		assertEquals(VaccineGroup.ID_POLIO, group("Polio"));
		assertEquals(VaccineGroup.ID_PNEUMO, group("Pneumococcal"));
		assertEquals(VaccineGroup.ID_PNEUMO, group("Pneumococcal "));
		assertEquals(VaccineGroup.ID_ROTA, group("Rotavirus"));
		assertEquals(VaccineGroup.ID_INFLUENZA, group("Influenza"));
		assertEquals(VaccineGroup.ID_VAR, group("Varicella"));
		assertEquals(VaccineGroup.ID_MMR, group("MMR"));
		assertEquals(VaccineGroup.ID_MMR, group("Measles"));
		assertEquals(VaccineGroup.ID_MMR, group("Mumps"));
		assertEquals(VaccineGroup.ID_MMR, group("Rubella"));
		assertEquals(VaccineGroup.ID_HPV, group("HPV"));
		assertEquals(VaccineGroup.ID_MENING, group("Meningococcal"));
		assertEquals(VaccineGroup.ID_MENINGB, group("Meningococcal B"));
		assertEquals(VaccineGroup.ID_MENINGB, group("Meningococcal  B"));
		assertEquals(VaccineGroup.ID_SHINGRIX_ZOSTER, group("Zoster"));
		assertEquals(VaccineGroup.ID_COVID, group("COVID-19"));
		assertEquals(VaccineGroup.ID_RSV, group("RSV"));
		assertEquals(-1, group("Typhoid"));
		assertEquals(-1, group("Rabies"));
		assertEquals(-1, group(""));
		assertNull(StepForecastMapping.vaccineGroup(null, null, null));
	}

	@Test
	void pertussisFamilySwitchesToTdapOnTheSeventhBirthday() throws Exception {
		for (String label : new String[]{"Pertussis", "Diphtheria", "Tetanus", "DTaP", "Tdap", "Td"}) {
			assertEquals(VaccineGroup.ID_DTAP,
				StepForecastMapping.vaccineGroup(label, date("20190601"), date("20260531")).getVaccineGroupId(), label);
			assertEquals(VaccineGroup.ID_TDAP_TD,
				StepForecastMapping.vaccineGroup(label, date("20190601"), date("20260601")).getVaccineGroupId(), label);
			assertEquals(VaccineGroup.ID_DTAP_TDAP_TD,
				StepForecastMapping.vaccineGroup(label, null, date("20260601")).getVaccineGroupId(), label);
		}
	}
}
