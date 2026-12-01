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
}
