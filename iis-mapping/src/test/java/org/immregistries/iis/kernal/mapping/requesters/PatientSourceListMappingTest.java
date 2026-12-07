package org.immregistries.iis.kernal.mapping.requesters;

import ca.uhn.fhir.jpa.searchparam.SearchParameterMap;
import ca.uhn.fhir.rest.api.server.IBundleProvider;
import ca.uhn.fhir.rest.server.SimpleBundleProvider;
import org.hl7.fhir.instance.model.api.IAnyResource;
import org.hl7.fhir.r4.model.Patient;
import org.immregistries.iis.kernal.mapping.MappingService;
import org.immregistries.iis.kernal.model.BusinessIdentifier;
import org.immregistries.iis.kernal.model.IisMappedToFhirResource;
import org.immregistries.iis.kernal.model.IisPatient;
import org.immregistries.iis.kernal.model.ModelName;
import org.immregistries.iis.kernal.model.PatientMaster;
import org.immregistries.iis.kernal.model.PatientReported;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Date;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression: searchPatientMasterSourceList mapped source (non-golden)
 * Patients with localObjectMaster, which returns null for a non-golden
 * record, so every source patient was dropped from the UI patient list and
 * from the QBP store fallback.
 */
class PatientSourceListMappingTest {

	private final Map<IAnyResource, PatientReported> sourceRecords = new IdentityHashMap<>();
	private final List<IAnyResource> sourceSearchResults = new ArrayList<>();
	private final List<IAnyResource> goldenSearchResults = new ArrayList<>();
	private FhirSearchRequester requester;

	@BeforeEach
	void setUp() throws Exception {
		requester = new FhirSearchRequester() {
			@Override
			public IBundleProvider searchRegularRecord(String fhirType, SearchParameterMap searchParameterMap) {
				return new SimpleBundleProvider(new ArrayList<>(sourceSearchResults));
			}

			@Override
			public IBundleProvider searchGoldenRecord(String fhirType, SearchParameterMap searchParameterMap) {
				return new SimpleBundleProvider(new ArrayList<>(goldenSearchResults));
			}
		};
		// Behaves like PatientMapper: a source patient maps as reported only, a golden one as master only.
		MappingService mapping = new MappingService() {
			@Override
			public IisMappedToFhirResource localObjectReported(IAnyResource resource) {
				return sourceRecords.get(resource);
			}

			@Override
			public IisMappedToFhirResource localObjectMaster(IAnyResource resource) {
				return goldenRecords.get(resource);
			}
		};
		Field field = FhirSearchRequester.class.getDeclaredField("mappingService");
		field.setAccessible(true);
		field.set(requester, mapping);
	}

	private final Map<IAnyResource, PatientMaster> goldenRecords = new IdentityHashMap<>();

	@Test
	void sourcePatientsAreReturnedWhenNoGoldenRecordExists() {
		Patient source = new Patient();
		sourceRecords.put(source, reported("src-1", "MRN-1", "DOE", "JANE"));
		sourceSearchResults.add(source);

		List<PatientMaster> sources = requester.searchPatientMasterSourceList(new SearchParameterMap());

		assertEquals(1, sources.size());
		assertNotNull(sources.get(0));
		assertEquals("src-1", sources.get(0).getPatientId());
		assertEquals("MRN-1", sources.get(0).getMainBusinessIdentifier().getValue());
		assertEquals("DOE", sources.get(0).getNameLast());
		assertEquals("JANE", sources.get(0).getNameFirst());
	}

	@Test
	void preferGoldenKeepsSourcePatientsThatHaveNoGolden() {
		Patient golden = new Patient();
		PatientMaster goldenMaster = new PatientMaster();
		goldenMaster.setPatientId("gold-1");
		BusinessIdentifier goldenMrn = mrn("MRN-GOLD");
		goldenMaster.addBusinessIdentifier(goldenMrn);
		goldenRecords.put(golden, goldenMaster);
		goldenSearchResults.add(golden);

		Patient linkedSource = new Patient();
		sourceRecords.put(linkedSource, reported("src-gold", "MRN-GOLD", "ROE", "RICHARD"));
		Patient unlinkedSource = new Patient();
		sourceRecords.put(unlinkedSource, reported("src-2", "MRN-2", "DOE", "JOHN"));
		sourceSearchResults.add(linkedSource);
		sourceSearchResults.add(unlinkedSource);

		List<PatientMaster> merged = requester.searchPatientMasterPreferGolden(new SearchParameterMap());

		assertEquals(2, merged.size());
		assertEquals("gold-1", merged.get(0).getPatientId());
		assertEquals("src-2", merged.get(1).getPatientId());
	}

	@Test
	void qbpStoreFallbackFindsAJustStoredSourcePatient() {
		Patient source = new Patient();
		sourceRecords.put(source, reported("src-3", "MRN-3", "POE", "EDGAR"));
		sourceSearchResults.add(source);

		IisPatient query = new IisPatient();
		query.addBusinessIdentifier(mrn("MRN-3"));

		PatientMaster match = requester.findSinglePatientPreferGolden(query, null, new ArrayList<>());

		assertNotNull(match);
		assertEquals("src-3", match.getPatientId());
	}

	@Test
	void asMasterCopiesEveryPatientField() {
		PatientReported reported = reported("src-4", "MRN-4", "LOE", "LOIS");
		reported.setSex("F");
		reported.setMotherMaidenName("SMITH");
		reported.setEmail("lois@example.org");
		reported.setEthnicity("N");
		Date reportedDate = new Date(1_700_000_000_000L);
		reported.setReportedDate(reportedDate);
		reported.addRace("2106-3");

		PatientMaster master = PatientMatchSelector.asMaster(reported);

		assertNotNull(master);
		assertEquals("src-4", master.getPatientId());
		assertEquals("MRN-4", master.getMainBusinessIdentifier().getValue());
		assertEquals("LOE", master.getNameLast());
		assertEquals("LOIS", master.getNameFirst());
		assertEquals("F", master.getSex());
		assertEquals("SMITH", master.getMotherMaidenName());
		assertEquals("lois@example.org", master.getEmail());
		assertEquals("N", master.getEthnicity());
		assertEquals(reportedDate, master.getReportedDate());
		assertEquals(List.of("2106-3"), master.getRaces());
		assertTrue(master.getBusinessIdentifiers() != reported.getBusinessIdentifiers());
	}

	private static BusinessIdentifier mrn(String value) {
		BusinessIdentifier mrn = new BusinessIdentifier();
		mrn.setType(BusinessIdentifier.MRN_TYPE_VALUE);
		mrn.setValue(value);
		return mrn;
	}

	private static PatientReported reported(String id, String mrnValue, String last, String first) {
		PatientReported reported = new PatientReported();
		reported.setPatientId(id);
		reported.addBusinessIdentifier(mrn(mrnValue));
		reported.addPatientName(new ModelName(last, first, "", "L"));
		return reported;
	}
}
