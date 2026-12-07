package org.immregistries.iis.kernal.controllers.servlet.util;

/**
 * Escapes text so it can be safely written into HTML body text or quoted
 * attribute values.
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
}
