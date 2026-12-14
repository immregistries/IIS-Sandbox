package org.immregistries.iis.kernal.servlet;

import java.util.HashMap;
import java.util.Map;
import junit.framework.TestCase;
import org.immregistries.iis.kernal.model.OrgAccess;

public class VXUDownloadFormServletTest extends TestCase {

  private static String get(Map<String, String> params) throws Exception {
    Map<String, Object> attrs = new HashMap<>();
    attrs.put("orgAccess", new OrgAccess());
    return LabServletTest.render(VXUDownloadFormServletTest.class, new VXUDownloadFormServlet(),
        params, attrs);
  }

  public void testDateErrorIsShown() throws Exception {
    Map<String, String> p = new HashMap<>();
    p.put(VXUDownloadGenerator.PARAM_DATE_START, "not-a-date<script>alert(1)</script>");
    String html = get(p);
    assertTrue(html.contains("<p>Start date is unparsable</p>"));
    assertFalse("raw script tag in output", html.contains("<script"));
    assertTrue(html.contains("not-a-date&lt;script&gt;alert(1)&lt;/script&gt;"));
  }

  public void testGeneratorStatusIsShown() throws Exception {
    String html = get(new HashMap<String, String>());
    assertTrue(html.contains("<h2>Generator Status</h2>"));
    assertTrue(html.contains("<p>Initialized "));
  }
}
