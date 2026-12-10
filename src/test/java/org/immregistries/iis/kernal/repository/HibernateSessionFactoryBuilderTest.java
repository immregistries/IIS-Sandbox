package org.immregistries.iis.kernal.repository;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import java.util.Properties;

import org.hibernate.cfg.Configuration;
import org.junit.Test;

public class HibernateSessionFactoryBuilderTest {

  private static final String PLACEHOLDER = HibernateSessionFactoryBuilder.PASSWORD_PLACEHOLDER;

  private static Configuration config(String url, String password) {
    Configuration c = new Configuration();
    Properties p = new Properties();
    p.setProperty("hibernate.connection.url", url);
    if (password != null) {
      p.setProperty("hibernate.connection.password", password);
    }
    c.addProperties(p);
    return c;
  }

  @Test
  public void placeholderWithoutEnvironmentFailsWithClearMessage() {
    Configuration c = config("jdbc:mysql://localhost/iis", PLACEHOLDER);
    try {
      HibernateSessionFactoryBuilder.applyEnvironmentPassword(c);
      fail("expected IllegalStateException");
    } catch (IllegalStateException e) {
      // expected
    }
  }

  @Test
  public void passwordWrittenIntoBuildCopyIsKept() {
    Configuration c = config("jdbc:mysql://localhost/iis", "build-copy-value");
    HibernateSessionFactoryBuilder.applyEnvironmentPassword(c);
    assertEquals("build-copy-value", c.getProperty("hibernate.connection.password"));
  }

  @Test
  public void nonMysqlConfigurationIsLeftAlone() {
    Configuration c = config("jdbc:h2:mem:test;MODE=LEGACY", PLACEHOLDER);
    HibernateSessionFactoryBuilder.applyEnvironmentPassword(c);
    assertEquals(PLACEHOLDER, c.getProperty("hibernate.connection.password"));
  }
}
