package org.immregistries.iis.kernal.logic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import junit.framework.TestCase;
import org.immregistries.iis.kernal.model.VaccinationMaster;
import org.immregistries.iis.kernal.model.VaccinationReported;

/**
 * Two doses of the same CVX given on the same day must both be in the history used for the Z32/Z42
 * RSP, the V2-to-FHIR bundle and the forecast. Reports of the same dose (same CVX and day, with no
 * conflicting lot number or body site) are still collapsed to the most recently reported one.
 */
public class VaccinationHistorySelectorTest extends TestCase {

  private static int nextId = 1;

  public void testTwoSameDayDosesOfTheSameCvxWithDifferentLotsAreBothKept() {
    VaccinationMaster left = dose(2021, 3, 4, "08", "LOT-A", "");
    VaccinationMaster right = dose(2021, 3, 4, "08", "LOT-B", "");
    List<VaccinationMaster> history = VaccinationHistorySelector.select(Arrays.asList(left, right));
    assertEquals(2, history.size());
    assertTrue(history.contains(left));
    assertTrue(history.contains(right));
  }

  public void testTwoSameDayDosesOfTheSameCvxWithDifferentBodySitesAreBothKept() {
    VaccinationMaster left = dose(2021, 3, 4, "08", "", "LT");
    VaccinationMaster right = dose(2021, 3, 4, "08", "", "RT");
    List<VaccinationMaster> history = VaccinationHistorySelector.select(Arrays.asList(left, right));
    assertEquals(2, history.size());
  }

  public void testSameDayDosesOfDifferentCvxAreBothKept() {
    VaccinationMaster hepB = dose(2021, 3, 4, "08", "", "");
    VaccinationMaster dtap = dose(2021, 3, 4, "20", "", "");
    List<VaccinationMaster> history = VaccinationHistorySelector.select(Arrays.asList(hepB, dtap));
    assertEquals(2, history.size());
  }

  public void testSameCvxOnDifferentDaysAreBothKept() {
    VaccinationMaster first = dose(2021, 3, 4, "08", "LOT-A", "");
    VaccinationMaster second = dose(2021, 4, 4, "08", "LOT-A", "");
    List<VaccinationMaster> history = VaccinationHistorySelector.select(Arrays.asList(first, second));
    assertEquals(2, history.size());
  }

  public void testRepeatedReportsOfTheSameDoseWithTheSameLotAreCollapsedToTheLatestReport() {
    VaccinationMaster earlier = dose(2021, 3, 4, "08", "LOT-A", "LT");
    VaccinationMaster later = dose(2021, 3, 4, "08", "lot-a", "LT");
    List<VaccinationMaster> history =
        VaccinationHistorySelector.select(Arrays.asList(earlier, later));
    assertEquals(1, history.size());
    assertSame(later, history.get(0));
  }

  public void testRepeatedReportsOfTheSameDoseWithoutLotsAreStillCollapsed() {
    VaccinationMaster earlier = dose(2021, 3, 4, "08", "", "");
    VaccinationMaster later = dose(2021, 3, 4, "08", "", "");
    List<VaccinationMaster> history =
        VaccinationHistorySelector.select(Arrays.asList(earlier, later));
    assertEquals(1, history.size());
    assertSame(later, history.get(0));
  }

  public void testAReportWithoutALotDoesNotSplitADoseThatHasALot() {
    VaccinationMaster withLot = dose(2021, 3, 4, "08", "LOT-A", "");
    VaccinationMaster withoutLot = dose(2021, 3, 4, "08", "", "");
    List<VaccinationMaster> history =
        VaccinationHistorySelector.select(Arrays.asList(withLot, withoutLot));
    assertEquals(1, history.size());
    assertSame(withoutLot, history.get(0));
  }

  public void testHistoryIsOrderedByDateThenCvxAndUndatedOrUncodedDosesAreLeftOut() {
    VaccinationMaster later = dose(2021, 5, 1, "08", "", "");
    VaccinationMaster dtap = dose(2021, 3, 4, "20", "", "");
    VaccinationMaster hepB = dose(2021, 3, 4, "08", "", "");
    VaccinationMaster undated = dose(2021, 3, 4, "03", "", "");
    undated.setAdministeredDate(null);
    VaccinationMaster uncoded = dose(2021, 3, 4, "", "", "");
    List<VaccinationMaster> history = VaccinationHistorySelector.select(
        new ArrayList<VaccinationMaster>(Arrays.asList(later, dtap, undated, hepB, uncoded)));
    assertEquals(Arrays.asList(hepB, dtap, later), history);
  }

  public void testThreeSameDayDosesWhereTwoShareALot() {
    VaccinationMaster a = dose(2021, 3, 4, "08", "LOT-A", "");
    VaccinationMaster b = dose(2021, 3, 4, "08", "LOT-B", "");
    VaccinationMaster aAgain = dose(2021, 3, 4, "08", "LOT-A", "");
    List<VaccinationMaster> history =
        VaccinationHistorySelector.select(Arrays.asList(a, b, aAgain));
    assertEquals(2, history.size());
    assertTrue(history.contains(aAgain));
    assertTrue(history.contains(b));
    assertFalse(history.contains(a));
  }

  private static VaccinationMaster dose(int year, int month, int day, String cvx, String lot,
      String bodySite) {
    VaccinationReported reported = new VaccinationReported();
    reported.setLotnumber(lot);
    reported.setBodySite(bodySite);
    reported.setVaccineCvxCode(cvx);
    VaccinationMaster vaccination = new VaccinationMaster();
    vaccination.setVaccinationId(nextId++);
    vaccination.setAdministeredDate(date(year, month, day));
    vaccination.setVaccineCvxCode(cvx);
    vaccination.setVaccinationReported(reported);
    return vaccination;
  }

  private static Date date(int year, int month, int day) {
    Calendar calendar = Calendar.getInstance();
    calendar.clear();
    calendar.set(year, month - 1, day);
    return calendar.getTime();
  }
}
