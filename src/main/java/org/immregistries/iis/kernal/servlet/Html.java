package org.immregistries.iis.kernal.servlet;

import java.util.Locale;

/**
 * Escapes text so it can be safely written into HTML body text or quoted
 * attribute values, and checks that a URL is safe to use as an href or src.
 */
public final class Html {

  private Html() {}

  /**
   * Returns an empty string when {@code s} is null. Ampersand, angle brackets,
   * double quote, and single quote are replaced with HTML character references.
   */
  public static String escape(String s) {
    if (s == null) {
      return "";
    }
    StringBuilder sb = new StringBuilder(s.length());
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      switch (c) {
        case '&':
          sb.append("&amp;");
          break;
        case '<':
          sb.append("&lt;");
          break;
        case '>':
          sb.append("&gt;");
          break;
        case '"':
          sb.append("&quot;");
          break;
        case '\'':
          sb.append("&#39;");
          break;
        default:
          sb.append(c);
      }
    }
    return sb.toString();
  }

  /**
   * True when {@code s}, ignoring leading and trailing whitespace, starts with
   * {@code http://} or {@code https://} without regard to case. Other schemes
   * (including javascript: and data:) return false.
   */
  public static boolean isHttpOrHttpsUrl(String s) {
    if (s == null) {
      return false;
    }
    String trimmed = s.trim();
    if (trimmed.length() < 7) {
      return false;
    }
    String lower = trimmed.toLowerCase(Locale.ROOT);
    return lower.startsWith("https://") || lower.startsWith("http://");
  }

  /**
   * Returns an escaped HTML anchor when {@code url} is an http or https URL.
   * Otherwise returns the escaped URL as plain text, with no href or src
   * attribute.
   */
  public static String anchor(String url) {
    String escaped = escape(url);
    if (isHttpOrHttpsUrl(url)) {
      return "<a href=\"" + escaped + "\">" + escaped + "</a>";
    }
    return escaped;
  }
}
