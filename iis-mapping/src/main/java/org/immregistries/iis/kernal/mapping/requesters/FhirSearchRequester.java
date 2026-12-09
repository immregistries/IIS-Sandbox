package org.immregistries.iis.kernal.mapping.requesters;

import ca.uhn.fhir.jpa.api.dao.DaoRegistry;
import ca.uhn.fhir.jpa.searchparam.SearchParameterMap;
import ca.uhn.fhir.rest.api.server.IBundleProvider;
import ca.uhn.fhir.rest.param.DateParam;
import ca.uhn.fhir.rest.param.ParamPrefixEnum;
import ca.uhn.fhir.rest.param.StringParam;
import ca.uhn.fhir.rest.param.TokenParam;
import ca.uhn.fhir.rest.param.TokenParamModifier;
import org.apache.commons.lang3.StringUtils;
import org.hl7.fhir.instance.model.api.IAnyResource;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.immregistries.iis.kernal.mapping.MappingService;
import org.immregistries.iis.kernal.mapping.mappers.resources.*;
import org.immregistries.iis.kernal.model.*;
import org.immregistries.iis.kernal.security.RequestTenantUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

import static org.immregistries.iis.kernal.GlobalConstants.TAG_SEARCH_PARAM;

@Service
public class FhirSearchRequester {

	@Autowired
	private DaoRegistry daoRegistry;
	@Autowired
	private MappingService mappingService;
	@Autowired
	private PatientMapper patientMapper;
	@Autowired
	private RequestTenantUtil requestTenantUtil;
	@Autowired
	private IFhirReadRequester fhirReadRequester;

	public IisMappedToFhirResource searchMappedObjectMaster(String resourceType, SearchParameterMap searchParameterMap) {
		IisMappedToFhirResource mappedObject = null;
		IBundleProvider bundleProvider = searchGoldenRecord(resourceType, searchParameterMap);
		if (!bundleProvider.isEmpty()) {
			mappedObject = mappingService.localObject((IAnyResource) bundleProvider.getResources(0, 1).get(0));
		}
		return mappedObject;
	}

	public IisMappedToFhirResource searchMappedObjectReportedWithMaster(String resourceType,
																							  SearchParameterMap searchParameterMap) {
		IisMappedToFhirResource mappedObject = null;
		IBundleProvider bundleProvider = searchRegularRecord(resourceType, searchParameterMap);
		if (!bundleProvider.isEmpty()) {
			mappedObject = mappingService.localObjectReportedWithMaster((IAnyResource) bundleProvider.getResources(0, 1).get(0));
		}
		return mappedObject;
	}

	public List<IisMappedToFhirResource> searchMappedObjectReportedList(String resourceType,
																							  SearchParameterMap searchParameterMap) {
		IBundleProvider bundleProvider = searchRegularRecord(resourceType, searchParameterMap);
		return bundleProvider.getAllResources().stream().map(IAnyResource.class::cast).map(mappingService::localObjectReportedWithMaster)
			.collect(Collectors.toList());
	}

	public List<VaccinationMaster> searchVaccinationMasterGoldenList(SearchParameterMap searchParameterMap) {
		List<VaccinationMaster> vaccinationMasterList = new ArrayList<VaccinationMaster>();
		IBundleProvider bundleProvider = searchGoldenRecord(ImmunizationMapper.IMMUNIZATION_FHIR_TYPE_NAME, searchParameterMap);
		if (!bundleProvider.isEmpty()) {
			for (IBaseResource resource : bundleProvider.getAllResources()) {
				VaccinationMaster master = (VaccinationMaster) mappingService.localObjectMaster((IAnyResource) resource);
				if (master != null) {
					vaccinationMasterList.add(master);
				}
			}
		}
		return vaccinationMasterList;
	}

	/**
	 * Search source (non-golden) Immunization records and map them as
	 * VaccinationMaster so they can be returned when MDM has not created a
	 * golden immunization yet.
	 */
	public List<VaccinationMaster> searchVaccinationMasterSourceList(SearchParameterMap searchParameterMap) {
		List<VaccinationMaster> vaccinationMasterList = new ArrayList<>();
		IBundleProvider bundleProvider = searchRegularRecord(ImmunizationMapper.IMMUNIZATION_FHIR_TYPE_NAME, searchParameterMap);
		if (!bundleProvider.isEmpty()) {
			for (IBaseResource resource : bundleProvider.getAllResources()) {
				VaccinationReported reported = (VaccinationReported) mappingService.localObjectReported((IAnyResource) resource);
				if (reported != null) {
					vaccinationMasterList.add(VaccinationMatchSelector.asMaster(reported));
				}
			}
		}
		return vaccinationMasterList;
	}

	/**
	 * Prefer golden immunizations, then include source immunizations that
	 * are not already represented by a golden for the same shot.
	 */
	public List<VaccinationMaster> searchVaccinationMasterPreferGolden(SearchParameterMap searchParameterMap) {
		return VaccinationMatchSelector.mergePreferGolden(
			searchVaccinationMasterGoldenList(searchParameterMap),
			searchVaccinationMasterSourceList(searchParameterMap));
	}

	public List<VaccinationReported> searchVaccinationReportedList(SearchParameterMap searchParameterMap) {
		List<VaccinationReported> vaccinationReportedList = new ArrayList<VaccinationReported>();
		IBundleProvider bundleProvider = searchRegularRecord(ImmunizationMapper.IMMUNIZATION_FHIR_TYPE_NAME, searchParameterMap);
		for (IBaseResource resource : bundleProvider.getAllResources()) {
			vaccinationReportedList
				.add((VaccinationReported) mappingService.localObjectReportedWithMaster((IAnyResource) resource));
		}
		return vaccinationReportedList;
	}

	public VaccinationReported searchVaccinationReported(SearchParameterMap searchParameterMap) {
		return (VaccinationReported) searchMappedObjectReportedWithMaster(ImmunizationMapper.IMMUNIZATION_FHIR_TYPE_NAME, searchParameterMap);
	}

	public VaccinationMaster searchVaccinationMaster(SearchParameterMap searchParameterMap) {
		return (VaccinationMaster) searchMappedObjectMaster(ImmunizationMapper.IMMUNIZATION_FHIR_TYPE_NAME, searchParameterMap);
	}

	public ObservationReported searchObservationReported(SearchParameterMap searchParameterMap) {
		return (ObservationReported) searchMappedObjectReportedWithMaster(ObservationMapper.OBSERVATION_FHIR_TYPE_NAME,
			searchParameterMap);
	}

	public ObservationMaster searchObservationMaster(SearchParameterMap searchParameterMap) {
		return (ObservationMaster) searchMappedObjectMaster(ObservationMapper.OBSERVATION_FHIR_TYPE_NAME, searchParameterMap);
	}

	public List<ObservationReported> searchObservationReportedList(SearchParameterMap searchParameterMap) {
		List<ObservationReported> observationReportedList = new ArrayList<ObservationReported>();
		IBundleProvider bundleProvider = search(ObservationMapper.OBSERVATION_FHIR_TYPE_NAME, searchParameterMap);
		for (IBaseResource resource : bundleProvider.getAllResources()) {
			observationReportedList
				.add((ObservationReported) mappingService.localObjectReportedWithMaster((IAnyResource) resource));
		}
		return observationReportedList;
	}

	public OrgLocation searchOrgLocation(SearchParameterMap searchParameterMap) {
		return (OrgLocation) searchMappedObjectMaster(LocationMapper.LOCATION_FHIR_TYPE_NAME, searchParameterMap);
	}

	public List<OrgLocation> searchOrgLocationList(SearchParameterMap searchParameterMap) {
		List<OrgLocation> locationList = new ArrayList<OrgLocation>();
		IBundleProvider bundleProvider = search(LocationMapper.LOCATION_FHIR_TYPE_NAME, searchParameterMap);
		for (IBaseResource resource : bundleProvider.getAllResources()) {
			locationList.add((OrgLocation) mappingService.localObject((IAnyResource) resource));
		}
		return locationList;
	}

	/**
	 * Search only golden record by adding extra parameter
	 *
	 * @param aClass             FHIR Resource Class
	 * @param searchParameterMap search parameters
	 * @return Bundle of search result with only Golden/Master records
	 */
	public IBundleProvider searchGoldenRecord(Class<? extends IBaseResource> aClass,
															SearchParameterMap searchParameterMap) {
		if (searchParameterMap == null) {
			searchParameterMap = new SearchParameterMap();
		}
		searchParameterMap.add(TAG_SEARCH_PARAM, new TokenParam(FhirSaveRequester.GOLDEN_SYSTEM_TAG, FhirSaveRequester.GOLDEN_RECORD));
		return search(aClass, searchParameterMap);
	}

	/**
	 * Search only golden record by adding extra parameter
	 *
	 * @param fhirType           FHIR Resource Class
	 * @param searchParameterMap search parameters
	 * @return Bundle of search result with only Golden/Master records
	 */
	public IBundleProvider searchGoldenRecord(String fhirType,
															SearchParameterMap searchParameterMap) {
		if (searchParameterMap == null) {
			searchParameterMap = new SearchParameterMap();
		}
		searchParameterMap.add(TAG_SEARCH_PARAM, new TokenParam(FhirSaveRequester.GOLDEN_SYSTEM_TAG, FhirSaveRequester.GOLDEN_RECORD));
		return search(fhirType, searchParameterMap);
	}

	/**
	 * Search only regular record by adding extra parameter excluding golden record
	 *
	 * @param aClass             FHIR Resource Class
	 * @param searchParameterMap Search parameters
	 * @return Bundle of search result excluding Golden/Master records
	 */
	public IBundleProvider searchRegularRecord(Class<? extends IBaseResource> aClass,
															 SearchParameterMap searchParameterMap) {
		if (searchParameterMap == null) {
			searchParameterMap = new SearchParameterMap();
		}
		searchParameterMap.add(TAG_SEARCH_PARAM,
			new TokenParam(FhirSaveRequester.GOLDEN_SYSTEM_TAG, FhirSaveRequester.GOLDEN_RECORD).setModifier(TokenParamModifier.NOT));
		return search(aClass, searchParameterMap);
	}

	/**
	 * Search only regular record by adding extra parameter excluding golden record
	 *
	 * @param fhirType           FHIR Resource Class
	 * @param searchParameterMap Search parameters
	 * @return Bundle of search result excluding Golden/Master records
	 */
	public IBundleProvider searchRegularRecord(String fhirType,
															 SearchParameterMap searchParameterMap) {
		if (searchParameterMap == null) {
			searchParameterMap = new SearchParameterMap();
		}
		searchParameterMap.add(TAG_SEARCH_PARAM,
			new TokenParam(FhirSaveRequester.GOLDEN_SYSTEM_TAG, FhirSaveRequester.GOLDEN_RECORD).setModifier(TokenParamModifier.NOT));
		return search(fhirType, searchParameterMap);
	}

	/**
	 * Search Operation
	 *
	 * @param aClass             FHIR Resource Class
	 * @param searchParameterMap Search parameters
	 * @return Bundle of search result
	 */
	IBundleProvider search(Class<? extends IBaseResource> aClass, SearchParameterMap searchParameterMap) {
		return daoRegistry.getResourceDao(aClass).search(searchParameterMap,
			requestTenantUtil.requestDetailsWithPartitionName());
	}

	/**
	 * Search Operation
	 *
	 * @param fhirType           FHIR Resource name
	 * @param searchParameterMap Search parameters
	 * @return Bundle of search result
	 */
	IBundleProvider search(String fhirType, SearchParameterMap searchParameterMap) {
		return daoRegistry.getResourceDao(fhirType).search(searchParameterMap,
			requestTenantUtil.requestDetailsWithPartitionName());
	}



	public List<PatientReported> searchPatientReportedList(SearchParameterMap searchParameterMap) {
		List<PatientReported> patientReportedList = new ArrayList<>();
		IBundleProvider bundleProvider = searchRegularRecord(PatientMapper.PATIENT_FHIR_TYPE_NAME, searchParameterMap);
		if (!bundleProvider.isEmpty()) {
			for (IBaseResource resource : bundleProvider.getAllResources()) {
				// Cast to the version-neutral interface, as the sibling search methods do, so the
				// same code works whether the server runs FHIR R4 or R5.
				patientReportedList
					.add((PatientReported) mappingService.localObjectReportedWithMaster((IAnyResource) resource));
			}
		}
		return patientReportedList;
	}

	public List<PatientMaster> searchPatientMasterGoldenList(SearchParameterMap searchParameterMap) {
		List<PatientMaster> patientList = new ArrayList<>();
		IBundleProvider bundleProvider = searchGoldenRecord(PatientMapper.PATIENT_FHIR_TYPE_NAME, searchParameterMap);
		if (!bundleProvider.isEmpty()) {
			for (IBaseResource resource : bundleProvider.getAllResources()) {
				patientList.add((PatientMaster) mappingService.localObjectMaster((IAnyResource) resource));
			}
		}
		return patientList;
	}

	/**
	 * Search source (non-golden) Patient records and map them as PatientMaster
	 * so they can be shown when MDM has not created a golden record yet.
	 */
	public List<PatientMaster> searchPatientMasterSourceList(SearchParameterMap searchParameterMap) {
		List<PatientMaster> patientList = new ArrayList<>();
		IBundleProvider bundleProvider = searchRegularRecord(PatientMapper.PATIENT_FHIR_TYPE_NAME, searchParameterMap);
		if (!bundleProvider.isEmpty()) {
			for (IBaseResource resource : bundleProvider.getAllResources()) {
				// localObjectMaster returns null for a non-golden patient, which dropped
				// every source patient. Map the source record as reported and present it
				// as a master, the same way source immunizations are handled.
				PatientReported reported = (PatientReported) mappingService.localObjectReported((IAnyResource) resource);
				if (reported != null) {
					patientList.add(PatientMatchSelector.asMaster(reported));
				}
			}
		}
		return patientList;
	}

	/**
	 * Prefer golden records, then include source patients that are not already
	 * represented by a golden with the same id or identifier.
	 */
	public List<PatientMaster> searchPatientMasterPreferGolden(SearchParameterMap searchParameterMap) {
		return PatientMatchSelector.mergePreferGolden(
			searchPatientMasterGoldenList(searchParameterMap),
			searchPatientMasterSourceList(searchParameterMap));
	}

	/**
	 * QBP store fallback when Patient $match did not return a usable golden
	 * (or source) record. Looks up by MRN first, then by name and birth date.
	 */
	public PatientMaster findSinglePatientPreferGolden(IisPatient patientForMatchQuery, Date cutoff,
																		List<PatientReported> multipleMatches) {
		List<PatientMaster> found = new ArrayList<>();
		if (patientForMatchQuery != null) {
			SearchParameterMap identifierMap = identifierSearchMap(patientForMatchQuery);
			if (identifierMap != null) {
				found = searchPatientMasterPreferGolden(identifierMap);
			}
			if (found.isEmpty()) {
				SearchParameterMap demographicMap = demographicSearchMap(patientForMatchQuery);
				if (demographicMap != null) {
					found = searchPatientMasterPreferGolden(demographicMap);
				}
			}
		}
		found = PatientMatchSelector.applyCutoff(found, cutoff);
		return PatientMatchSelector.selectSingleFromMasters(found, multipleMatches);
	}

	private SearchParameterMap identifierSearchMap(IisPatient patientForMatchQuery) {
		BusinessIdentifier identifier = patientForMatchQuery.getMainBusinessIdentifier();
		if (identifier == null || StringUtils.isBlank(identifier.getValue())) {
			if (patientForMatchQuery.getBusinessIdentifiers() != null) {
				for (BusinessIdentifier candidate : patientForMatchQuery.getBusinessIdentifiers()) {
					if (candidate != null && StringUtils.isNotBlank(candidate.getValue())) {
						identifier = candidate;
						break;
					}
				}
			}
		}
		if (identifier == null || StringUtils.isBlank(identifier.getValue())) {
			return null;
		}
		SearchParameterMap searchParameterMap = new SearchParameterMap();
		if (StringUtils.isNotBlank(identifier.getSystem())) {
			searchParameterMap.add("identifier", new TokenParam(identifier.getSystem(), identifier.getValue()));
		} else {
			searchParameterMap.add("identifier", new TokenParam().setValue(identifier.getValue()));
		}
		return searchParameterMap;
	}

	private SearchParameterMap demographicSearchMap(IisPatient patientForMatchQuery) {
		SearchParameterMap searchParameterMap = new SearchParameterMap();
		boolean hasCriteria = false;
		if (StringUtils.isNotBlank(patientForMatchQuery.getNameLast())) {
			searchParameterMap.add("family", new StringParam(patientForMatchQuery.getNameLast()));
			hasCriteria = true;
		}
		if (StringUtils.isNotBlank(patientForMatchQuery.getNameFirst())) {
			searchParameterMap.add("given", new StringParam(patientForMatchQuery.getNameFirst()));
			hasCriteria = true;
		}
		if (patientForMatchQuery.getBirthDate() != null) {
			searchParameterMap.add("birthdate", new DateParam(ParamPrefixEnum.EQUAL, patientForMatchQuery.getBirthDate()));
			hasCriteria = true;
		}
		return hasCriteria ? searchParameterMap : null;
	}

	public List<PatientReported> searchPatientReportedFromGoldenIdWithMdmLinks(String patientMasterId) {
		return fhirReadRequester.readMdmlinksReportedIds(patientMasterId)
			.map(fhirReadRequester::readAsPatientReported)
			.collect(Collectors.toList());
	}

	public List<VaccinationReported> searchVaccinationReportedFromGoldenIdWithMdmLinks(String vaccinationMasterId) {
		return fhirReadRequester.readMdmlinksReportedIds(vaccinationMasterId)
			.map(fhirReadRequester::readAsVaccinationReported)
			.collect(Collectors.toList());
	}

	public List<VaccinationMaster> searchVaccinationMasterFromGoldenIdWithMdmLinks(String vaccinationMasterId) {
		return fhirReadRequester.readMdmlinksReportedIds(vaccinationMasterId)
			.map(fhirReadRequester::readAsVaccinationMaster)
			.collect(Collectors.toList());
	}

	public ModelPerson searchPractitioner(SearchParameterMap searchParameterMap) {
		return (ModelPerson) searchMappedObjectMaster(PractitionerMapper.PRACTITIONER_FHIR_TYPE_NAME, searchParameterMap);
	}

//	public List<VaccinationMaster> searchVaccinationListOperationEverything(String patientId) {
//		IGenericClient client = iisFhirClientFactory.getOrCreateFhirClientFromContext();
//		Parameters in = new Parameters()
//			.addParameter("_mdm", "true")
//			.addParameter("_type", "Immunization");
//		Bundle bundle = client.operation()
//			.onInstance("Patient/" + patientId)
//			.named("$everything")
//			.withParameters(in)
//			.prettyPrint()
//			.useHttpGet()
//			.returnResourceType(Bundle.class).execute();
//		List<VaccinationMaster> vaccinationList = new ArrayList<>();
//		for (Bundle.BundleEntryComponent entry : bundle.getEntry()) {
//			if (entry.getResource().fhirType().equals(IMMUNIZATION_FHIR_TYPE_NAME)) {
//				if (FhirRequesterUtil.isGoldenRecord(entry.getResource())) {
//					VaccinationMaster vaccinationMaster = (VaccinationMaster) mappingService
//						.localObject(entry.getResource());
//					if (vaccinationMaster != null) {
//						vaccinationList.add(vaccinationMaster);
//					}
//				}
//			}
//		}
//		return vaccinationList;
//	}

	public org.hl7.fhir.r5.model.Organization searchOrganizationR5(SearchParameterMap searchParameterMap) {
		IBundleProvider bundleProvider = search(OrganizationMapper.ORGANIZATION_FHIR_TYPE_NAME, searchParameterMap);
		return (org.hl7.fhir.r5.model.Organization) bundleProvider.getAllResources().stream().findFirst().orElse(null);
	}
	public org.hl7.fhir.r4.model.Organization searchOrganizationR4(SearchParameterMap searchParameterMap) {
		IBundleProvider bundleProvider = search(OrganizationMapper.ORGANIZATION_FHIR_TYPE_NAME, searchParameterMap);
		return (org.hl7.fhir.r4.model.Organization) bundleProvider.getAllResources().stream().findFirst().orElse(null);
	}
	//	public RelatedPerson searchRelatedPerson(SearchParameterMap searchParameterMap) {
//		RelatedPerson relatedPerson = null;
//		IBundleProvider bundleProvider = fhirSearchRequester.search(RelatedPerson.class, searchParameterMap);
//		if (!bundleProvider.isEmpty()) {
//			relatedPerson = (RelatedPerson) bundleProvider.getResources(0, 1).get(0);
//		}
//		return relatedPerson;
//	}

}