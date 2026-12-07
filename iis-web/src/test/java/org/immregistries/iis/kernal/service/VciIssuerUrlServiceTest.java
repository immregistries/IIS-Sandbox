package org.immregistries.iis.kernal.service;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The VCI demo issuer comes from configuration, or from the request when nothing is configured, never from a
 * hard-coded host.
 */
class VciIssuerUrlServiceTest {

	@Test
	void configuredIssuerIsUsed() {
		VciIssuerUrlService service = new VciIssuerUrlService(" https://issuer.example.org/issuer ");
		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/iis/vciDemo");
		request.setScheme("https");
		request.setServerName("fitstest.example.org");
		request.setServerPort(443);
		request.setContextPath("/iis");

		assertEquals("https://issuer.example.org/issuer", service.getIssuerUrl(request));
	}

	@Test
	void blankIssuerIsDerivedFromTheRequest() {
		VciIssuerUrlService service = new VciIssuerUrlService("");
		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/iis/vciDemo");
		request.setScheme("https");
		request.setServerName("fitstest.example.org");
		request.setServerPort(443);
		request.setContextPath("/iis");

		assertEquals("https://fitstest.example.org/iis/issuer", service.getIssuerUrl(request));
	}

	@Test
	void derivedIssuerKeepsANonDefaultPortAndDropsTheQuery() {
		VciIssuerUrlService service = new VciIssuerUrlService(null);
		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/vciDemo");
		request.setScheme("http");
		request.setServerName("localhost");
		request.setServerPort(8080);
		request.setContextPath("");
		request.setQueryString("conversionStep=verifiableCredential");

		assertEquals("http://localhost:8080/issuer", service.getIssuerUrl(request));
	}
}
