package org.immregistries.iis.kernal.logic.shlink;

import org.apache.commons.lang3.StringUtils;
import org.immregistries.iis.kernal.persisted.entities.ShLinkManifest;
import org.immregistries.iis.kernal.persisted.entities.Tenant;
import org.immregistries.iis.kernal.persisted.repository.ShlinkManifestRepository;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Service
/**
 * Service to manipulate stored Smart Health Link Manifests
 */
public class ShLinkManifestStoreService {

	@Autowired
	private ShlinkManifestRepository shlinkManifestRepository;

	public ShLinkManifest saveManifest(ShLinkManifest shLinkManifest) {
		if (StringUtils.isBlank(shLinkManifest.getId())) {
			shLinkManifest.setId(UUID.randomUUID().toString());
		}
		return shlinkManifestRepository.save(shLinkManifest);
	}

	public ShLinkManifest readManifest(String manifestId) {
		return shlinkManifestRepository.findById(manifestId).orElse(null);
	}

	/**
	 * Stored manifests that belong to any of the given tenants. There is deliberately no
	 * "all manifests" lookup: the listing endpoint must only show a caller their own.
	 */
	public @NotNull List<ShLinkManifest> getManifestsForTenants(Collection<Tenant> tenants) {
		if (tenants == null || tenants.isEmpty()) {
			return List.of();
		}
		return shlinkManifestRepository.findByTenantIn(tenants);
	}

	public @NotNull List<ShLinkManifest> getAllPatientManifests(Tenant tenant, String patientId) {
		return shlinkManifestRepository.findByTenantAndPatientId(tenant, patientId);
	}

	public @NotNull List<ShLinkManifest> getAllTenantManifests(Tenant tenant) {
		return shlinkManifestRepository.findByTenant(tenant);
	}


}
