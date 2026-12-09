package org.immregistries.iis.kernal.mapping.requesters;

import ca.uhn.fhir.jpa.searchparam.SearchParameterMap;
import ca.uhn.fhir.rest.api.server.IBundleProvider;
import ca.uhn.fhir.rest.server.SimpleBundleProvider;
import org.hl7.fhir.instance.model.api.IAnyResource;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.immregistries.iis.kernal.mapping.MappingService;
import org.immregistries.iis.kernal.model.IisMappedToFhirResource;
import org.immregistries.iis.kernal.model.PatientReported;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression: searchPatientReportedList cast each search result to the R4
 * Patient class before mapping it, so on a server running FHIR R5 every
 * result failed with a ClassCastException.
 */
class PatientReportedListFhirVersionTest {

	private final List<IBaseResource> searchResults = new ArrayList<>();
	private final Map<IAnyResource, PatientReported> reportedByResource = new IdentityHashMap<>();
	private final List<IAnyResource> mappedResources = new ArrayList<>();
	private FhirSearchRequester requester;

	@BeforeEach
	void setUp() throws Exception {
		requester = new FhirSearchRequester() {
			@Override
			public IBundleProvider searchRegularRecord(String fhirType, SearchParameterMap searchParameterMap) {
				return new SimpleBundleProvider(new ArrayList<>(searchResults));
			}
		};
		MappingService mapping = new MappingService() {
			@Override
			public IisMappedToFhirResource localObjectReportedWithMaster(IAnyResource resource) {
				mappedResources.add(resource);
				return reportedByResource.get(resource);
			}
		};
		Field field = FhirSearchRequester.class.getDeclaredField("mappingService");
		field.setAccessible(true);
		field.set(requester, mapping);
	}

	@Test
	void r4PatientsAreMapped() {
		assertSourcePatientsAreMapped(new org.hl7.fhir.r4.model.Patient(), new org.hl7.fhir.r4.model.Patient());
	}

	@Test
	void r5PatientsAreMapped() {
		assertSourcePatientsAreMapped(new org.hl7.fhir.r5.model.Patient(), new org.hl7.fhir.r5.model.Patient());
	}

	@Test
	void emptySearchReturnsEmptyList() {
		List<PatientReported> result = requester.searchPatientReportedList(new SearchParameterMap());

		assertTrue(result.isEmpty());
		assertTrue(mappedResources.isEmpty());
	}

	private void assertSourcePatientsAreMapped(IAnyResource first, IAnyResource second) {
		PatientReported firstReported = reported("src-1");
		PatientReported secondReported = reported("src-2");
		reportedByResource.put(first, firstReported);
		reportedByResource.put(second, secondReported);
		searchResults.add(first);
		searchResults.add(second);

		List<PatientReported> result = requester.searchPatientReportedList(new SearchParameterMap());

		assertEquals(2, result.size());
		assertSame(firstReported, result.get(0));
		assertSame(secondReported, result.get(1));
		assertEquals(2, mappedResources.size());
		assertSame(first, mappedResources.get(0));
		assertSame(second, mappedResources.get(1));
	}

	private static PatientReported reported(String id) {
		PatientReported reported = new PatientReported();
		reported.setPatientId(id);
		return reported;
	}
}
