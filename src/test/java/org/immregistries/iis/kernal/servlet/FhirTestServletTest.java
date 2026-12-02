package org.immregistries.iis.kernal.servlet;

import junit.framework.TestCase;

public class FhirTestServletTest extends TestCase {

  private static final String DEFAULT_URL =
      "https://informatics.immregistries.org/iis-sandbox/fhir/tenantId/";

  public void testSanitizeAcceptsHttpAndHttps() {
    assertEquals("http://example.com/fhir",
        FhirTestServlet.sanitizeBaseUrl("http://example.com/fhir"));
    assertEquals("https://example.com/fhir",
        FhirTestServlet.sanitizeBaseUrl("https://example.com/fhir"));
    assertEquals("HTTPS://Example.COM/fhir",
        FhirTestServlet.sanitizeBaseUrl("  HTTPS://Example.COM/fhir "));
  }

  public void testSanitizeRejectsJavascriptAndData() {
    assertNull(FhirTestServlet.sanitizeBaseUrl("javascript:alert(1)"));
    assertNull(FhirTestServlet.sanitizeBaseUrl("data:text/html,<script>alert(1)</script>"));
    assertNull(FhirTestServlet.sanitizeBaseUrl("JAVASCRIPT:alert(1)"));
    assertNull(FhirTestServlet.sanitizeBaseUrl("  JavaScript:alert(1)"));
    assertNull(FhirTestServlet.sanitizeBaseUrl("\tDATA:text/html,foo"));
    assertNull(FhirTestServlet.sanitizeBaseUrl("javascript:alert(1)//https://example.com"));
  }

  public void testSanitizeIgnoresNullBlankAndNonHttpSchemes() {
    assertNull(FhirTestServlet.sanitizeBaseUrl(null));
    assertNull(FhirTestServlet.sanitizeBaseUrl(""));
    assertNull(FhirTestServlet.sanitizeBaseUrl("   "));
    assertNull(FhirTestServlet.sanitizeBaseUrl("ftp://example.com/fhir"));
    assertNull(FhirTestServlet.sanitizeBaseUrl("file:///etc/passwd"));
    assertNull(FhirTestServlet.sanitizeBaseUrl("//example.com/fhir"));
  }

  public void testResolveFallsBackWhenRejected() {
    assertEquals(DEFAULT_URL,
        FhirTestServlet.resolveBaseUrl("javascript:alert(1)", DEFAULT_URL));
    assertEquals(DEFAULT_URL,
        FhirTestServlet.resolveBaseUrl("data:text/html,foo", DEFAULT_URL));
    assertEquals(DEFAULT_URL,
        FhirTestServlet.resolveBaseUrl("  JAVASCRIPT:alert(1)  ", DEFAULT_URL));
    assertEquals(DEFAULT_URL, FhirTestServlet.resolveBaseUrl(null, DEFAULT_URL));
    assertEquals(DEFAULT_URL, FhirTestServlet.resolveBaseUrl("  ", DEFAULT_URL));
    assertEquals("https://ok.example/fhir",
        FhirTestServlet.resolveBaseUrl("https://ok.example/fhir", DEFAULT_URL));
    assertEquals("http://ok.example/fhir",
        FhirTestServlet.resolveBaseUrl("  http://ok.example/fhir  ", DEFAULT_URL));
  }

  public void testRejectedUrlIsNotUsedAsHref() {
    String resolved = FhirTestServlet.resolveBaseUrl("javascript:alert(1)", DEFAULT_URL);
    String html = Html.anchor(resolved);
    assertTrue(html.contains("href=\"https://informatics.immregistries.org/iis-sandbox/fhir/tenantId/\""));
    assertFalse(html.contains("javascript:"));
    assertFalse(Html.anchor("javascript:alert(1)").contains("href="));
  }
}
