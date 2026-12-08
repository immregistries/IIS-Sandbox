package org.immregistries.iis.kernal.servlet;

import java.io.PrintWriter;
import java.io.StringWriter;
import junit.framework.TestCase;

public class CovidServletTest extends TestCase {

  public void testExportTextareaEscapesMarkupInStoredFields() {
    String export = "vax_event_id\trecip_first_name\n1\t</textarea><script>alert(1)</script>\n";
    String html = render(export);
    assertTrue(html.startsWith(
        "<textarea cols=\"80\" rows=\"30\" style=\"white-space: nowrap;  overflow: auto;\">"));
    assertTrue(html.endsWith("</textarea>\n") || html.endsWith("</textarea>\r\n"));
    assertTrue(html.contains("&lt;/textarea&gt;&lt;script&gt;alert(1)&lt;/script&gt;"));
    assertFalse(html.contains("</textarea><script>"));
    assertFalse(html.contains("<script"));
  }

  public void testExportTextareaKeepsTabsAndPlainText() {
    String export = "recip_id\trecip_first_name\n42\tAbigaleAIRA\n";
    String html = render(export);
    assertTrue(html.contains("recip_id\trecip_first_name"));
    assertTrue(html.contains("42\tAbigaleAIRA"));
  }

  public void testExportTextareaEscapesAmpersand() {
    String html = render("A & B");
    assertTrue(html.contains("A &amp; B"));
    assertFalse(html.contains("A & B"));
  }

  public void testExportTextareaTreatsNullAsEmpty() {
    String html = render(null);
    assertTrue(html.contains("><"));
    assertFalse(html.contains("null"));
  }

  private static String render(String export) {
    StringWriter sw = new StringWriter();
    PrintWriter out = new PrintWriter(sw);
    CovidServlet.writeExportTextarea(out, export);
    out.flush();
    return sw.toString();
  }
}
