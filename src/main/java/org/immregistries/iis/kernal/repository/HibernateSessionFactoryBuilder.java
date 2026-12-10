package org.immregistries.iis.kernal.repository;

import org.hibernate.SessionFactory;
import org.hibernate.cfg.AnnotationConfiguration;
import org.hibernate.cfg.Configuration;

/**
 * Builds the Hibernate session factory from hibernate.cfg.xml on the classpath.
 * <p>
 * The database password is not stored in the repository. hibernate.cfg.xml carries the
 * placeholder ${ENV_IIS_MYSQL_PASSWORD}. When the environment variable
 * ENV_IIS_MYSQL_PASSWORD (or a JVM system property of the same name) is set, its value
 * replaces that placeholder. When it is not set, the password in hibernate.cfg.xml is
 * used as-is, so a deployment that writes the real password into its own build copy of
 * hibernate.cfg.xml keeps working without any environment change. Configurations that do
 * not point at MySQL (for example the H2 test configuration) are left unchanged.
 */
public final class HibernateSessionFactoryBuilder {

  public static final String PASSWORD_ENV = "ENV_IIS_MYSQL_PASSWORD";
  static final String PASSWORD_PLACEHOLDER = "${ENV_IIS_MYSQL_PASSWORD}";
  private static final String PASSWORD_PROPERTY = "hibernate.connection.password";

  private HibernateSessionFactoryBuilder() {
  }

  public static SessionFactory buildSessionFactory() {
    Configuration configuration = new AnnotationConfiguration().configure();
    applyEnvironmentPassword(configuration);
    return configuration.buildSessionFactory();
  }

  static void applyEnvironmentPassword(Configuration configuration) {
    String url = configuration.getProperty("hibernate.connection.url");
    if (url == null || !url.startsWith("jdbc:mysql")) {
      return;
    }
    String fromEnv = System.getenv(PASSWORD_ENV);
    if (fromEnv == null || fromEnv.isEmpty()) {
      fromEnv = System.getProperty(PASSWORD_ENV);
    }
    if (fromEnv != null && !fromEnv.isEmpty()) {
      configuration.setProperty(PASSWORD_PROPERTY, fromEnv);
      return;
    }
    String configured = configuration.getProperty(PASSWORD_PROPERTY);
    if (configured != null && configured.contains(PASSWORD_PLACEHOLDER)) {
      throw new IllegalStateException("The database password in hibernate.cfg.xml is the placeholder "
          + PASSWORD_PLACEHOLDER + ". Set the environment variable " + PASSWORD_ENV
          + " (or the JVM system property of the same name) before starting the application.");
    }
  }
}
