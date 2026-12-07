package org.immregistries.iis.kernal.controllers.servlet.legacy;

import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class VciServletTest {

  @Test
  void fhirMapsAreNotControllerInstanceFields() {
    for (Field field : VciServlet.class.getDeclaredFields()) {
      if (Modifier.isStatic(field.getModifiers())) {
        continue;
      }
      String name = field.getName();
      assertFalse("fhirPatient".equals(name),
          "fhirPatient must not be a controller instance field");
      assertFalse("fhirImm".equals(name),
          "fhirImm must not be a controller instance field");
    }
  }

  @Test
  void sessionMapsAreIsolatedPerSession() {
    MapHttpSession sessionA = new MapHttpSession();
    MapHttpSession sessionB = new MapHttpSession();

    Map<String, Object> patientA = new HashMap<>();
    patientA.put("birthDate", "2017-03-17");
    Map<String, Object> immA = new HashMap<>();
    immA.put("lotNumber", "U1747GW");
    VciServlet.storeFhirResources(sessionA, patientA, immA);

    Map<String, Object> patientB = new HashMap<>();
    patientB.put("birthDate", "2020-01-01");
    Map<String, Object> immB = new HashMap<>();
    immB.put("lotNumber", "OTHERLOT");
    VciServlet.storeFhirResources(sessionB, patientB, immB);

    assertEquals("2017-03-17", VciServlet.getFhirPatient(sessionA).get("birthDate"));
    assertEquals("U1747GW", VciServlet.getFhirImm(sessionA).get("lotNumber"));
    assertEquals("2020-01-01", VciServlet.getFhirPatient(sessionB).get("birthDate"));
    assertEquals("OTHERLOT", VciServlet.getFhirImm(sessionB).get("lotNumber"));
  }

  @Test
  void missingSessionMapsAreEmpty() {
    MapHttpSession session = new MapHttpSession();
    assertTrue(VciServlet.getFhirPatient(session).isEmpty());
    assertTrue(VciServlet.getFhirImm(session).isEmpty());
  }

  private static final class MapHttpSession implements HttpSession {
    private final Map<String, Object> values = new HashMap<>();

    @Override
    public Object getAttribute(String name) {
      return values.get(name);
    }

    @Override
    public void setAttribute(String name, Object value) {
      values.put(name, value);
    }

    @Override
    public void removeAttribute(String name) {
      values.remove(name);
    }

    @Override
    public Enumeration<String> getAttributeNames() {
      return Collections.enumeration(values.keySet());
    }

    @Override
    public long getCreationTime() {
      return 0;
    }

    @Override
    public String getId() {
      return "test";
    }

    @Override
    public long getLastAccessedTime() {
      return 0;
    }

    @Override
    public jakarta.servlet.ServletContext getServletContext() {
      return null;
    }

    @Override
    public void setMaxInactiveInterval(int interval) {
    }

    @Override
    public int getMaxInactiveInterval() {
      return 0;
    }

    @Override
    public void invalidate() {
      values.clear();
    }

    @Override
    public boolean isNew() {
      return false;
    }
  }
}
