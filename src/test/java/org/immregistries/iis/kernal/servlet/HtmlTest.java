package org.immregistries.iis.kernal.servlet;

import junit.framework.TestCase;

public class HtmlTest extends TestCase {

  public void testEscapesSpecialCharacters() {
    assertEquals("&amp;&lt;&gt;&quot;&#39;", Html.escape("&<>\"'"));
  }

  public void testNullIsEmpty() {
    assertEquals("", Html.escape(null));
  }

  public void testEmptyUnchanged() {
    assertEquals("", Html.escape(""));
  }

  public void testPlainTextUnchanged() {
    assertEquals("AbigaleAIRA", Html.escape("AbigaleAIRA"));
  }

  public void testHl7AmpersandIsEscaped() {
    assertEquals("MSH|^~\\&amp;|IIS", Html.escape("MSH|^~\\&|IIS"));
  }

  public void testTextareaBreakoutIsNeutralized() {
    String input = "</textarea><script>alert(1)</script>";
    String escaped = Html.escape(input);
    assertEquals("&lt;/textarea&gt;&lt;script&gt;alert(1)&lt;/script&gt;", escaped);
    assertFalse(escaped.contains("</textarea>"));
    assertFalse(escaped.contains("<script"));
  }

  public void testAttributeBreakoutIsNeutralized() {
    assertEquals("x&quot; onclick=alert(1) x=&quot;y",
        Html.escape("x\" onclick=alert(1) x=\"y"));
  }

  public void testHttpAndHttpsUrlsAreAccepted() {
    assertTrue(Html.isHttpOrHttpsUrl("http://example.com/fhir"));
    assertTrue(Html.isHttpOrHttpsUrl("https://example.com/fhir"));
    assertTrue(Html.isHttpOrHttpsUrl("  HTTPS://Example.COM/fhir "));
    assertTrue(Html.isHttpOrHttpsUrl("HTTP://example.com"));
  }

  public void testJavascriptAndDataUrlsAreRejected() {
    assertFalse(Html.isHttpOrHttpsUrl("javascript:alert(1)"));
    assertFalse(Html.isHttpOrHttpsUrl("data:text/html,<script>alert(1)</script>"));
    assertFalse(Html.isHttpOrHttpsUrl("JAVASCRIPT:alert(1)"));
    assertFalse(Html.isHttpOrHttpsUrl("  JavaScript:alert(1)"));
    assertFalse(Html.isHttpOrHttpsUrl("\tDATA:text/html,foo"));
    assertFalse(Html.isHttpOrHttpsUrl(null));
    assertFalse(Html.isHttpOrHttpsUrl(""));
    assertFalse(Html.isHttpOrHttpsUrl("https:example.com"));
    assertFalse(Html.isHttpOrHttpsUrl("//example.com/fhir"));
  }

  public void testAnchorUsesHrefOnlyForHttpOrHttps() {
    assertEquals("<a href=\"https://example.com/fhir\">https://example.com/fhir</a>",
        Html.anchor("https://example.com/fhir"));
    assertEquals("<a href=\"http://example.com/fhir\">http://example.com/fhir</a>",
        Html.anchor("http://example.com/fhir"));
    String hostile = "javascript:alert(1)";
    String rendered = Html.anchor(hostile);
    assertEquals(hostile, rendered);
    assertFalse(rendered.contains("href="));
    assertFalse(Html.anchor("data:text/html,<script>alert(1)</script>").contains("href="));
    assertEquals("javascript:alert(1)", Html.anchor("  JavaScript:alert(1)").trim().toLowerCase());
    assertFalse(Html.anchor("  JavaScript:alert(1)").contains("href="));
  }

  public void testAnchorEscapesAttributeBreakout() {
    assertEquals(
        "<a href=\"https://example.com/a?x=&quot;y\">https://example.com/a?x=&quot;y</a>",
        Html.anchor("https://example.com/a?x=\"y"));
  }
}
