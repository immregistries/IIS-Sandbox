package org.immregistries.iis.kernal.controllers.servlet.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

public class HtmlTest {

  @Test
  void escapesSpecialCharacters() {
    assertEquals("&amp;&lt;&gt;&quot;&#39;", Html.escape("&<>\"'"));
  }

  @Test
  void nullIsEmpty() {
    assertEquals("", Html.escape(null));
  }

  @Test
  void textareaBreakoutIsNeutralized() {
    String escaped = Html.escape("</textarea><script>alert(1)</script>");
    assertEquals("&lt;/textarea&gt;&lt;script&gt;alert(1)&lt;/script&gt;", escaped);
    assertFalse(escaped.contains("</textarea>"));
    assertFalse(escaped.contains("<script"));
  }
}
