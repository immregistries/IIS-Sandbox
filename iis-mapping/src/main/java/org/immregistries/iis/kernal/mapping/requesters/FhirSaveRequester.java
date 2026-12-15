package org.immregistries.iis.kernal.mapping.requesters;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.jpa.api.dao.DaoRegistry;
import ca.uhn.fhir.jpa.api.dao.IFhirResourceDao;
import ca.uhn.fhir.jpa.searchparam.MatchUrlService;
import ca.uhn.fhir.jpa.searchparam.SearchParameterMap;
import ca.uhn.fhir.rest.api.MethodOutcome;
import ca.uhn.fhir.rest.gclient.ICriterion;
import ca.uhn.fhir.rest.server.exceptions.InvalidRequestException;
import org.apache.commons.lang3.StringUtils;
import org.hl7.fhir.instance.model.api.IAnyResource;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.immregistries.iis.kernal.security.RequestTenantUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;

@SuppressWarnings("rawtypes")
public abstract class FhirSaveRequester<Patient extends IAnyResource, Immunization extends IAnyResource, Location extends IAnyResource, Practitioner extends IAnyResource, Observation extends IAnyResource, Person extends IAnyResource, Organization extends IAnyResource, RelatedPerson extends IAnyResource>
		implements
	IFhirSaveRequester<Patient, Immunization, Location, Practitioner, Observation, Person, Organization, RelatedPerson> {
	// public static final String GOLDEN_SYSTEM_IDENTIFIER =
	// "\"http://hapifhir.io/fhir/NamingSystem/mdm-golden-resource-enterprise-id\"";
	public static final String GOLDEN_SYSTEM_TAG = "http://hapifhir.io/fhir/NamingSystem/mdm-record-status";
	public static final String GOLDEN_RECORD = "GOLDEN_RECORD";
	private static final String GOLDEN_CRITERION_PART = GOLDEN_SYSTEM_TAG + "|" + GOLDEN_RECORD;
	private static final String NOT_GOLDEN_CRITERION = "_tag:not=" + GOLDEN_CRITERION_PART;
	private final Logger logger = LoggerFactory.getLogger(this.getClass());

	@Autowired
	private FhirContext fhirContext;
	@Autowired
	private DaoRegistry daoRegistry;
	@Autowired
	private RequestTenantUtil requestTenantUtil;
	@Autowired
	private MatchUrlService matchUrlService;


	/**
	 * Helping method for saving, executes conditional update and create on HAPI
	 * DAO, adds parameter to avoid golden records
	 *
	 * @param createOnly
	 * @param resource   Resource to save
	 * @param where      HAPIFHIR Criteria list
	 * @return methodOutcome
	 */
	protected MethodOutcome save(boolean createOnly, IAnyResource resource, ICriterion... where) {
		IFhirResourceDao dao = daoRegistry.getResourceDao(resource);
		if (createOnly) {
			clearBlankId(resource);
			return dao.create(resource, requestTenantUtil.requestDetailsWithPartitionName());
		}
		String params = FhirRequesterUtil.stringCriterionList(fhirContext, where);
		if (StringUtils.isNotBlank(params)) {
			params += "&" + NOT_GOLDEN_CRITERION;
			try {
				return dao.update(resource, params, requestTenantUtil.requestDetailsWithPartitionName());
			} catch (InvalidRequestException invalidRequestException) {
				clearBlankId(resource);
				return dao.create(resource, requestTenantUtil.requestDetailsWithPartitionName());
			}
		}
		// No match criteria: update by id when one is present. A blank id or
		// empty match URL used to run as an untargeted update and could
		// overwrite an earlier Immunization in the same VXU.
		if (hasResourceId(resource)) {
			return dao.update(resource, requestTenantUtil.requestDetailsWithPartitionName());
		}
		clearBlankId(resource);
		return dao.create(resource, requestTenantUtil.requestDetailsWithPartitionName());
	}

	/**
	 * Saves an Immunization by its identifier criteria. Updates the oldest matching
	 * source Immunization the plan allows (never one written earlier in the same
	 * message) or creates a new one. A plain conditional update cannot skip those,
	 * and it fails once two Immunizations share the criteria.
	 */
	protected MethodOutcome saveVaccination(IAnyResource immunization, VaccinationSavePlan plan, ICriterion... where) {
		String params = FhirRequesterUtil.stringCriterionList(fhirContext, where);
		if (!plan.hasIdentifierCriteria() || StringUtils.isBlank(params)) {
			return save(plan.isCreateOnly(), immunization, where);
		}
		IFhirResourceDao dao = daoRegistry.getResourceDao(immunization);
		List<String> matchingIds = new ArrayList<>();
		try {
			SearchParameterMap map = matchUrlService.translateMatchUrl(
				fhirContext.getResourceType(immunization) + "?" + params + "&" + NOT_GOLDEN_CRITERION,
				fhirContext.getResourceDefinition(immunization));
			map.setLoadSynchronous(true);
			for (Object match : dao.search(map, requestTenantUtil.requestDetailsWithPartitionName()).getAllResources()) {
				matchingIds.add(((IBaseResource) match).getIdElement().getIdPart());
			}
		} catch (InvalidRequestException invalidRequestException) {
			// As in save(): criteria HAPI cannot run fall back to a new Immunization.
		}
		String targetId = plan.chooseUpdateTarget(matchingIds);
		if (targetId == null) {
			immunization.setId((String) null);
			return dao.create(immunization, requestTenantUtil.requestDetailsWithPartitionName());
		}
		immunization.setId(targetId);
		return dao.update(immunization, requestTenantUtil.requestDetailsWithPartitionName());
	}

	private static boolean hasResourceId(IAnyResource resource) {
		return resource != null && resource.getIdElement() != null
			&& StringUtils.isNotBlank(resource.getIdElement().getIdPart());
	}

	private static void clearBlankId(IAnyResource resource) {
		if (resource != null && !hasResourceId(resource)) {
			resource.setId((String) null);
		}
	}




}
