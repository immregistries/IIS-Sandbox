package org.immregistries.iis.kernal.service.mdm;

import ca.uhn.fhir.batch2.api.IJobCoordinator;
import ca.uhn.fhir.batch2.jobs.parameters.PartitionedUrl;
import ca.uhn.fhir.batch2.model.JobInstance;
import ca.uhn.fhir.batch2.model.JobInstanceStartRequest;
import ca.uhn.fhir.batch2.model.StatusEnum;
import ca.uhn.fhir.interceptor.model.RequestPartitionId;
import ca.uhn.fhir.jpa.partition.IPartitionLookupSvc;
import ca.uhn.fhir.jpa.batch.models.Batch2JobStartResponse;
import ca.uhn.fhir.jpa.entity.PartitionEntity;
import ca.uhn.fhir.mdm.api.IMdmSettings;
import ca.uhn.fhir.mdm.batch2.clear.MdmClearJobParameters;
import ca.uhn.fhir.mdm.batch2.submit.MdmSubmitJobParameters;
import ca.uhn.fhir.mdm.rules.json.MdmRulesJson;
import ca.uhn.fhir.rest.api.server.RequestDetails;
import ca.uhn.fhir.rest.api.server.SystemRequestDetails;
import ca.uhn.fhir.rest.server.exceptions.ResourceNotFoundException;
import org.immregistries.iis.kernal.persisted.entities.Tenant;
import org.immregistries.iis.kernal.persisted.repository.TenantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminMdmMaintenanceServiceTest {
	private static final int PARTITION_ID = 42;

	private AdminMdmMaintenanceService service;
	private IJobCoordinator jobCoordinator;
	private IMdmSettings mdmSettings;
	private IPartitionLookupSvc partitionLookupSvc;
	private TenantRepository tenantRepository;

	@SuppressWarnings("unchecked")
	private static <T> ObjectProvider<T> provider(T value) {
		ObjectProvider<T> provider = mock(ObjectProvider.class);
		when(provider.getIfAvailable()).thenReturn(value);
		return provider;
	}

	@BeforeEach
	void setUp() {
		service = new AdminMdmMaintenanceService();
		jobCoordinator = mock(IJobCoordinator.class);
		mdmSettings = mock(IMdmSettings.class);
		partitionLookupSvc = mock(IPartitionLookupSvc.class);
		tenantRepository = mock(TenantRepository.class);

		MdmRulesJson rules = mock(MdmRulesJson.class);
		when(rules.getMdmTypes()).thenReturn(List.of("Patient", "Immunization"));
		when(mdmSettings.isEnabled()).thenReturn(true);
		when(mdmSettings.getMdmRules()).thenReturn(rules);
		when(mdmSettings.isSupportedMdmType("Patient")).thenReturn(true);
		when(mdmSettings.isSupportedMdmType("Immunization")).thenReturn(true);

		Tenant tenant = new Tenant();
		tenant.setOrganizationName("AART_AIRA_FHIR_Sandbox");
		when(tenantRepository.findByOrganizationName("AART_AIRA_FHIR_Sandbox")).thenReturn(Optional.of(tenant));
		when(partitionLookupSvc.getPartitionByName("AART_AIRA_FHIR_Sandbox"))
			.thenReturn(new PartitionEntity().setId(PARTITION_ID).setName("AART_AIRA_FHIR_Sandbox"));
		Batch2JobStartResponse response = new Batch2JobStartResponse();
		response.setInstanceId("job-1");
		when(jobCoordinator.startInstance(any(RequestDetails.class), any(JobInstanceStartRequest.class))).thenReturn(response);

		ReflectionTestUtils.setField(service, "jobCoordinatorProvider", provider(jobCoordinator));
		ReflectionTestUtils.setField(service, "mdmSettingsProvider", provider(mdmSettings));
		ReflectionTestUtils.setField(service, "partitionLookupSvcProvider", provider(partitionLookupSvc));
		ReflectionTestUtils.setField(service, "tenantRepository", tenantRepository);
	}

	private JobInstanceStartRequest startedRequest(ArgumentCaptor<RequestDetails> details) {
		ArgumentCaptor<JobInstanceStartRequest> request = ArgumentCaptor.forClass(JobInstanceStartRequest.class);
		verify(jobCoordinator).startInstance(details.capture(), request.capture());
		return request.getValue();
	}

	@Test
	void clearIsPinnedToTheTenantPartitionWithDefaultTypes() {
		AdminMdmJob job = service.clear("AART_AIRA_FHIR_Sandbox", null, 250, "admin");

		ArgumentCaptor<RequestDetails> details = ArgumentCaptor.forClass(RequestDetails.class);
		JobInstanceStartRequest request = startedRequest(details);
		assertEquals("MDM_CLEAR", request.getJobDefinitionId());
		MdmClearJobParameters parameters = request.getParameters(MdmClearJobParameters.class);
		assertEquals(List.of("Patient", "Immunization"), parameters.getResourceNames());
		assertEquals(RequestPartitionId.fromPartitionId(PARTITION_ID).getPartitionIds(),
			parameters.getRequestPartitionId().getPartitionIds());
		assertEquals(250, parameters.getBatchSize());
		SystemRequestDetails systemDetails = assertInstanceOf(SystemRequestDetails.class, details.getValue());
		assertEquals(List.of(PARTITION_ID), systemDetails.getRequestPartitionId().getPartitionIds());

		assertEquals("job-1", job.getJobId());
		assertEquals("clear", job.getOperation());
		assertEquals("AART_AIRA_FHIR_Sandbox", job.getTenantName());
	}

	@Test
	void submitUrlsStayInTheTenantPartition() {
		service.submit("AART_AIRA_FHIR_Sandbox", List.of("Immunization", " Immunization "), null, "admin");

		JobInstanceStartRequest request = startedRequest(ArgumentCaptor.forClass(RequestDetails.class));
		assertEquals("MDM_SUBMIT", request.getJobDefinitionId());
		MdmSubmitJobParameters parameters = request.getParameters(MdmSubmitJobParameters.class);
		assertEquals(1, parameters.getPartitionedUrls().size());
		PartitionedUrl url = parameters.getPartitionedUrls().get(0);
		assertEquals("Immunization?", url.getUrl());
		assertEquals(List.of(PARTITION_ID), url.getRequestPartitionId().getPartitionIds());
	}

	@Test
	void unknownTenantStartsNothingAndCreatesNoPartition() {
		when(tenantRepository.findByOrganizationName("nobody")).thenReturn(Optional.empty());
		AdminMdmException e = assertThrows(AdminMdmException.class, () -> service.clear("nobody", null, null, "admin"));
		assertEquals(HttpStatus.NOT_FOUND, e.getStatus());
		verify(partitionLookupSvc, never()).getPartitionByName(anyString());
		verify(partitionLookupSvc, never()).createPartition(any(), any());
		verify(jobCoordinator, never()).startInstance(any(RequestDetails.class), any(JobInstanceStartRequest.class));
	}

	@Test
	void tenantWithoutPartitionIsNotFound() {
		Tenant tenant = new Tenant();
		tenant.setOrganizationName("Empty");
		when(tenantRepository.findByOrganizationName("Empty")).thenReturn(Optional.of(tenant));
		when(partitionLookupSvc.getPartitionByName("Empty")).thenThrow(new ResourceNotFoundException("none"));
		AdminMdmException e = assertThrows(AdminMdmException.class, () -> service.submit("Empty", null, null, "admin"));
		assertEquals(HttpStatus.NOT_FOUND, e.getStatus());
		verify(partitionLookupSvc, never()).createPartition(any(), any());
		verify(jobCoordinator, never()).startInstance(any(RequestDetails.class), any(JobInstanceStartRequest.class));
	}

	@Test
	void defaultPartitionAndBlankTenantAreRefused() {
		assertEquals(HttpStatus.BAD_REQUEST,
			assertThrows(AdminMdmException.class, () -> service.clear("DEFAULT", null, null, "admin")).getStatus());
		assertEquals(HttpStatus.BAD_REQUEST,
			assertThrows(AdminMdmException.class, () -> service.clear(" ", null, null, "admin")).getStatus());
		verify(jobCoordinator, never()).startInstance(any(RequestDetails.class), any(JobInstanceStartRequest.class));
	}

	@Test
	void unsupportedTypeAndBadBatchSizeAreRefused() {
		assertEquals(HttpStatus.BAD_REQUEST, assertThrows(AdminMdmException.class,
			() -> service.clear("AART_AIRA_FHIR_Sandbox", List.of("Observation"), null, "admin")).getStatus());
		assertEquals(HttpStatus.BAD_REQUEST, assertThrows(AdminMdmException.class,
			() -> service.submit("AART_AIRA_FHIR_Sandbox", null, 0, "admin")).getStatus());
		verify(jobCoordinator, never()).startInstance(any(RequestDetails.class), any(JobInstanceStartRequest.class));
	}

	@Test
	void mdmDisabledIsServiceUnavailable() {
		when(mdmSettings.isEnabled()).thenReturn(false);
		assertEquals(HttpStatus.SERVICE_UNAVAILABLE, assertThrows(AdminMdmException.class,
			() -> service.clear("AART_AIRA_FHIR_Sandbox", null, null, "admin")).getStatus());
		ReflectionTestUtils.setField(service, "mdmSettingsProvider", provider(null));
		assertEquals(HttpStatus.SERVICE_UNAVAILABLE, assertThrows(AdminMdmException.class,
			() -> service.submit("AART_AIRA_FHIR_Sandbox", null, null, "admin")).getStatus());
	}

	@Test
	void statusOnlyReportsMdmJobs() {
		JobInstance clear = new JobInstance();
		clear.setInstanceId("job-1");
		clear.setJobDefinitionId("MDM_CLEAR");
		clear.setStatus(StatusEnum.COMPLETED);
		when(jobCoordinator.getInstance("job-1")).thenReturn(clear);
		AdminMdmJob job = service.status("job-1");
		assertEquals("clear", job.getOperation());
		assertEquals("COMPLETED", job.getStatus());

		JobInstance export = new JobInstance();
		export.setInstanceId("job-2");
		export.setJobDefinitionId("BULK_EXPORT");
		when(jobCoordinator.getInstance("job-2")).thenReturn(export);
		assertEquals(HttpStatus.NOT_FOUND, assertThrows(AdminMdmException.class, () -> service.status("job-2")).getStatus());

		when(jobCoordinator.getInstance("missing")).thenThrow(new ResourceNotFoundException("missing"));
		assertEquals(HttpStatus.NOT_FOUND, assertThrows(AdminMdmException.class, () -> service.status("missing")).getStatus());
	}
}
