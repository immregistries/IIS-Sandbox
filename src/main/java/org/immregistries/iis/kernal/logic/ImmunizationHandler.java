package org.immregistries.iis.kernal.logic;

import java.math.BigDecimal;
import java.text.ParseException;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import org.hibernate.Query;
import org.hibernate.Session;

import org.hl7.fhir.r4.model.Address;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.Extension;
import org.hl7.fhir.r4.model.Immunization;
import org.hl7.fhir.r4.model.Location;
import org.hl7.fhir.r4.model.Quantity;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.StringType;
import org.immregistries.iis.kernal.model.OrgLocation;
import org.immregistries.iis.kernal.model.PatientReported;
import org.immregistries.iis.kernal.model.VaccinationMaster;
import org.immregistries.iis.kernal.model.VaccinationReported;

import org.immregistries.vaccination_deduplication.computation_classes.Deterministic;
import org.immregistries.vaccination_deduplication.reference.ComparisonResult;
import org.immregistries.vaccination_deduplication.reference.ImmunizationSource;
import ca.uhn.fhir.rest.api.server.RequestDetails;

public class ImmunizationHandler {

  static final String CVX_SYSTEM = "http://hl7.org/fhir/sid/cvx";
  static final String CVX_OID = "urn:oid:2.16.840.1.113883.12.292";

  /**
   * Returns the CVX code of a vaccine CodeableConcept: the code of the coding in the CVX
   * system when there is one, otherwise the first coding that has a code. Returns an empty
   * string when the concept has no coded value.
   */
  public static String cvxCodeOf(CodeableConcept vaccineCode) {
    if (vaccineCode == null) {
      return "";
    }
    String fallback = "";
    for (Coding coding : vaccineCode.getCoding()) {
      String code = coding.getCode();
      if (code == null || code.trim().isEmpty()) {
        continue;
      }
      String system = coding.getSystem();
      if (CVX_SYSTEM.equals(system) || CVX_OID.equals(system)) {
        return code.trim();
      }
      if (fallback.isEmpty()) {
        fallback = code.trim();
      }
    }
    return fallback;
  }

  /** The calendar day (local midnight) of a date, or null. */
  static Date dayOf(Date date) {
    if (date == null) {
      return null;
    }
    Calendar calendar = Calendar.getInstance();
    calendar.setTime(date);
    calendar.set(Calendar.HOUR_OF_DAY, 0);
    calendar.set(Calendar.MINUTE, 0);
    calendar.set(Calendar.SECOND, 0);
    calendar.set(Calendar.MILLISECOND, 0);
    return calendar.getTime();
  }

  /**
   * This method set the patientReported information based on the patient information
   * @param patientReported the patientReported
   * @param i the Immunization resource
   */
  public static void patientReportedFromFhirImmunization(PatientReported patientReported,
      Immunization i) {
    if (!i.equals(null)) {
      patientReported.setReportedDate(i.getRecorded());
      patientReported.setUpdatedDate(i.getOccurrenceDateTimeType().getValue());
      patientReported.setPatientReportedAuthority(i.getIdentifierFirstRep().getValue());
      //patientReported.setPatientReportedType(patientReportedType);
    }

  }
  /**
   * This method set the vaccinnationReported information based on the immunization information
   * @param vaccinationReported the vaccinationReported
   * @param i the Immunization resource
   */
  public static void vaccinationReportedFromFhirImmunization(
      VaccinationReported vaccinationReported, Immunization i) {
    //vaccinationReported.setVaccinationReportedId(0);
    vaccinationReported.setVaccinationReportedExternalLink(i.getId());
    if (i.getRecorded() != null) {
      vaccinationReported.setReportedDate(i.getRecorded());
    } else {
      vaccinationReported.setReportedDate(new Date());
    }
    vaccinationReported.setUpdatedDate(new Date());
    vaccinationReported.setLotnumber(i.getLotNumber());
    vaccinationReported.setAdministeredDate(i.getOccurrenceDateTimeType().getValue());
    vaccinationReported.setAdministeredAmount(i.getDoseQuantity().getValue().toString());
    vaccinationReported.setExpirationDate(i.getExpirationDate());
    vaccinationReported.setVaccinationReportedExternalLink(i.getIdentifier().get(0).getValue());
    /*switch (i.getStatus().toCode()){
        case "completed" : vaccinationReported.setCompletionStatus("CP");
        case "entered-in-error" : vaccinationReported.setCompletionStatus("entered-in-error"); //TODO find accurate value
        case "not-done" : vaccinationReported.setCompletionStatus("not-done");  //TODO find accurate value
    }*/

    //vaccinationReported.setActionCode();
    vaccinationReported.setRefusalReasonCode(i.getReasonCodeFirstRep().getText());
    vaccinationReported.setVaccineCvxCode(cvxCodeOf(i.getVaccineCode()));
  }

  /**
   * This method set the vaccinnationMaster information based on the immunization information
   * @param vaccinationMaster the vaccinationReported
   * @param i the Immunization resource
   */
  public static void vaccinationMasterFromFhirImmunization(VaccinationMaster vaccinationMaster,
      Immunization i) {
    vaccinationMaster.setAdministeredDate(i.getOccurrenceDateTimeType().getValue());
    vaccinationMaster.setVaccineCvxCode(cvxCodeOf(i.getVaccineCode()));
  }

  /**
   * This method set the Location information based on the immunization information
   * @param orgLocation the orgLocation
   * @param i the Immunization resource
   */
  public static void orgLocationFromFhirImmunization(OrgLocation orgLocation, Immunization i) {
    Location l = i.getLocationTarget();
    orgLocation.setOrgFacilityCode(l.getId()); //TODO create an external identifier or change the usage of the name
    orgLocation.setOrgFacilityName(l.getName());
    //orgLocation.setLocationType(l.getTypeFirstRep());
    if (!l.getAddress().getLine().isEmpty()) {
      orgLocation.setAddressLine1(l.getAddress().getLine().get(0).getValueNotNull());
    }
    if (l.getAddress().getLine().size() > 1) {
      orgLocation.setAddressLine2(l.getAddress().getLine().get(1).getValueNotNull());
    }
    orgLocation.setAddressCity(l.getAddress().getCity());
    orgLocation.setAddressState(l.getAddress().getState());
    orgLocation.setAddressZip(l.getAddress().getPostalCode());
    orgLocation.setAddressCountry(l.getAddress().getCountry());
  }

  /**
   * This methods create the immunization resource based on the vaccinationReported information
   *@param theRequestDetails authentification access information
   * @param vr the vaccinationReported
   * @return the Immunization resource
   */
  public static Immunization getImmunization(RequestDetails theRequestDetails,
      VaccinationReported vr) {
    Immunization i = new Immunization();
    i.setId(vr.getVaccinationReportedExternalLink());
    i.setRecorded(vr.getReportedDate());
    i.setLotNumber(vr.getLotnumber());
    i.getOccurrenceDateTimeType().setValue(vr.getAdministeredDate());
    i.setDoseQuantity(new Quantity());
    i.getDoseQuantity().setValue(new BigDecimal(vr.getAdministeredAmount()));
    i.setExpirationDate(vr.getExpirationDate());
    if (!vr.getCompletionStatus().equals("")) {
      i.setStatus(Immunization.ImmunizationStatus.valueOf(vr.getCompletionStatus()));
    }

    i.addReasonCode().addCoding().setCode(vr.getRefusalReasonCode());
    i.getVaccineCode().addCoding().setCode(vr.getVaccineCvxCode());
    //if (pr != null){
    i.setPatient(new Reference(theRequestDetails.getFhirServerBase() + "/Patient/"
        + vr.getPatientReported().getPatientReportedExternalLink()));
    //}

    Location location = i.getLocationTarget();
    OrgLocation ol = vr.getOrgLocation();
    if (ol != null) {
      location.setId(ol.getOrgFacilityCode());
      location.setName(ol.getOrgFacilityName());

      Address address = location.getAddress();
      address.addLine(ol.getAddressLine1());
      address.addLine(ol.getAddressLine2());
      address.setCity(ol.getAddressCity());
      address.setState(ol.getAddressState());
      address.setPostalCode(ol.getAddressZip());
      address.setCountry(ol.getAddressCountry());
    }
    Extension links = new Extension("#links");
    Extension link;
    link = new Extension();
    link.setValue(
        new StringType(theRequestDetails.getFhirServerBase() + "/MedicationAdministration/"
            + vr.getVaccination().getVaccinationReported().getVaccinationReportedExternalLink()));
    links.addExtension(link);
    i.addExtension(links);
    return i;
  }

  /**
   * This methods is looking for matches based on the algorithm used in deduplication servlet
   * @param dataSession the Session
   * @param patientReported the patient
   * @param immunization the immunization resource
   * @return the vaccinationMaster found, null if none has been found
   */

  public static VaccinationMaster findMatch(Session dataSession, PatientReported patientReported, Immunization immunization) throws ParseException {
    Query query = dataSession.createQuery(
        "from VaccinationReported where patientReported = ?");
    query.setParameter(0, patientReported);
    @SuppressWarnings("unchecked")
    List<VaccinationReported> vaccinationReportedList = query.list();
    return findMatch(vaccinationReportedList, immunization);
  }

  /**
   * Compares the immunization with the patient's already reported vaccinations, by CVX code,
   * administration day and lot number (deterministic deduplication).
   * @return the vaccinationMaster of the first equal vaccination, null if none matches or the
   *     immunization has no administration date
   */
  public static VaccinationMaster findMatch(List<VaccinationReported> vaccinationReportedList,
      Immunization immunization) {
    Date administeredDay = null;
    if (immunization.hasOccurrenceDateTimeType()) {
      administeredDay = dayOf(immunization.getOccurrenceDateTimeType().getValue());
    }
    if (administeredDay == null || vaccinationReportedList == null) {
      return null;
    }
    ImmunizationSource incomingSource =
        immunization.getPrimarySource() ? ImmunizationSource.SOURCE : ImmunizationSource.HISTORICAL;

    org.immregistries.vaccination_deduplication.Immunization i1 =
        new org.immregistries.vaccination_deduplication.Immunization();
    i1.setCVX(cvxCodeOf(immunization.getVaccineCode()));
    i1.setDate(administeredDay);
    i1.setLotNumber(immunization.getLotNumber());
    i1.setSource(incomingSource);

    Deterministic comparer = new Deterministic();
    for (VaccinationReported vaccinationReported : vaccinationReportedList) {
      Date reportedDay = dayOf(vaccinationReported.getAdministeredDate());
      if (reportedDay == null) {
        continue;
      }
      org.immregistries.vaccination_deduplication.Immunization i2 =
          new org.immregistries.vaccination_deduplication.Immunization();
      i2.setCVX(vaccinationReported.getVaccineCvxCode());
      i2.setDate(reportedDay);
      i2.setLotNumber(vaccinationReported.getLotnumber());
      i2.setSource(sourceOf(vaccinationReported, incomingSource));
      if (ComparisonResult.EQUAL.equals(comparer.compare(i1, i2))) {
        return vaccinationReported.getVaccination();
      }
    }
    return null;
  }

  /**
   * HL7 RXA-9 information source of a stored vaccination ("00" new, "01" historical). Rows saved
   * from FHIR do not record it, so those fall back to the incoming immunization's source.
   */
  static ImmunizationSource sourceOf(VaccinationReported vaccinationReported,
      ImmunizationSource fallback) {
    String informationSource = vaccinationReported.getInformationSource();
    if ("00".equals(informationSource)) {
      return ImmunizationSource.SOURCE;
    }
    if (informationSource != null && informationSource.startsWith("01")) {
      return ImmunizationSource.HISTORICAL;
    }
    return fallback;
  }

}
