package org.immregistries.iis.kernal.logic.hl7v2.handling;

import ca.uhn.fhir.jpa.searchparam.SearchParameterMap;
import ca.uhn.fhir.rest.param.ReferenceParam;
import org.immregistries.iis.kernal.enums.ProcessingFlavor;
import org.immregistries.iis.kernal.logic.hl7v2.ack.IisReportableUtilService;
import org.immregistries.iis.kernal.logic.hl7v2.ack.V2DateParseService;
import org.immregistries.iis.kernal.logic.validation.ImmunizationValidator;
import org.immregistries.iis.kernal.logic.validation.ObservationValidator;
import org.immregistries.iis.kernal.mapping.V2SimpleDateFormatGenerator;
import org.immregistries.iis.kernal.mapping.requesters.FhirSaveRequester;
import org.immregistries.iis.kernal.mapping.requesters.FhirSearchRequester;
import org.immregistries.iis.kernal.model.ObservationMaster;
import org.immregistries.iis.kernal.model.ObservationReported;
import org.immregistries.iis.kernal.model.PatientReported;
import org.immregistries.iis.kernal.model.VaccinationReported;
import org.immregistries.iis.kernal.model.ack.IisReportable;
import org.immregistries.iis.kernal.persisted.entities.Tenant;
import org.immregistries.smm.tester.manager.HL7Reader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * VXU with CVX 998 ("no vaccination administered") RXA segments carrying contraindication, immunity and adverse
 * event observations: every observation must be stored, none of them as an administered vaccine, and a repeated
 * message must update them instead of overwriting a different one or duplicating them.
 * The FHIR store is replaced by an in-memory one that, like the real one, updates by id and creates when there is none.
 */
class NonVaccineObservationVxuTest {
	private static final String CONTRAINDICATION = "30945-0^Vaccination contraindication/precaution^LN";
	private static final String IMMUNITY = "59784-9^Disease with presumed immunity^LN";
	private static final String ADVERSE_EVENT = "31044-1^Reaction^LN";

	private V2IncomingMessageHandler handler;
	private FhirSaveRequester saveRequester;
	private FhirSearchRequester searchRequester;
	private final List<ObservationReported> store = new ArrayList<>();
	private final List<VaccinationReported> vaccinationsSaved = new ArrayList<>();
	private int nextObservationId = 1;
	private int nextVaccinationId = 1;
	private PatientReported patient;
	private final List<IisReportable> reportables = new ArrayList<>();

	@BeforeEach
	void setUp() throws Exception {
		handler = new V2IncomingMessageHandler();
		saveRequester = mock(FhirSaveRequester.class);
		searchRequester = mock(FhirSearchRequester.class);
		IisReportableUtilService reportableUtil = new IisReportableUtilService();
		V2DateParseService dateParse = new V2DateParseService();
		set(dateParse, "iisReportableUtilService", reportableUtil);
		set(dateParse, "v2SimpleDateFormatGenerator", new V2SimpleDateFormatGenerator());
		set(handler, "fhirSaveRequester", saveRequester);
		set(handler, "fhirSearchRequester", searchRequester);
		set(handler, "v2DateParseService", dateParse);
		set(handler, "iisReportableUtilService", reportableUtil);
		set(handler, "observationValidator", mock(ObservationValidator.class));
		set(handler, "immunizationValidator", mock(ImmunizationValidator.class));

		when(saveRequester.saveObservationReported(any(ObservationReported.class))).thenAnswer(invocation -> {
			ObservationReported observation = invocation.getArgument(0);
			if (observation.getObservationId() == null || observation.getObservationId().isEmpty()) {
				observation.setObservationId("obs-" + nextObservationId++);
				store.add(copy(observation));
			} else {
				boolean replaced = false;
				for (int i = 0; i < store.size(); i++) {
					if (store.get(i).getObservationId().equals(observation.getObservationId())) {
						store.set(i, copy(observation));
						replaced = true;
					}
				}
				if (!replaced) {
					store.add(copy(observation));
				}
			}
			return observation;
		});
		when(searchRequester.searchObservationReportedList(any(SearchParameterMap.class))).thenAnswer(invocation ->
			search(invocation.getArgument(0)));
		// the first stored observation of the searched scope, as the store returns for a single-result search
		when(searchRequester.searchObservationReported(any(SearchParameterMap.class))).thenAnswer(invocation -> {
			List<ObservationReported> found = search(invocation.getArgument(0));
			return found.isEmpty() ? null : found.get(0);
		});
		when(saveRequester.saveVaccinationReported(any(VaccinationReported.class), any())).thenAnswer(invocation -> {
			VaccinationReported vaccination = invocation.getArgument(0);
			vaccination.setVaccinationId("vac-" + nextVaccinationId++);
			vaccinationsSaved.add(vaccination);
			return vaccination;
		});

		patient = new PatientReported();
		patient.setPatientId("pat-1");
		patient.setBirthDate(new SimpleDateFormat("yyyyMMdd").parse("20200101"));
	}

	@Test
	void everyCvx998ObservationIsStoredAtPatientLevelAndNoneAsAVaccination() throws Exception {
		process(vxu(
			noVaccine("20260105", obx(1, CONTRAINDICATION, 1, "91930004^Allergy to eggs^SCT", "20260105")),
			noVaccine("20260106", obx(1, IMMUNITY, 1, "38907003^Varicella infection^SCT", "20260106")),
			noVaccine("20260107", obx(1, ADVERSE_EVENT, 1, "39579001^Anaphylaxis^SCT", "20260107"))));

		assertTrue(reportables.isEmpty(), reportables.toString());
		assertEquals(3, store.size());
		assertEquals(List.of("30945-0", "59784-9", "31044-1"), store.stream().map(ObservationMaster::getIdentifierCode).collect(Collectors.toList()));
		assertEquals(List.of("91930004", "38907003", "39579001"), store.stream().map(ObservationMaster::getValueCode).collect(Collectors.toList()));
		assertEquals(3, store.stream().map(ObservationMaster::getObservationId).distinct().count());
		for (ObservationReported stored : store) {
			assertEquals("pat-1", stored.getPatientReportedId());
			assertTrue(stored.getVaccinationReportedId() == null || stored.getVaccinationReportedId().isEmpty());
		}
		verify(saveRequester, never()).saveVaccinationReported(any(), any());
	}

	@Test
	void twoContraindicationsWithTheSameCodeAndDifferentValuesAreBothKept() throws Exception {
		process(vxu(
			noVaccine("20260105", obx(1, CONTRAINDICATION, 1, "91930004^Allergy to eggs^SCT", "20260105")),
			noVaccine("20260106", obx(1, CONTRAINDICATION, 1, "39579001^Anaphylaxis^SCT", "20260106"))));

		assertEquals(2, store.size());
		assertEquals(List.of("91930004", "39579001"), store.stream().map(ObservationMaster::getValueCode).collect(Collectors.toList()));
	}

	@Test
	void sendingTheSameMessageAgainUpdatesTheStoredObservationsInsteadOfDuplicatingThem() throws Exception {
		String message = vxu(
			noVaccine("20260105", obx(1, CONTRAINDICATION, 1, "91930004^Allergy to eggs^SCT", "20260105")),
			noVaccine("20260106", obx(1, IMMUNITY, 1, "38907003^Varicella infection^SCT", "20260106")));
		process(message);
		List<String> idsAfterFirst = store.stream().map(ObservationMaster::getObservationId).collect(Collectors.toList());
		process(message);

		assertEquals(2, store.size());
		assertEquals(idsAfterFirst, store.stream().map(ObservationMaster::getObservationId).collect(Collectors.toList()));
	}

	@Test
	void aRepeatedObservationWithANewDateIsUpdatedInPlace() throws Exception {
		process(vxu(noVaccine("20260105", obx(1, CONTRAINDICATION, 1, "91930004^Allergy to eggs^SCT", "20260105"))));
		process(vxu(noVaccine("20260210", obx(1, CONTRAINDICATION, 1, "91930004^Allergy to eggs^SCT", "20260210"))));

		assertEquals(1, store.size());
		assertEquals("20260210", new SimpleDateFormat("yyyyMMdd").format(store.get(0).getObservationDate()));
	}

	@Test
	void obxSegmentsSharingASubIdAreComponentsOfOneObservationAndAreNotDuplicatedWhenResent() throws Exception {
		String message = vxu(noVaccine("20260105",
			obx(1, ADVERSE_EVENT, 1, "39579001^Anaphylaxis^SCT", "20260105"),
			obx(2, "30948-4^Vaccination adverse event outcome^LN", 1, "LA6091-0^Recovered^LN", "20260105")));
		process(message);
		process(message);

		assertEquals(1, store.size());
		assertEquals(1, store.get(0).getComponents().size());
		assertEquals("30948-4", store.get(0).getComponents().get(0).getIdentifierCode());
	}

	@Test
	void anObservationWithNoSubIdIsStoredOnItsOwnInsteadOfBeingDropped() throws Exception {
		process(vxu(noVaccine("20260105",
			obx(1, CONTRAINDICATION, null, "91930004^Allergy to eggs^SCT", "20260105"),
			obx(2, IMMUNITY, null, "38907003^Varicella infection^SCT", "20260105"))));

		assertEquals(2, store.size());
		assertEquals(0, store.get(0).getComponents().size());
	}

	@Test
	void aVaccinationsOwnObservationsDoNotOverwriteAPatientLevelContraindicationReportedBeforeIt() throws Exception {
		process(vxu(
			noVaccine("20260105", obx(1, CONTRAINDICATION, 1, "91930004^Allergy to eggs^SCT", "20260105")),
			vaccination("ORD1", "08", "20260110",
				obx(1, "64994-7^vaccine fund pgm elig cat^LN", 1, "V02^VFC eligible Medicaid^HL70064", "20260110"))));

		assertTrue(reportables.isEmpty(), reportables.toString());
		assertEquals(1, vaccinationsSaved.size());
		assertEquals(2, store.size());
		ObservationReported contraindication = byCode("30945-0");
		assertEquals("91930004", contraindication.getValueCode());
		assertTrue(contraindication.getVaccinationReportedId() == null || contraindication.getVaccinationReportedId().isEmpty());
		ObservationReported funding = byCode("64994-7");
		assertEquals("V02", funding.getValueCode());
		assertEquals("vac-1", funding.getVaccinationReportedId());
	}

	@Test
	void aContraindicationReportedAfterAVaccinationDoesNotOverwriteTheVaccinationsObservation() throws Exception {
		process(vxu(
			vaccination("ORD1", "08", "20260110",
				obx(1, "64994-7^vaccine fund pgm elig cat^LN", 1, "V02^VFC eligible Medicaid^HL70064", "20260110")),
			noVaccine("20260111", obx(1, CONTRAINDICATION, 1, "91930004^Allergy to eggs^SCT", "20260111"))));

		assertEquals(2, store.size());
		assertEquals("vac-1", byCode("64994-7").getVaccinationReportedId());
		assertTrue(byCode("30945-0").getVaccinationReportedId() == null || byCode("30945-0").getVaccinationReportedId().isEmpty());
	}

	@Test
	void resendingAVaccinationWithItsObservationUpdatesTheSameObservation() throws Exception {
		String message = vxu(vaccination("ORD1", "08", "20260110",
			obx(1, "64994-7^vaccine fund pgm elig cat^LN", 1, "V02^VFC eligible Medicaid^HL70064", "20260110")));
		process(message);
		// the store keeps the vaccination id for a vaccination updated by filler identifier
		nextVaccinationId = 1;
		process(message);

		assertEquals(1, store.size());
	}

	// ---- helpers ----

	private void process(String message) throws Exception {
		HL7Reader reader = new HL7Reader(message);
		Set<ProcessingFlavor> flavors = EnumSet.noneOf(ProcessingFlavor.class);
		Tenant tenant = new Tenant();
		tenant.setOrganizationName("TEST");
		handler.processVaccinations(reader, tenant, reportables, patient, flavors, true);
	}

	private ObservationReported byCode(String code) {
		return store.stream().filter(o -> code.equals(o.getIdentifierCode())).findFirst().orElseThrow();
	}

	private static String vxu(String... orderGroups) {
		StringBuilder sb = new StringBuilder();
		sb.append("MSH|^~\\&|SENDER|FAC|IIS|IIS|20260107||VXU^V04^VXU_V04|MSG1|P|2.5.1|||ER|AL|||||Z22^CDCPHINVS\r");
		sb.append("PID|1||pat-1^^^MR^MR||Test^Patient||20200101|F\r");
		for (String group : orderGroups) {
			sb.append(group);
		}
		return sb.toString();
	}

	private static String noVaccine(String date, String... obxSegments) {
		StringBuilder sb = new StringBuilder();
		sb.append("ORC|RE||9999^AL-IIS\r");
		sb.append("RXA|0|1|").append(date).append("|").append(date).append("|998^No vaccine administered^CVX|999||||||||||||||NA\r");
		for (String obx : obxSegments) {
			sb.append(obx);
		}
		return sb.toString();
	}

	private static String vaccination(String order, String cvx, String date, String... obxSegments) {
		StringBuilder sb = new StringBuilder();
		sb.append("ORC|RE||").append(order).append("^AL-IIS\r");
		sb.append("RXA|0|1|").append(date).append("|").append(date).append("|").append(cvx)
			.append("^HepB^CVX|0.5|mL^milliliters^UCUM||00^New immunization record^NIP001||^^^FAC1||||LOT1|20270101|PMC^Pfizer^MVX|||CP|A\r");
		sb.append("RXR|C28161^Intramuscular^NCIT|LA^Left Arm^HL70163\r");
		for (String obx : obxSegments) {
			sb.append(obx);
		}
		return sb.toString();
	}

	private static String obx(int setId, String code, Integer subId, String value, String date) {
		return "OBX|" + setId + "|CE|" + code + "|" + (subId == null ? "" : subId) + "|" + value + "||||||F|||" + date + "\r";
	}

	private List<ObservationReported> search(SearchParameterMap map) {
		ReferenceParam partOf = (ReferenceParam) map.get("part-of").get(0).get(0);
		ReferenceParam subject = (ReferenceParam) map.get("subject").get(0).get(0);
		boolean patientLevel = Boolean.TRUE.equals(partOf.getMissing());
		List<ObservationReported> result = new ArrayList<>();
		for (ObservationReported stored : store) {
			if (!idOf(subject).equals(stored.getPatientReportedId())) {
				continue;
			}
			boolean storedPatientLevel = stored.getVaccinationReportedId() == null || stored.getVaccinationReportedId().isEmpty();
			if (patientLevel ? storedPatientLevel : idOf(partOf).equals(stored.getVaccinationReportedId())) {
				result.add(copy(stored));
			}
		}
		return result;
	}

	private static String idOf(ReferenceParam param) {
		String value = param.getValue();
		return value.contains("/") ? value.substring(value.lastIndexOf('/') + 1) : value;
	}

	private static ObservationReported copy(ObservationReported source) {
		ObservationReported copy = new ObservationReported();
		copy.setObservationId(source.getObservationId());
		copy.setPatientReportedId(source.getPatientReportedId());
		copy.setVaccinationReportedId(source.getVaccinationReportedId());
		copy.setIdentifierCode(source.getIdentifierCode());
		copy.setValueCode(source.getValueCode());
		copy.setObservationDate(source.getObservationDate());
		copy.setReportedDate(source.getReportedDate());
		copy.setComponents(new ArrayList<>(source.getComponents()));
		return copy;
	}

	private static void set(Object target, String field, Object value) throws Exception {
		Class<?> type = target.getClass();
		while (type != null) {
			try {
				Field f = type.getDeclaredField(field);
				f.setAccessible(true);
				f.set(target, value);
				return;
			} catch (NoSuchFieldException e) {
				type = type.getSuperclass();
			}
		}
		throw new NoSuchFieldException(field);
	}
}
