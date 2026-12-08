package org.immregistries.iis.kernal.security;

import org.immregistries.iis.kernal.persisted.entities.Tenant;
import org.immregistries.iis.kernal.persisted.entities.UserAccess;
import org.immregistries.iis.kernal.persisted.repository.TenantRepository;
import org.immregistries.iis.kernal.services.PartitionCreationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tenant lookup must never create a tenant for a caller with no authenticated user, and must
 * not fail with a NullPointerException on tenant rows that have no owner.
 */
class TenantAuthServiceAnonymousTest {

	private TenantAuthService service;
	private TenantRepository tenantRepository;
	private PartitionCreationService partitionCreationService;

	@BeforeEach
	void setUp() {
		service = new TenantAuthService();
		tenantRepository = mock(TenantRepository.class);
		partitionCreationService = mock(PartitionCreationService.class);
		ReflectionTestUtils.setField(service, "tenantRepository", tenantRepository);
		ReflectionTestUtils.setField(service, "partitionCreationService", partitionCreationService);
	}

	private static UserAccess user(int id, String name) {
		UserAccess userAccess = new UserAccess();
		userAccess.setUserAccessId(id);
		userAccess.setAccessName(name);
		return userAccess;
	}

	private static Tenant tenant(String name, UserAccess owner) {
		Tenant tenant = new Tenant();
		tenant.setOrganizationName(name);
		tenant.setUserAccess(owner);
		return tenant;
	}

	@Test
	void anonymousRequestForUnknownTenantCreatesNothing() {
		when(tenantRepository.findByOrganizationName("newtenant")).thenReturn(Optional.empty());

		assertNull(service.authenticateTenant((UserAccess) null, "newtenant"));

		verify(tenantRepository, never()).save(any(Tenant.class));
		verify(tenantRepository, never()).findByOrganizationName(anyString());
		verify(partitionCreationService, never()).getOrCreatePartitionId(anyString());
	}

	@Test
	void anonymousRequestForExistingTenantGetsNoTenant() {
		Tenant existing = tenant("owned", user(7, "owner"));
		when(tenantRepository.findByOrganizationName("owned")).thenReturn(Optional.of(existing));

		assertNull(service.authenticateTenant((UserAccess) null, "owned"));

		verify(tenantRepository, never()).save(any(Tenant.class));
	}

	@Test
	void anonymousRequestForGithubPrefixedNameDoesNotThrow() {
		assertNull(service.authenticateTenant((UserAccess) null, "github-someone"));
		verify(tenantRepository, never()).save(any(Tenant.class));
	}

	@Test
	void authenticatedUserStillGetsNewTenantCreated() {
		UserAccess alice = user(1, "alice");
		when(tenantRepository.findByOrganizationName("alice-clinic")).thenReturn(Optional.empty());
		when(tenantRepository.save(any(Tenant.class))).thenAnswer(invocation -> invocation.getArgument(0));

		Tenant result = service.authenticateTenant(alice, "alice-clinic");

		assertSame(alice, result.getUserAccess());
		verify(tenantRepository).save(any(Tenant.class));
		verify(partitionCreationService).getOrCreatePartitionId("alice-clinic");
	}

	@Test
	void ownerGetsOwnExistingTenant() {
		UserAccess alice = user(1, "alice");
		Tenant existing = tenant("alice-clinic", alice);
		when(tenantRepository.findByOrganizationName("alice-clinic")).thenReturn(Optional.of(existing));

		assertSame(existing, service.authenticateTenant(alice, "alice-clinic"));
		verify(tenantRepository, never()).save(any(Tenant.class));
	}

	@Test
	void otherUserDoesNotGetSomeoneElsesTenant() {
		Tenant existing = tenant("alice-clinic", user(1, "alice"));
		when(tenantRepository.findByOrganizationName("alice-clinic")).thenReturn(Optional.of(existing));

		assertNull(service.authenticateTenant(user(2, "bob"), "alice-clinic"));
	}

	@Test
	void ownerlessTenantIsNotHandedToAuthenticatedUser() {
		Tenant ownerless = tenant("leftover", null);
		when(tenantRepository.findByOrganizationName("leftover")).thenReturn(Optional.of(ownerless));

		assertNull(service.authenticateTenant(user(2, "bob"), "leftover"));
		verify(tenantRepository, never()).save(any(Tenant.class));
	}

	@Test
	void tenantByIdUnknownOrOwnerlessReturnsNull() {
		when(tenantRepository.findById(99)).thenReturn(Optional.empty());
		assertNull(service.authenticateTenant(user(1, "alice"), 99));

		when(tenantRepository.findById(53)).thenReturn(Optional.of(tenant("leftover", null)));
		assertNull(service.authenticateTenant(user(1, "alice"), 53));
	}

	@Test
	void passcodeLookupOnOwnerlessTenantIsRejectedNotNullPointer() {
		when(tenantRepository.findByOrganizationName("leftover")).thenReturn(Optional.of(tenant("leftover", null)));
		when(tenantRepository.findById(53)).thenReturn(Optional.of(tenant("leftover", null)));

		assertThrows(ca.uhn.fhir.rest.server.exceptions.AuthenticationException.class,
				() -> service.authenticateTenantNoUsername("leftover", "passcode"));
		assertThrows(ca.uhn.fhir.rest.server.exceptions.AuthenticationException.class,
				() -> service.authenticateTenantNoUsername(53, "passcode"));
	}
}
