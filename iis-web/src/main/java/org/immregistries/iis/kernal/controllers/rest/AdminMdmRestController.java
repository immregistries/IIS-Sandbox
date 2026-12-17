package org.immregistries.iis.kernal.controllers.rest;

import org.immregistries.iis.kernal.controllers.IisPathVariable;
import org.immregistries.iis.kernal.controllers.IisRestPath;
import org.immregistries.iis.kernal.service.mdm.AdminMdmException;
import org.immregistries.iis.kernal.service.mdm.AdminMdmJob;
import org.immregistries.iis.kernal.service.mdm.AdminMdmMaintenanceService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;
import java.util.Map;

/**
 * Admin-only MDM maintenance for any tenant: clear its MDM links and golden resources, then
 * resubmit its resources to MDM, without the tenant owner's credentials.
 * <p>
 * Access is enforced by the {@code /rest/admin/**} matcher in ServerSecurityConfig (ROLE_ADMIN).
 * Both operations start asynchronous batch jobs; poll {@code GET jobs/{jobId}} and wait for a
 * clear to finish before submitting.
 * <pre>
 * POST /rest/admin/mdm/{tenantName}/clear[?resourceType=Immunization&amp;batchSize=500]
 * POST /rest/admin/mdm/{tenantName}/submit[?resourceType=Patient]
 * GET  /rest/admin/mdm/jobs/{jobId}
 * </pre>
 */
@RestController
@RequestMapping(value = IisRestPath.REST_ADMIN_MDM_PATH, produces = MediaType.APPLICATION_JSON_VALUE)
public class AdminMdmRestController {
	static final String CLEAR_PATH = IisPathVariable.PlaceHolder.TENANT_NAME_PLACEHOLDER + "/clear";
	static final String SUBMIT_PATH = IisPathVariable.PlaceHolder.TENANT_NAME_PLACEHOLDER + "/submit";
	static final String JOB_PATH = "/jobs/{jobId}";

	@Autowired
	private AdminMdmMaintenanceService adminMdmMaintenanceService;

	@PostMapping(CLEAR_PATH)
	public ResponseEntity<?> clear(@PathVariable(IisPathVariable.Key.TENANT_NAME) String tenantName,
											 @RequestParam(value = "resourceType", required = false) List<String> resourceTypes,
											 @RequestParam(value = "batchSize", required = false) Integer batchSize,
											 Principal principal) {
		try {
			return ResponseEntity.status(HttpStatus.ACCEPTED)
				.body(adminMdmMaintenanceService.clear(tenantName, resourceTypes, batchSize, nameOf(principal)));
		} catch (AdminMdmException e) {
			return refused(e);
		}
	}

	@PostMapping(SUBMIT_PATH)
	public ResponseEntity<?> submit(@PathVariable(IisPathVariable.Key.TENANT_NAME) String tenantName,
											  @RequestParam(value = "resourceType", required = false) List<String> resourceTypes,
											  @RequestParam(value = "batchSize", required = false) Integer batchSize,
											  Principal principal) {
		try {
			return ResponseEntity.status(HttpStatus.ACCEPTED)
				.body(adminMdmMaintenanceService.submit(tenantName, resourceTypes, batchSize, nameOf(principal)));
		} catch (AdminMdmException e) {
			return refused(e);
		}
	}

	@GetMapping(JOB_PATH)
	public ResponseEntity<?> job(@PathVariable("jobId") String jobId) {
		try {
			AdminMdmJob job = adminMdmMaintenanceService.status(jobId);
			return ResponseEntity.ok(job);
		} catch (AdminMdmException e) {
			return refused(e);
		}
	}

	private static String nameOf(Principal principal) {
		return principal == null ? "unknown" : principal.getName();
	}

	private static ResponseEntity<Map<String, String>> refused(AdminMdmException e) {
		return ResponseEntity.status(e.getStatus()).body(Map.of("error", e.getMessage()));
	}
}
