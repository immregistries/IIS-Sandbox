package org.immregistries.iis.kernal.web.exception;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.context.request.ServletWebRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A REST endpoint that requires the request tenant, reached without one, answers 401 rather
 * than 500. Other request binding problems keep the previous 500 behaviour.
 */
class GlobalExceptionHandlerTenantTest {

	private final GlobalExceptionHandler handler = new GlobalExceptionHandler();
	private final ServletWebRequest request = new ServletWebRequest(new MockHttpServletRequest());

	@Test
	void missingTenantAttributeIsUnauthorized() {
		ServletRequestBindingException ex =
				new ServletRequestBindingException("Missing request attribute 'reqTenant' of type Tenant");

		ResponseEntity<GlobalExceptionHandler.ErrorResponse> response = handler.handleBindingException(ex, request);

		assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
		assertEquals(401, response.getBody().getCode());
	}

	@Test
	void otherBindingProblemsStayServerError() {
		ServletRequestBindingException ex =
				new ServletRequestBindingException("Missing request header 'X-Something'");

		ResponseEntity<GlobalExceptionHandler.ErrorResponse> response = handler.handleBindingException(ex, request);

		assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
	}
}
