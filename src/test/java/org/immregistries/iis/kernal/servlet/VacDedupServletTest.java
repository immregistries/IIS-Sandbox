package org.immregistries.iis.kernal.servlet;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import junit.framework.TestCase;

public class VacDedupServletTest extends TestCase {

  private static final String SCRIPT = "<script>alert(1)</script>";

  private static String post(Map<String, String> params) throws Exception {
    final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    final ServletOutputStream sos = new ServletOutputStream() {
      @Override
      public void write(int b) throws IOException {
        bytes.write(b);
      }

      @Override
      public boolean isReady() {
        return true;
      }

      @Override
      public void setWriteListener(WriteListener writeListener) {}
    };
    HttpServletRequest req = (HttpServletRequest) Proxy.newProxyInstance(
        VacDedupServletTest.class.getClassLoader(), new Class<?>[] {HttpServletRequest.class},
        (proxy, method, args) -> {
          if (method.getName().equals("getParameter")) {
            return params.get(args[0]);
          }
          return null;
        });
    HttpServletResponse resp = (HttpServletResponse) Proxy.newProxyInstance(
        VacDedupServletTest.class.getClassLoader(), new Class<?>[] {HttpServletResponse.class},
        (proxy, method, args) -> {
          if (method.getName().equals("getOutputStream")) {
            return sos;
          }
          return null;
        });
    new VacDedupServlet().doPost(req, resp);
    return bytes.toString("UTF-8");
  }

  private static void row(Map<String, String> p, int i, String date, String cvx, String mvx,
      String lot, String org) {
    p.put("date" + i, date);
    p.put("cvx" + i, cvx);
    p.put("mvx" + i, mvx);
    p.put("lot" + i, lot);
    p.put("org=" + i, org);
    p.put("source" + i, "");
  }

  private static String resultsTable(String html) {
    int start = html.indexOf("Results</h2>");
    assertTrue("results section missing", start >= 0);
    return html.substring(start);
  }

  public void testResultsTableEscapesSubmittedValues() throws Exception {
    Map<String, String> p = new HashMap<>();
    p.put(VacDedupServlet.PARAM_ACTION, VacDedupServlet.ACTION_SUBMIT);
    row(p, 0, "01/02/2020", "20" + SCRIPT, "MSD" + SCRIPT, "L1" + SCRIPT, "O1" + SCRIPT);
    row(p, 1, "01/02/2020", "20", "MSD", "L1", "O1");
    String html = post(p);
    String results = resultsTable(html);
    assertFalse("raw script tag in results", results.contains("<script"));
    assertTrue(results.contains("20&lt;script&gt;alert(1)&lt;/script&gt;"));
    assertTrue(results.contains("MSD&lt;script&gt;alert(1)&lt;/script&gt;"));
    assertTrue(results.contains("L1&lt;script&gt;alert(1)&lt;/script&gt;"));
    assertTrue(results.contains("O1&lt;script&gt;alert(1)&lt;/script&gt;"));
    assertFalse("raw script tag anywhere on page", html.contains("<script"));
  }

  public void testResultsTableKeepsPlainValues() throws Exception {
    Map<String, String> p = new HashMap<>();
    p.put(VacDedupServlet.PARAM_ACTION, VacDedupServlet.ACTION_SUBMIT);
    row(p, 0, "01/02/2020", "20", "MSD", "LOT42", "ORG7");
    row(p, 1, "03/04/2020", "20", "MSD", "LOT42", "ORG7");
    String results = resultsTable(post(p));
    assertTrue(results.contains("<td>01/02/2020</td>"));
    assertTrue(results.contains("<td>20</td>"));
    assertTrue(results.contains("<td>MSD</td>"));
    assertTrue(results.contains("<td>LOT42</td>"));
    assertTrue(results.contains("<td>ORG7</td>"));
    assertTrue(results.contains("<td>HISTORICAL</td>"));
  }

  public void testDateErrorMessageIsEscaped() throws Exception {
    Map<String, String> p = new HashMap<>();
    p.put(VacDedupServlet.PARAM_ACTION, VacDedupServlet.ACTION_SUBMIT);
    row(p, 0, "not-a-date", "20", "MSD", "L1", "O1");
    p.put("date0", "bad" + SCRIPT);
    String html = post(p);
    assertTrue(html, html.contains("Unrecognized date format: &#39;bad&lt;script&gt;alert(1)&lt;/script&gt;"));
    assertFalse("raw script tag in output", html.contains("<script"));
    assertTrue("page truncated after bad date", html.contains("</html>"));
    assertTrue("submitted row not redisplayed", html.contains("name=\"cvx0\" value=\"20\""));
  }
}
