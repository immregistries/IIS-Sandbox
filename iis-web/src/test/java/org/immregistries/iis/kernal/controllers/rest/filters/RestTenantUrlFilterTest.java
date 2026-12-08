package org.immregistries.iis.kernal.controllers.rest.filters;

import jakarta.servlet.FilterChain;
import org.immregistries.iis.kernal.IisRequestAttribute;
import org.immregistries.iis.kernal.persisted.entities.Tenant;
import org.immregistries.iis.kernal.persisted.entities.UserAccess;
import org.immregistries.iis.kernal.security.RequestTenantUtil;
import org.immregistries.iis.kernal.security.TenantAuthService;
import org.immregistries.iis.kernal.security.UserAccessUtil;
import org.immregistries.iis.kernal.services.api.IDeployedApiUrlService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The REST tenant filter resolves the tenant for /rest/tenant/{name}/... and always continues
 * the chain exactly once.
 */
class RestTenantUrlFilterTest {

	private RestTenantUrlFilter filter;
	private TenantAuthService tenantAuthService;
	private UserAccessUtil userAccessUtil;

	@BeforeEach
	void setUp() {
		IDeployedApiUrlService deployedApiUrlService = mock(IDeployedApiUrlService.class);
		when(deployedApiUrlService.getContextPath()).thenReturn("/iis");
		filter = new RestTenantUrlFilter(deployedApiUrlService);
		tenantAuthService = mock(TenantAuthService.class);
		userAccessUtil = mock(UserAccessUtil.class);
		RequestTenantUtil requestTenantUtil = new RequestTenantUtil();
		ReflectionTestUtils.setField(filter, "tenantAuthService", tenantAuthService);
		ReflectionTestUtils.setField(filter, "userAccessUtil", userAccessUtil);
		ReflectionTestUtils.setField(filter, "requestTenantUtil", requestTenantUtil);
	}

	private static MockHttpServletRequest request(String uri) {
		MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
		request.setRequestURI(uri);
		return request;
	}

	@Test
	void anonymousRequestLeavesTenantUnset() throws Exception {
		when(userAccessUtil.getUserAccess()).thenReturn(null);
		when(tenantAuthService.authenticateTenant((UserAccess) null, "newtenant")).thenReturn(null);
		MockHttpServletRequest request = request("/iis/rest/tenant/newtenant/patient");
		FilterChain chain = mock(FilterChain.class);

		filter.doFilter(request, new MockHttpServletResponse(), chain);

		assertNull(request.getAttribute(IisRequestAttribute.TENANT_REQUEST_ATTRIBUTE));
		verify(chain, times(1)).doFilter(any(), any());
	}

	@Test
	void loggedInOwnerGetsTenantOnRequest() throws Exception {
		UserAccess alice = new UserAccess();
		Tenant tenant = new Tenant();
		tenant.setOrganizationName("alice");
		tenant.setUserAccess(alice);
		when(userAccessUtil.getUserAccess()).thenReturn(alice);
		when(tenantAuthService.authenticateTenant(alice, "alice")).thenReturn(tenant);
		MockHttpServletRequest request = request("/iis/rest/tenant/alice/patient");
		FilterChain chain = mock(FilterChain.class);

		filter.doFilter(request, new MockHttpServletResponse(), chain);

		assertSame(tenant, request.getAttribute(IisRequestAttribute.TENANT_REQUEST_ATTRIBUTE));
		verify(chain, times(1)).doFilter(any(), any());
	}

	@Test
	void manifestPathContinuesChainOnceWhenTenantAuthFails() throws Exception {
		when(userAccessUtil.getUserAccess()).thenReturn(null);
		when(tenantAuthService.authenticateTenant(nullable(UserAccess.class), anyString())).thenThrow(new RuntimeException("nope"));
		MockHttpServletRequest request = request("/iis/rest/tenant/bob/patient-manifest/patient");
		FilterChain chain = mock(FilterChain.class);

		filter.doFilter(request, new MockHttpServletResponse(), chain);

		verify(chain, times(1)).doFilter(any(), any());
	}

	@Test
	void nonTenantRestPathIsUntouched() throws Exception {
		MockHttpServletRequest request = request("/iis/rest/soap");
		FilterChain chain = mock(FilterChain.class);

		filter.doFilter(request, new MockHttpServletResponse(), chain);

		verify(tenantAuthService, never()).authenticateTenant(nullable(UserAccess.class), anyString());
		verify(chain, times(1)).doFilter(any(), any());
		assertEquals(null, request.getAttribute(IisRequestAttribute.TENANT_REQUEST_ATTRIBUTE));
	}
}
