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

public class FitsServletTest extends TestCase {

  private static final String SCRIPT = "<script>alert(1)</script>";

  /** RSP whose echoed values (event CVX, evaluated CVX, dose number, validity) carry markup. */
  private static final String HOSTILE_RSP = ""
      + "MSH|^~\\&|AL-IIS|AL-IIS|1270|9250|20180824122409-0600||RSP^K11^RSP_K11|20180824122409|P|2.5.1|||NE|NE|||||Z42^CDCPHINVS\r"
      + "MSA|AA|vXj-QA.2.1.2-D\r"
      + "QAK|37374859|OK|Z44^Request Evaluated History and Forecast^CDCPHINVS\r"
      + "QPD|Z44^Request Evaluated History and Forecast^CDCPHINVS|37374859|F59N60716^^^AIRA^MR|Glasscock^Aba^Yungara^^^^L||20140812|F|317 York Ave^^Webster^MI^48130|\r"
      + "PID|1||F59N60716^^^AIRA^MR~14163941^^^ALA^SR||GLASSCOCK^ABA^^^^^U||20140812|F|||\r"
      + "ORC|RE||20180824^AL-IIS|\r"
      + "RXA|0|1|20150823|20150823|<svg/>^MMRV^CVX|999|||01^Historical^NIP001|||||||||||CP|A|\r"
      + "OBX|1|CE|30956-7^vaccine type^LN|1|<img>^MMR^CVX||||||F|\r"
      + "OBX|2|NM|30973-2^Dose number in series^LN|1|<b>|NA^NA^HL70353|||||F|\r"
      + "OBX|3|ID|59781-5^Dose Validity^LN|1|<i>||||||F|\r"
      + "ORC|RE||9999^AL-IIS|\r"
      + "RXA|0|1|20180824|20180824|998^No vaccine administered^CVX|999||||||||||||||NA|A|\r"
      + "OBX|1|CE|30979-9^Vaccine due next^LN|1|10^IPV^CVX||||||F|||20180824|\r";

  private static String get(Map<String, String> params) throws Exception {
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
        FitsServletTest.class.getClassLoader(), new Class<?>[] {HttpServletRequest.class},
        (proxy, method, args) -> {
          if (method.getName().equals("getParameter")) {
            return params.get(args[0]);
          }
          return null;
        });
    HttpServletResponse resp = (HttpServletResponse) Proxy.newProxyInstance(
        FitsServletTest.class.getClassLoader(), new Class<?>[] {HttpServletResponse.class},
        (proxy, method, args) -> {
          if (method.getName().equals("getOutputStream")) {
            return sos;
          }
          return null;
        });
    new FitsServlet().doGet(req, resp);
    return bytes.toString("UTF-8");
  }

  public void testForecastPreEscapesValuesFromPostedRsp() throws Exception {
    Map<String, String> params = new HashMap<>();
    params.put(FitsServlet.RSP_MESSAGE, HOSTILE_RSP);
    String html = get(params);
    assertTrue(html.contains("VACCINE EVALUATION"));
    assertTrue("event CVX not escaped", html.contains("&lt;svg/&gt;"));
    assertFalse("raw event CVX in output", html.contains("<svg/>"));
    assertFalse("raw evaluated CVX in output", html.contains("<img>"));
    assertFalse("raw dose number in output", html.contains("<b>"));
    assertFalse("raw dose validity in output", html.contains("<i>"));
  }

  public void testRenderForecastTextIsPlainText() throws Exception {
    org.immregistries.vfa.connect.model.TestCase testCase =
        org.immregistries.vfa.connect.IISConnector.recreateTestCase(HOSTILE_RSP);
    java.util.List<org.immregistries.vfa.connect.model.ForecastActual> forecastActualList =
        new java.util.ArrayList<>();
    String text = FitsServlet.renderForecastText(forecastActualList, testCase);
    assertTrue(text.contains("VACCINE EVALUATION"));
    assertTrue(text.contains("<svg/>"));
    assertEquals("&lt;svg/&gt;", Html.escape("<svg/>"));
  }

  public void testMessageNameIsEscapedInJUnitSection() throws Exception {
    Map<String, String> params = new HashMap<>();
    params.put(FitsServlet.RSP_MESSAGE, HOSTILE_RSP);
    params.put(FitsServlet.MESSAGE_NAME, "x</h3>" + SCRIPT);
    String html = get(params);
    assertTrue(html.contains("JUnit test for x&lt;/h3&gt;&lt;script&gt;alert(1)&lt;/script&gt;"));
    assertFalse("raw script tag in output", html.contains("<script"));
  }

  public void testRspLinesAreEscapedInJUnitSource() throws Exception {
    Map<String, String> params = new HashMap<>();
    params.put(FitsServlet.RSP_MESSAGE, HOSTILE_RSP.replace("QAK|37374859", "QAK|" + SCRIPT));
    String html = get(params);
    assertFalse("raw script tag in output", html.contains("<script"));
    assertTrue(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;"));
  }

  public void testGeneratedSourceStillShowsGenerics() throws Exception {
    Map<String, String> params = new HashMap<>();
    params.put(FitsServlet.RSP_MESSAGE, HOSTILE_RSP);
    String html = get(params);
    assertTrue(html.contains("List&lt;ForecastActual&gt; forecastActualList = new ArrayList&lt;ForecastActual&gt;();"));
    assertFalse(html.contains("&amp;lt;"));
  }

  public void testCodeMapAndAdminLabelTablesStillRender() throws Exception {
    Map<String, String> params = new HashMap<>();
    params.put(FitsServlet.RSP_MESSAGE, HOSTILE_RSP);
    String html = get(params);
    assertTrue(html.contains("<caption>Forecast Codes Map</caption>"));
    assertTrue(html.contains("<caption>Vaccine Groups Represented</caption>"));
    assertTrue(html.contains("<caption>Evaluation Status Mapping</caption>"));
    assertTrue(html.contains("Example RSPs"));
    assertFalse("double-escaped output", html.contains("&amp;lt;") || html.contains("&amp;amp;"));
  }
}
