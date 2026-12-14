package org.immregistries.iis.kernal.servlet;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import junit.framework.TestCase;
import org.immregistries.iis.kernal.model.OrgAccess;

public class LabServletTest extends TestCase {

  static String render(Class<?> testClass, Object servlet, Map<String, String> params,
      Map<String, Object> sessionAttrs) throws Exception {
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
    HttpSession session = (HttpSession) Proxy.newProxyInstance(testClass.getClassLoader(),
        new Class<?>[] {HttpSession.class}, (proxy, method, args) -> {
          if (method.getName().equals("getAttribute")) {
            return sessionAttrs.get(args[0]);
          }
          return null;
        });
    HttpServletRequest req = (HttpServletRequest) Proxy.newProxyInstance(testClass.getClassLoader(),
        new Class<?>[] {HttpServletRequest.class}, (proxy, method, args) -> {
          if (method.getName().equals("getParameter")) {
            return params.get(args[0]);
          }
          if (method.getName().equals("getSession")) {
            return session;
          }
          return null;
        });
    HttpServletResponse resp = (HttpServletResponse) Proxy.newProxyInstance(
        testClass.getClassLoader(), new Class<?>[] {HttpServletResponse.class},
        (proxy, method, args) -> {
          if (method.getName().equals("getOutputStream")) {
            return sos;
          }
          return null;
        });
    java.lang.reflect.Method doGet = servlet.getClass().getDeclaredMethod("doGet",
        HttpServletRequest.class, HttpServletResponse.class);
    doGet.setAccessible(true);
    doGet.invoke(servlet, req, resp);
    return bytes.toString("UTF-8");
  }

  private static final String LAB_MESSAGE = ""
      + "MSH|^~\\&|STARLIMS|SPHL|WHO|CDC|20190422132236-0500||ORU^R01^ORU_R01|1312-2|T|2.5.1\r"
      + "PID|1||PID1^^^X^PI||DOE^JANE||19340726|F\r"
      + "OBR|1|A|B|94309-2^SARS-CoV-2 RNA^LN\r"
      + "OBX|1|CWE|94500-6^SARS-CoV-2 RNA^LN||260373001^Detected^SCT||||||F\r";

  public void testConvertedMessageConfirmationAndTextareasRender() throws Exception {
    Map<String, String> p = new HashMap<>();
    p.put(LabServlet.PARAM_ACTION, LabServlet.ACTION_CONVERT);
    p.put(LabServlet.PARAM_MESSAGE, LAB_MESSAGE + "NTE|1|L|</textarea><script>alert(1)</script>\r");
    String html = render(LabServletTest.class, new LabServlet(), p, new HashMap<String, Object>());
    assertTrue(html.contains("Found 1 SARS-CoV2 test(s)"));
    assertTrue(html.contains("name=\"" + LabServlet.PARAM_MESSAGE_VXU + "\""));
    assertFalse("raw script tag in output", html.contains("<script"));
    assertTrue(html.contains("&lt;/textarea&gt;&lt;script&gt;alert(1)&lt;/script&gt;"));
  }

  public void testErrorPathStaysEscaped() throws Exception {
    Map<String, String> p = new HashMap<>();
    p.put(LabServlet.PARAM_ACTION, LabServlet.ACTION_CONVERT);
    p.put(LabServlet.PARAM_MESSAGE, "hello <script>alert(1)</script>");
    String html = render(LabServletTest.class, new LabServlet(), p, new HashMap<String, Object>());
    assertTrue(html.contains("Does not appear to be HL7 message"));
    assertFalse("raw script tag in output", html.contains("<script"));
  }

}
