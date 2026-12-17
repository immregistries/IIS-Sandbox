package org.immregistries.iis.kernal.logic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import org.hibernate.Session;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Enumerations.AdministrativeGender;
import org.hl7.fhir.r4.model.Immunization;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.Quantity;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.StringType;
import org.immregistries.iis.kernal.fhir.OrgAccessGenerator;
import org.immregistries.iis.kernal.model.OrgLocation;
import org.immregistries.iis.kernal.model.PatientReported;
import org.immregistries.iis.kernal.model.VaccinationMaster;
import org.immregistries.iis.kernal.model.VaccinationReported;
import org.hl7.fhir.r4.model.Location;
import org.junit.Test;

public class ImmunizationHandlerFindMatchTest {

  private static Date at(int year, int month, int day, int hour, int minute) {
    Calendar c = Calendar.getInstance();
    c.clear();
    c.set(year, month - 1, day, hour, minute);
    return c.getTime();
  }

  private static Immunization immunization(String cvx, Date occurrence, String lot) {
    Immunization i = new Immunization();
    i.getVaccineCode().addCoding().setSystem("http://hl7.org/fhir/sid/cvx").setCode(cvx);
    if (occurrence != null) {
      i.getOccurrenceDateTimeType().setValue(occurrence);
    }
    i.setLotNumber(lot);
    i.setPrimarySource(true);
    return i;
  }

  private static VaccinationReported stored(String cvx, Date administered, String lot,
      VaccinationMaster master) {
    VaccinationReported vr = new VaccinationReported();
    vr.setVaccineCvxCode(cvx);
    vr.setAdministeredDate(administered);
    vr.setLotnumber(lot);
    vr.setVaccination(master);
    return vr;
  }

  @Test
  public void cvxCodeOfPrefersTheCvxCodingOverOtherCodings() {
    CodeableConcept concept = new CodeableConcept();
    concept.addCoding().setSystem("http://hl7.org/fhir/sid/ndc").setCode("49281-0215-10");
    concept.addCoding().setSystem("http://hl7.org/fhir/sid/cvx").setCode("115");
    assertEquals("115", ImmunizationHandler.cvxCodeOf(concept));

    CodeableConcept oid = new CodeableConcept();
    oid.addCoding().setSystem("urn:oid:2.16.840.1.113883.12.292").setCode(" 208 ");
    assertEquals("208", ImmunizationHandler.cvxCodeOf(oid));
  }

  @Test
  public void cvxCodeOfFallsBackToFirstCodedValue() {
    CodeableConcept concept = new CodeableConcept();
    concept.addCoding().setDisplay("no code");
    concept.addCoding().setCode("03");
    concept.addCoding().setCode("94");
    assertEquals("03", ImmunizationHandler.cvxCodeOf(concept));
    assertEquals("", ImmunizationHandler.cvxCodeOf(new CodeableConcept().setText("Tdap")));
    assertEquals("", ImmunizationHandler.cvxCodeOf(null));
  }

  @Test
  public void matchesSameCvxLotAndDayIgnoringTimeOfDay() {
    VaccinationMaster master = new VaccinationMaster();
    List<VaccinationReported> existing = Arrays.asList(
        stored("03", at(2026, 3, 1, 0, 0), "LOT9", new VaccinationMaster()),
        stored("115", at(2026, 3, 2, 0, 0), "LOT1", master));
    Immunization incoming = immunization("115", at(2026, 3, 2, 14, 35), "LOT1");
    assertSame(master, ImmunizationHandler.findMatch(existing, incoming));
  }

  @Test
  public void differentDayDoesNotMatch() {
    List<VaccinationReported> existing = Collections.singletonList(
        stored("115", at(2026, 3, 2, 0, 0), "LOT1", new VaccinationMaster()));
    assertNull(ImmunizationHandler.findMatch(existing,
        immunization("115", at(2026, 3, 3, 9, 0), "LOT1")));
  }

  @Test
  public void differentCvxAndLotDoesNotMatch() {
    List<VaccinationReported> existing = Collections.singletonList(
        stored("115", at(2026, 3, 2, 0, 0), "LOT1", new VaccinationMaster()));
    assertNull(ImmunizationHandler.findMatch(existing,
        immunization("03", at(2026, 3, 2, 0, 0), "OTHER")));
  }

  @Test
  public void missingDatesDoNotThrow() {
    List<VaccinationReported> existing = new ArrayList<>();
    existing.add(stored("115", null, "LOT1", new VaccinationMaster()));
    assertNull(ImmunizationHandler.findMatch(existing,
        immunization("115", at(2026, 3, 2, 0, 0), "LOT1")));
    existing.add(stored("115", at(2026, 3, 2, 0, 0), "LOT1", new VaccinationMaster()));
    assertNull(ImmunizationHandler.findMatch(existing, immunization("115", null, "LOT1")));
    Immunization stringOccurrence = immunization("115", null, "LOT1");
    stringOccurrence.setOccurrence(new StringType("spring 2026"));
    assertNull(ImmunizationHandler.findMatch(existing, stringOccurrence));
  }

  @Test
  public void storedHl7InformationSourceIsUsed() {
    VaccinationReported historical = stored("115", at(2026, 3, 2, 0, 0), "LOT1", null);
    historical.setInformationSource("01");
    assertEquals(org.immregistries.vaccination_deduplication.reference.ImmunizationSource.HISTORICAL,
        ImmunizationHandler.sourceOf(historical,
            org.immregistries.vaccination_deduplication.reference.ImmunizationSource.SOURCE));
    VaccinationReported unknown = stored("115", at(2026, 3, 2, 0, 0), "LOT1", null);
    assertEquals(org.immregistries.vaccination_deduplication.reference.ImmunizationSource.SOURCE,
        ImmunizationHandler.sourceOf(unknown,
            org.immregistries.vaccination_deduplication.reference.ImmunizationSource.SOURCE));
  }

  @Test
  public void vaccinationReportedStoresTheCvxCodingNotTheFirstCoding() {
    Immunization i = new Immunization();
    i.setId("imm-1");
    i.addIdentifier().setValue("imm-1");
    i.getOccurrenceDateTimeType().setValue(new Date());
    i.setDoseQuantity(new Quantity().setValue(new BigDecimal("0.5")));
    i.getVaccineCode().addCoding().setSystem("http://hl7.org/fhir/sid/ndc").setCode("49281-0215-10");
    i.getVaccineCode().addCoding().setSystem("http://hl7.org/fhir/sid/cvx").setCode("115");
    VaccinationReported vr = new VaccinationReported();
    ImmunizationHandler.vaccinationReportedFromFhirImmunization(vr, i);
    assertEquals("115", vr.getVaccineCvxCode());
    VaccinationMaster vm = new VaccinationMaster();
    ImmunizationHandler.vaccinationMasterFromFhirImmunization(vm, i);
    assertEquals("115", vm.getVaccineCvxCode());
  }

  @Test
  public void orgLocationKeepsFirstAddressLineAndToleratesNone() {
    Immunization i = new Immunization();
    Location location = new Location();
    location.setId("FAC1");
    location.getAddress().addLine("12 Main St").addLine("Suite 4").setCity("Madison");
    i.getLocationTarget().setId("FAC1");
    i.setLocationTarget(location);
    OrgLocation orgLocation = new OrgLocation();
    ImmunizationHandler.orgLocationFromFhirImmunization(orgLocation, i);
    assertEquals("12 Main St", orgLocation.getAddressLine1());
    assertEquals("Suite 4", orgLocation.getAddressLine2());
    assertEquals("Madison", orgLocation.getAddressCity());

    Immunization noLines = new Immunization();
    noLines.setLocationTarget(new Location());
    ImmunizationHandler.orgLocationFromFhirImmunization(new OrgLocation(), noLines);
  }

  /** Session overload against the in-memory H2 schema from src/test/resources. */
  @Test
  public void findsStoredVaccinationThroughTheSession() throws Exception {
    OrgAccessGenerator.authentification();
    Session dataSession = OrgAccessGenerator.getDataSession();

    Patient patient = new Patient();
    patient.addIdentifier().setValue("findmatch-patient-1");
    patient.addName().setFamily("Match").addGiven("Finder");
    patient.setBirthDate(at(2020, 1, 1, 0, 0));
    patient.setGender(AdministrativeGender.FEMALE);
    patient.addAddress().addLine("1 Test Rd");

    Immunization first = immunization("115", at(2026, 3, 2, 8, 0), "LOTH2");
    first.setId("findmatch-imm-1");
    first.addIdentifier().setValue("findmatch-imm-1");
    first.setRecorded(new Date());
    first.setDoseQuantity(new Quantity().setValue(new BigDecimal("0.5")));
    first.setPatient(new Reference("Patient/findmatch-patient-1"));

    FHIRHandler fhirHandler = new FHIRHandler(dataSession);
    PatientReported patientReported =
        fhirHandler.FIHR_EventPatientReported(OrgAccessGenerator.getOrgAccess(), patient, first);
    VaccinationReported saved = fhirHandler.FHIR_EventVaccinationReported(
        OrgAccessGenerator.getOrgAccess(), patient, patientReported, first);
    assertNotNull(saved);

    Immunization resent = immunization("115", at(2026, 3, 2, 17, 45), "LOTH2");
    VaccinationMaster match = ImmunizationHandler.findMatch(dataSession, patientReported, resent);
    assertNotNull(match);
    assertEquals(saved.getVaccination().getVaccinationId(), match.getVaccinationId());

    assertNull(ImmunizationHandler.findMatch(dataSession, patientReported,
        immunization("115", at(2026, 4, 2, 8, 0), "LOTH2")));
  }
}
