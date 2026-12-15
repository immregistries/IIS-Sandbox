package org.immregistries.iis.kernal.logic;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.commons.lang3.StringUtils;
import org.immregistries.iis.kernal.model.VaccinationMaster;
import org.immregistries.iis.kernal.model.VaccinationReported;

/**
 * Builds the immunization history returned in a Z32/Z42 RSP and in the V2-to-FHIR bundle, and used
 * as the forecast input.
 *
 * <p>The same dose is often reported more than once, for example by two organizations, and each
 * report is stored as its own VaccinationMaster. Reports of the same vaccine (CVX) on the same day
 * are therefore treated as one dose, and the most recently reported one is kept. Two doses of the
 * same CVX on the same day are separate doses, though, when both carry a lot number and the lot
 * numbers differ, or both carry a body site and the body sites differ; those are all kept.
 */
public final class VaccinationHistorySelector {

  private VaccinationHistorySelector() {
  }

  /**
   * @param vmList the patient's stored vaccinations, ordered by reported record ascending, so that
   *     a later report replaces an earlier report of the same dose
   */
  public static List<VaccinationMaster> select(List<VaccinationMaster> vmList) {
    SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd");
    Map<String, List<VaccinationMaster>> dosesByDayAndCvx =
        new LinkedHashMap<String, List<VaccinationMaster>>();
    for (VaccinationMaster vaccinationMaster : vmList) {
      if (vaccinationMaster.getAdministeredDate() == null) {
        continue;
      }
      String cvx = vaccinationMaster.getVaccineCvxCode();
      if (cvx == null || cvx.equals("")) {
        continue;
      }
      String key = sdf.format(vaccinationMaster.getAdministeredDate());
      key = key + key + cvx;
      List<VaccinationMaster> doses = dosesByDayAndCvx.get(key);
      if (doses == null) {
        doses = new ArrayList<VaccinationMaster>();
        dosesByDayAndCvx.put(key, doses);
      }
      int sameDose = -1;
      for (int i = 0; i < doses.size(); i++) {
        if (isSameDose(doses.get(i), vaccinationMaster)) {
          sameDose = i;
          break;
        }
      }
      if (sameDose >= 0) {
        doses.set(sameDose, vaccinationMaster);
      } else {
        doses.add(vaccinationMaster);
      }
    }
    List<String> keyList = new ArrayList<String>(dosesByDayAndCvx.keySet());
    Collections.sort(keyList);
    List<VaccinationMaster> vaccinationMasterList = new ArrayList<VaccinationMaster>();
    for (String key : keyList) {
      vaccinationMasterList.addAll(dosesByDayAndCvx.get(key));
    }
    return vaccinationMasterList;
  }

  /** Same CVX and day (same group), unless lot numbers or body sites show two different doses. */
  static boolean isSameDose(VaccinationMaster a, VaccinationMaster b) {
    return !conflicts(lotNumber(a), lotNumber(b)) && !conflicts(bodySite(a), bodySite(b));
  }

  private static boolean conflicts(String a, String b) {
    return StringUtils.isNotBlank(a) && StringUtils.isNotBlank(b) && !a.trim().equalsIgnoreCase(b.trim());
  }

  private static String lotNumber(VaccinationMaster vaccination) {
    VaccinationReported reported = vaccination.getVaccinationReported();
    return reported == null ? null : reported.getLotnumber();
  }

  private static String bodySite(VaccinationMaster vaccination) {
    VaccinationReported reported = vaccination.getVaccinationReported();
    return reported == null ? null : reported.getBodySite();
  }
}
