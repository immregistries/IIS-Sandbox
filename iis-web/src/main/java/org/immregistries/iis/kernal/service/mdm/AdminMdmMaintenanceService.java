package org.immregistries.iis.kernal.service.mdm;

import ca.uhn.fhir.batch2.api.IJobCoordinator;
import ca.uhn.fhir.batch2.jobs.parameters.PartitionedUrl;
import ca.uhn.fhir.batch2.model.JobInstance;
import ca.uhn.fhir.batch2.model.JobInstanceStartRequest;
import ca.uhn.fhir.interceptor.model.RequestPartitionId;
import ca.uhn.fhir.jpa.partition.IPartitionLookupSvc;
import ca.uhn.fhir.jpa.batch.models.Batch2JobStartResponse;
import ca.uhn.fhir.jpa.entity.PartitionEntity;
import ca.uhn.fhir.mdm.api.IMdmSettings;
import ca.uhn.fhir.mdm.batch2.clear.MdmClearAppCtx;
import ca.uhn.fhir.mdm.batch2.clear.MdmClearJobParameters;
import ca.uhn.fhir.mdm.batch2.submit.MdmSubmitAppCtx;
import ca.uhn.fhir.mdm.batch2.submit.MdmSubmitJobParameters;
import ca.uhn.fhir.rest.api.server.SystemRequestDetails;
import ca.uhn.fhir.rest.server.exceptions.ResourceNotFoundException;
import org.apache.commons.lang3.StringUtils;
import org.immregistries.iis.kernal.GlobalConstants;
import org.immregistries.iis.kernal.persisted.repository.TenantRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Admin maintenance for one tenant's MDM links: starts the same batch jobs as $mdm-clear and
 * $mdm-submit, without the tenant owner's credentials. Each job is pinned to the tenant's own
 * partition, which is looked up (never created) from the tenant name.
 */
@Service
public class AdminMdmMaintenanceService {
	private static final Logger logger = LoggerFactory.getLogger(AdminMdmMaintenanceService.class);

	static final Set<String> MDM_JOB_DEFINITIONS =
		Set.of(MdmClearAppCtx.JOB_MDM_CLEAR, MdmSubmitAppCtx.MDM_SUBMIT_JOB);

	@Autowired
	private ObjectProvider<IJobCoordinator> jobCoordinatorProvider;
	@Autowired
	private ObjectProvider<IMdmSettings> mdmSettingsProvider;
	@Autowired
	private ObjectProvider<IPartitionLookupSvc> partitionLookupSvcProvider;
	@Autowired
	private TenantRepository tenantRepository;

	public AdminMdmJob clear(String tenantName, List<String> resourceTypes, Integer batchSize, String adminName) {
		IMdmSettings mdmSettings = requireMdm();
		RequestPartitionId partition = tenantPartition(tenantName);
		List<String> types = resourceTypes(mdmSettings, resourceTypes);

		MdmClearJobParameters parameters = new MdmClearJobParameters();
		parameters.setResourceNames(types);
		parameters.setRequestPartitionId(partition);
		applyBatchSize(batchSize, parameters::setBatchSize);
		return start(MdmClearAppCtx.JOB_MDM_CLEAR, parameters, tenantName, types, partition, adminName);
	}

	public AdminMdmJob submit(String tenantName, List<String> resourceTypes, Integer batchSize, String adminName) {
		IMdmSettings mdmSettings = requireMdm();
		RequestPartitionId partition = tenantPartition(tenantName);
		List<String> types = resourceTypes(mdmSettings, resourceTypes);

		MdmSubmitJobParameters parameters = new MdmSubmitJobParameters();
		parameters.setRequestPartitionId(partition);
		for (String type : types) {
			// Stock $mdm-submit pins these URLs to all partitions; this one stays in the tenant's.
			parameters.addPartitionedUrl(new PartitionedUrl().setUrl(type + "?").setRequestPartitionId(partition));
		}
		applyBatchSize(batchSize, parameters::setBatchSize);
		return start(MdmSubmitAppCtx.MDM_SUBMIT_JOB, parameters, tenantName, types, partition, adminName);
	}

	public AdminMdmJob status(String jobId) {
		IJobCoordinator jobCoordinator = requireJobCoordinator();
		JobInstance instance;
		try {
			instance = jobCoordinator.getInstance(jobId);
		} catch (ResourceNotFoundException e) {
			throw new AdminMdmException(HttpStatus.NOT_FOUND, "No job " + jobId);
		}
		if (instance == null || !MDM_JOB_DEFINITIONS.contains(instance.getJobDefinitionId())) {
			throw new AdminMdmException(HttpStatus.NOT_FOUND, "No MDM job " + jobId);
		}
		AdminMdmJob job = new AdminMdmJob();
		job.setJobId(instance.getInstanceId());
		job.setOperation(MdmClearAppCtx.JOB_MDM_CLEAR.equals(instance.getJobDefinitionId()) ? "clear" : "submit");
		job.setStatus(instance.getStatus() == null ? null : instance.getStatus().name());
		job.setStartTime(instance.getStartTime());
		job.setEndTime(instance.getEndTime());
		job.setErrorMessage(instance.getErrorMessage());
		return job;
	}

	private AdminMdmJob start(String jobDefinitionId, ca.uhn.fhir.model.api.IModelJson parameters, String tenantName,
									  List<String> types, RequestPartitionId partition, String adminName) {
		JobInstanceStartRequest request = new JobInstanceStartRequest();
		request.setJobDefinitionId(jobDefinitionId);
		request.setParameters(parameters);
		Batch2JobStartResponse response =
			requireJobCoordinator().startInstance(SystemRequestDetails.forRequestPartitionId(partition), request);
		String operation = MdmClearAppCtx.JOB_MDM_CLEAR.equals(jobDefinitionId) ? "clear" : "submit";
		logger.info("Admin {} started MDM {} job {} for tenant {} ({})", adminName, operation,
			response.getInstanceId(), tenantName, types);

		AdminMdmJob job = new AdminMdmJob();
		job.setJobId(response.getInstanceId());
		job.setOperation(operation);
		job.setTenantName(tenantName);
		job.setResourceTypes(types);
		return job;
	}

	RequestPartitionId tenantPartition(String tenantName) {
		if (StringUtils.isBlank(tenantName) || StringUtils.equalsIgnoreCase(tenantName, GlobalConstants.DEFAULT_USER)) {
			throw new AdminMdmException(HttpStatus.BAD_REQUEST, "A tenant name is required; the default partition is not a tenant");
		}
		if (tenantRepository.findByOrganizationName(tenantName).isEmpty()) {
			throw new AdminMdmException(HttpStatus.NOT_FOUND, "No tenant named " + tenantName);
		}
		IPartitionLookupSvc partitionLookupSvc = partitionLookupSvcProvider.getIfAvailable();
		if (partitionLookupSvc == null) {
			throw new AdminMdmException(HttpStatus.SERVICE_UNAVAILABLE, "Partitioning is not enabled");
		}
		PartitionEntity partition;
		try {
			partition = partitionLookupSvc.getPartitionByName(tenantName);
		} catch (ResourceNotFoundException e) {
			partition = null;
		}
		if (partition == null) {
			throw new AdminMdmException(HttpStatus.NOT_FOUND, "Tenant " + tenantName + " has no FHIR partition yet, so it has no MDM data");
		}
		return partition.toRequestPartitionId();
	}

	static List<String> resourceTypes(IMdmSettings mdmSettings, List<String> requested) {
		List<String> types = new ArrayList<>();
		if (requested != null) {
			for (String type : requested) {
				if (StringUtils.isNotBlank(type) && !types.contains(type.trim())) {
					types.add(type.trim());
				}
			}
		}
		if (types.isEmpty()) {
			types.addAll(mdmSettings.getMdmRules().getMdmTypes());
		}
		for (String type : types) {
			if (!mdmSettings.isSupportedMdmType(type)) {
				throw new AdminMdmException(HttpStatus.BAD_REQUEST, type + " is not an MDM resource type");
			}
		}
		return types;
	}

	private static void applyBatchSize(Integer batchSize, java.util.function.IntConsumer setter) {
		if (batchSize != null) {
			if (batchSize < 1) {
				throw new AdminMdmException(HttpStatus.BAD_REQUEST, "batchSize must be positive");
			}
			setter.accept(batchSize);
		}
	}

	private IMdmSettings requireMdm() {
		IMdmSettings mdmSettings = mdmSettingsProvider.getIfAvailable();
		if (mdmSettings == null || !mdmSettings.isEnabled()) {
			throw new AdminMdmException(HttpStatus.SERVICE_UNAVAILABLE, "MDM is not enabled on this server");
		}
		return mdmSettings;
	}

	private IJobCoordinator requireJobCoordinator() {
		IJobCoordinator jobCoordinator = jobCoordinatorProvider.getIfAvailable();
		if (jobCoordinator == null) {
			throw new AdminMdmException(HttpStatus.SERVICE_UNAVAILABLE, "Batch jobs are not available on this server");
		}
		return jobCoordinator;
	}
}
