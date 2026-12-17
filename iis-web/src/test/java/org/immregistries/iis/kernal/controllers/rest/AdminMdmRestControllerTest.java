package org.immregistries.iis.kernal.controllers.rest;

import org.immregistries.iis.kernal.controllers.IisRestPath;
import org.immregistries.iis.kernal.service.mdm.AdminMdmException;
import org.immregistries.iis.kernal.service.mdm.AdminMdmJob;
import org.immregistries.iis.kernal.service.mdm.AdminMdmMaintenanceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.RequestMapping;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminMdmRestControllerTest {
	private AdminMdmMaintenanceService service;
	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		service = mock(AdminMdmMaintenanceService.class);
		AdminMdmRestController controller = new AdminMdmRestController();
		ReflectionTestUtils.setField(controller, "adminMdmMaintenanceService", service);
		mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
	}

	/** The admin-only guarantee comes from the /rest/admin/** ROLE_ADMIN matcher. */
	@Test
	void controllerLivesUnderTheAdminPath() {
		assertTrue(IisRestPath.REST_ADMIN_MDM_PATH.startsWith(IisRestPath.REST_ADMIN_PATH + "/"));
		assertArrayEquals(new String[]{IisRestPath.REST_ADMIN_MDM_PATH},
			AdminMdmRestController.class.getAnnotation(RequestMapping.class).value());
		assertTrue(IisRestPath.REST_ADMIN_MDM_PATH.equals("/rest/admin/mdm"), IisRestPath.REST_ADMIN_MDM_PATH);
	}

	@Test
	void clearStartsJobAndAnswersAccepted() throws Exception {
		AdminMdmJob job = new AdminMdmJob();
		job.setJobId("job-1");
		job.setOperation("clear");
		when(service.clear(eq("T1"), eq(List.of("Immunization")), eq(100), any())).thenReturn(job);
		mockMvc.perform(post("/rest/admin/mdm/T1/clear").param("resourceType", "Immunization").param("batchSize", "100"))
			.andExpect(status().isAccepted())
			.andExpect(jsonPath("$.jobId").value("job-1"))
			.andExpect(jsonPath("$.operation").value("clear"));
	}

	@Test
	void submitWithoutTypesPassesNone() throws Exception {
		AdminMdmJob job = new AdminMdmJob();
		job.setJobId("job-2");
		when(service.submit(eq("T1"), isNull(), isNull(), any())).thenReturn(job);
		mockMvc.perform(post("/rest/admin/mdm/T1/submit"))
			.andExpect(status().isAccepted())
			.andExpect(jsonPath("$.jobId").value("job-2"));
		verify(service).submit(eq("T1"), isNull(), isNull(), any());
	}

	@Test
	void refusalsKeepTheirStatusAndMessage() throws Exception {
		when(service.clear(eq("nobody"), any(), any(), any()))
			.thenThrow(new AdminMdmException(HttpStatus.NOT_FOUND, "No tenant named nobody"));
		mockMvc.perform(post("/rest/admin/mdm/nobody/clear"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.error").value("No tenant named nobody"));

		when(service.status("x")).thenThrow(new AdminMdmException(HttpStatus.NOT_FOUND, "No MDM job x"));
		mockMvc.perform(get("/rest/admin/mdm/jobs/x")).andExpect(status().isNotFound());
	}

	@Test
	void clearIsPostOnly() throws Exception {
		mockMvc.perform(get("/rest/admin/mdm/T1/clear")).andExpect(status().isMethodNotAllowed());
	}
}
