package org.immregistries.iis.kernal.controllers.rest.shlink;

import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.immregistries.iis.kernal.IisRequestAttribute;
import org.immregistries.iis.kernal.controllers.IisPathVariable;
import org.immregistries.iis.kernal.controllers.IisRestPath;
import org.immregistries.iis.kernal.controllers.request.shlink.ShLinkManifestRequestDTO;
import org.immregistries.iis.kernal.logic.shlink.ShLinkManifestGenerator;
import org.immregistries.iis.kernal.logic.shlink.ShLinkManifestStoreService;
import org.immregistries.iis.kernal.persisted.entities.ShLinkManifest;
import org.immregistries.iis.kernal.persisted.entities.Tenant;
import org.immregistries.iis.kernal.persisted.entities.UserAccess;
import org.immregistries.iis.kernal.persisted.repository.TenantRepository;
import org.immregistries.iis.kernal.security.RequestTenantUtil;
import org.immregistries.iis.kernal.security.TenantAuthService;
import org.immregistries.iis.kernal.security.UserAccessUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping()
public class ShLinkManifestRestController {
	private final Logger logger = LoggerFactory.getLogger(this.getClass());

	@Autowired
	private ShLinkManifestGenerator shLinkManifestGenerator;
	@Autowired
	private ShLinkManifestStoreService shlinkManifestStoreService;
	@Autowired
	private TenantAuthService tenantAuthService;
	@Autowired
	private RequestTenantUtil requestTenantUtil;
	@Autowired
	private UserAccessUtil userAccessUtil;
	@Autowired
	private TenantRepository tenantRepository;

	@GetMapping(IisRestPath.SH_LINKS_STORED_MANIFEST_FULL_PATH + IisPathVariable.PlaceHolder.MANIFEST_ID_PLACEHOLDER)
	public ShLinkManifest getManifest(@PathVariable(IisPathVariable.Key.MANIFEST_ID) String manifestId,
	                                  @RequestAttribute(value = IisRequestAttribute.TENANT_REQUEST_ATTRIBUTE, required = false) Tenant tenant
	) {
		ShLinkManifest shLinkManifest = shlinkManifestStoreService.readManifest(manifestId);
		Tenant manifestTenant = shLinkManifest.getTenant();
		String manifestTenantName = manifestTenant.getOrganizationName();
		if (shLinkManifest.getPasswordProtected()) {
			/*
			 * If no passcode was specified at shlink creation, using iis sandbox authorization
			 */
			if (tenant == null || !Strings.CS.equals(manifestTenantName, tenant.getOrganizationName())) {
				throw new AuthenticationCredentialsNotFoundException("Invalid passcode");
			}
		}
		return shLinkManifest;
	}

	@PostMapping(IisRestPath.SH_LINKS_STORED_MANIFEST_FULL_PATH + IisPathVariable.PlaceHolder.MANIFEST_ID_PLACEHOLDER)
	protected ShLinkManifest readShLinkManifest(
			@PathVariable(IisPathVariable.Key.MANIFEST_ID) String manifestId,
			@RequestAttribute(value = IisRequestAttribute.TENANT_REQUEST_ATTRIBUTE, required = false) Tenant tenant,
			@RequestBody ShLinkManifestRequestDTO payload) {
		String passcode = payload.getPasscode();
		ShLinkManifest shLinkManifest = shlinkManifestStoreService.readManifest(manifestId);
		Tenant manifestTenant = shLinkManifest.getTenant();
		String manifestTenantName = manifestTenant.getOrganizationName();
		if (shLinkManifest.getPasswordProtected()) {
			if (StringUtils.isNotBlank(shLinkManifest.getPasscode())) {
				if (!Strings.CS.equals(shLinkManifest.getPasscode(), passcode)) {
					throw new AuthenticationCredentialsNotFoundException("Invalid passcode");
				}
			} else if (StringUtils.isNotBlank(passcode)) {
				/*
				 * If no Manifest passcode was specified at shlink creation, using iis sandbox authorization
				 */
				tenant = tenantAuthService.authenticateTenantNoUsername(manifestTenantName, passcode);
				if (tenant == null || !Strings.CS.equals(manifestTenantName, tenant.getOrganizationName())) {
					throw new AuthenticationCredentialsNotFoundException("Invalid passcode");
				}
			}

		}
		return shLinkManifest;
	}

	/**
	 * Lists the stored manifests of the tenants owned by the signed-in user.
	 * ServerSecurityConfig requires authentication for this path; the check here is a
	 * second line of defence so the list is never built for an anonymous caller.
	 */
	@GetMapping(IisRestPath.SH_LINKS_STORED_MANIFEST_FULL_PATH)
	public List<ShLinkManifest> getManifestAll() {
		UserAccess userAccess = userAccessUtil.getUserAccess();
		if (userAccess == null || userAccess.getUserAccessId() == 0) {
			return List.of();
		}
		List<Tenant> ownedTenants = tenantRepository.findByUserAccessId(userAccess.getUserAccessId());
		return shlinkManifestStoreService.getManifestsForTenants(ownedTenants);
	}

	@GetMapping(IisRestPath.REST_PATIENT_PATH + IisRestPath.BasePath.STORED_MANIFEST_PATH)
	public List<ShLinkManifest> getDynamicManifestsForPatient(@RequestAttribute(value = IisRequestAttribute.TENANT_REQUEST_ATTRIBUTE) Tenant tenant, @PathVariable(IisPathVariable.Key.PATIENT_ID) String patientId) {
		return shlinkManifestStoreService.getAllPatientManifests(tenant, patientId);
	}

	@GetMapping(IisRestPath.REST_TENANT_PATH + IisRestPath.BasePath.STORED_MANIFEST_PATH)
	public List<ShLinkManifest> getDynamicManifestsForTenant(@RequestAttribute(value = IisRequestAttribute.TENANT_REQUEST_ATTRIBUTE) Tenant tenant) {
		return shlinkManifestStoreService.getAllTenantManifests(tenant);
	}

	@GetMapping("/$generate")
	public ShLinkManifest genManifest(HttpServletRequest req) {
		ShLinkManifest shLinkManifest = shLinkManifestGenerator.generateManifest(requestTenantUtil.extractTenant(req));
		return shlinkManifestStoreService.saveManifest(shLinkManifest);
	}

}
