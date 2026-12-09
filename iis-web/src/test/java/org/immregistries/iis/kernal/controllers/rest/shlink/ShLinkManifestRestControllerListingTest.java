package org.immregistries.iis.kernal.controllers.rest.shlink;

import org.immregistries.iis.kernal.logic.shlink.ShLinkManifestStoreService;
import org.immregistries.iis.kernal.persisted.entities.ShLinkManifest;
import org.immregistries.iis.kernal.persisted.entities.Tenant;
import org.immregistries.iis.kernal.persisted.entities.UserAccess;
import org.immregistries.iis.kernal.persisted.repository.TenantRepository;
import org.immregistries.iis.kernal.security.UserAccessUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * GET /rest/stored-manifest must only list stored Smart Health Link manifests that belong to
 * tenants owned by the signed-in user, and must build no list at all for an anonymous caller.
 */
class ShLinkManifestRestControllerListingTest {

	private ShLinkManifestRestController controller;
	private ShLinkManifestStoreService storeService;
	private UserAccessUtil userAccessUtil;
	private TenantRepository tenantRepository;

	@BeforeEach
	void setUp() {
		controller = new ShLinkManifestRestController();
		storeService = mock(ShLinkManifestStoreService.class);
		userAccessUtil = mock(UserAccessUtil.class);
		tenantRepository = mock(TenantRepository.class);
		ReflectionTestUtils.setField(controller, "shlinkManifestStoreService", storeService);
		ReflectionTestUtils.setField(controller, "userAccessUtil", userAccessUtil);
		ReflectionTestUtils.setField(controller, "tenantRepository", tenantRepository);
	}

	private static UserAccess user(int id) {
		UserAccess userAccess = new UserAccess();
		userAccess.setUserAccessId(id);
		return userAccess;
	}

	private static Tenant tenant(int orgId, String name) {
		Tenant tenant = new Tenant();
		tenant.setOrgId(orgId);
		tenant.setOrganizationName(name);
		return tenant;
	}

	private static ShLinkManifest manifest(String id, Tenant tenant) {
		ShLinkManifest manifest = new ShLinkManifest();
		manifest.setId(id);
		manifest.setTenant(tenant);
		return manifest;
	}

	@Test
	void anonymousCallerGetsAnEmptyListAndNothingIsLookedUp() {
		when(userAccessUtil.getUserAccess()).thenReturn(null);

		List<ShLinkManifest> result = controller.getManifestAll();

		assertTrue(result.isEmpty());
		verify(tenantRepository, never()).findByUserAccessId(any());
		verify(storeService, never()).getManifestsForTenants(anyCollection());
	}

	@Test
	void signedInUserGetsOnlyManifestsOfTheirOwnTenants() {
		UserAccess alice = user(7);
		Tenant aliceTenant = tenant(70, "alice-tenant");
		ShLinkManifest aliceManifest = manifest("3f1c2a9e-alice", aliceTenant);
		when(userAccessUtil.getUserAccess()).thenReturn(alice);
		when(tenantRepository.findByUserAccessId(7)).thenReturn(List.of(aliceTenant));
		when(storeService.getManifestsForTenants(List.of(aliceTenant))).thenReturn(List.of(aliceManifest));

		List<ShLinkManifest> result = controller.getManifestAll();

		assertEquals(List.of(aliceManifest), result);
		verify(tenantRepository).findByUserAccessId(7);
	}

	@Test
	void signedInUserWithoutTenantsGetsAnEmptyList() {
		when(userAccessUtil.getUserAccess()).thenReturn(user(8));
		when(tenantRepository.findByUserAccessId(8)).thenReturn(List.of());
		when(storeService.getManifestsForTenants(List.of())).thenReturn(List.of());

		assertTrue(controller.getManifestAll().isEmpty());
	}

	@Test
	void readingOneManifestByIdStaysOpenToAnonymousViewers() {
		ShLinkManifest stored = manifest("9b7d-public-link", tenant(70, "alice-tenant"));
		stored.setPasswordProtected(false);
		when(storeService.readManifest("9b7d-public-link")).thenReturn(stored);

		ShLinkManifest result = controller.getManifest("9b7d-public-link", null);

		assertEquals(stored, result);
		verify(userAccessUtil, never()).getUserAccess();
	}
}
