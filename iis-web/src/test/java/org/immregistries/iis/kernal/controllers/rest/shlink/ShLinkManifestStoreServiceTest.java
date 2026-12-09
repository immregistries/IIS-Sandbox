package org.immregistries.iis.kernal.logic.shlink;

import org.immregistries.iis.kernal.persisted.entities.ShLinkManifest;
import org.immregistries.iis.kernal.persisted.entities.Tenant;
import org.immregistries.iis.kernal.persisted.repository.ShlinkManifestRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The stored-manifest lookup used by the listing endpoint is always scoped to a set of tenants
 * and never falls back to every stored manifest.
 */
class ShLinkManifestStoreServiceTest {

	private ShLinkManifestStoreService service;
	private ShlinkManifestRepository repository;

	@BeforeEach
	void setUp() {
		service = new ShLinkManifestStoreService();
		repository = mock(ShlinkManifestRepository.class);
		ReflectionTestUtils.setField(service, "shlinkManifestRepository", repository);
	}

	@Test
	void noTenantsMeansNoManifestsAndNoQuery() {
		assertTrue(service.getManifestsForTenants(List.of()).isEmpty());
		assertTrue(service.getManifestsForTenants(null).isEmpty());
		verify(repository, never()).findByTenantIn(anyCollection());
		verify(repository, never()).findAll();
	}

	@Test
	void queriesOnlyTheGivenTenants() {
		Tenant tenant = new Tenant();
		ShLinkManifest manifest = new ShLinkManifest();
		when(repository.findByTenantIn(List.of(tenant))).thenReturn(List.of(manifest));

		List<ShLinkManifest> result = service.getManifestsForTenants(List.of(tenant));

		assertTrue(result.contains(manifest));
		verify(repository, never()).findAll();
	}
}
