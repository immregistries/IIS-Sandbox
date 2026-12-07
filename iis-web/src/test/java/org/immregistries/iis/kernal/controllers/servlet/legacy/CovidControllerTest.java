package org.immregistries.iis.kernal.controllers.servlet.legacy;

import org.junit.jupiter.api.Test;

import java.io.PrintWriter;
import java.io.StringWriter;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class CovidControllerTest {

  @Test
  void exportTextareaEscapesMarkupInStoredFields() {
    String export = "vax_event_id\trecip_first_name\n1\t</textarea><script>alert(1)</script>\n";
    String html = render(export);
    assertTrue(html.startsWith(
        "<textarea cols=\"80\" rows=\"30\" style=\"white-space: nowrap;  overflow: auto;\">"));
    assertTrue(html.contains("&lt;/textarea&gt;&lt;script&gt;alert(1)&lt;/script&gt;"));
    assertFalse(html.contains("</textarea><script>"));
    assertFalse(html.contains("<script"));
  }

  @Test
  void exportTextareaKeepsTabsAndPlainText() {
    String html = render("recip_id\trecip_first_name\n42\tAbigaleAIRA\n");
    assertTrue(html.contains("recip_id\trecip_first_name"));
    assertTrue(html.contains("42\tAbigaleAIRA"));
  }

  private static String render(String export) {
    StringWriter sw = new StringWriter();
    PrintWriter out = new PrintWriter(sw);
    CovidController.writeExportTextarea(out, export);
    out.flush();
    return sw.toString();
  }
}
