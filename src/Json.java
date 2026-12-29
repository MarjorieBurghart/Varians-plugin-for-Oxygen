// SPDX-License-Identifier: Apache-2.0
package varians;

import static varians.Project.require;

import java.util.*;
import java.util.regex.*;

/** Strict JSON subset reader for alignment caches. No duplicate keys. */
final class Json {
  private final String s;
  private int i;
  private static final Pattern NUMBER =
      Pattern.compile("-?(?:0|[1-9][0-9]*)(?:[.][0-9]+)?(?:[eE][+-]?[0-9]+)?");

  private Json(String text) {
    s = text;
  }

  static Object parse(String text) {
    var j = new Json(text);
    try {
      Object result = j.value(0);
      j.space();
      require(j.i == text.length(), Lang.t("oxygen.detail.jsonEnd"));
      return result;
    } catch (IllegalArgumentException error) {
      // Oxygen document coordinates count UTF-16 code units, not bytes.
      throw new IllegalArgumentException(Lang.t("oxygen.msg.jsonPosition") + " " + (j.i + 1)
          + " (UTF-16) · " + error.getMessage(), error);
    }
  }

  private char next() {
    require(i < s.length(), Lang.t("oxygen.detail.truncated"));
    return s.charAt(i++);
  }

  private char unicode() {
    int code = 0;
    for (int n = 0; n < 4; n++) {
      require(i < s.length(), Lang.t("oxygen.detail.unicode"));
      char digit = s.charAt(i);
      int value = Character.digit(digit, 16);
      require(digit <= 127 && value >= 0, Lang.t("oxygen.detail.unicode"));
      code = 16 * code + value;
      i++;
    }
    return (char) code;
  }

  void space() {
    while (i < s.length() && " \t\r\n".indexOf(s.charAt(i)) >= 0) i++;
  }

  boolean take(char c) {
    space();
    if (i >= s.length() || s.charAt(i) != c) return false;
    i++;
    return true;
  }

  String string() {
    require(take('"'), Lang.t("oxygen.detail.jsonString"));
    var b = new StringBuilder();
    boolean high = false;
    while (i < s.length()) {
      char c = next();
      if (c == '"') {
        require(!high, Lang.t("oxygen.detail.unicode"));
        return b.toString();
      }
      require(c >= 32, Lang.t("oxygen.detail.control"));
      if (c == '\\') {
        c = next();
        if (c == 'u') {
          c = unicode();
        } else {
          int k = "\"\\/bfnrt".indexOf(c);
          require(k >= 0, Lang.t("oxygen.detail.escape"));
          c = "\"\\/\b\f\n\r\t".charAt(k);
        }
      }
      require(high == Character.isLowSurrogate(c), Lang.t("oxygen.detail.unicode"));
      high = Character.isHighSurrogate(c);
      b.append(c);
    }
    throw new IllegalArgumentException(Lang.t("oxygen.detail.truncated"));
  }

  Object value(int depth) {
    require(depth < Safety.JSON_DEPTH, Lang.t("oxygen.detail.jsonDepth"));
    space();
    if (take('{')) {
      var m = new LinkedHashMap<String, Object>();
      if (!take('}')) {
        do {
          String key = string();
          require(!m.containsKey(key) && take(':'), Lang.t("oxygen.detail.jsonKey"));
          m.put(key, value(depth + 1));
        } while (take(','));
        require(take('}'), Lang.t("oxygen.detail.truncated"));
      }
      return m;
    }
    if (take('[')) {
      var a = new ArrayList<Object>();
      if (!take(']')) {
        do {
          a.add(value(depth + 1));
        } while (take(','));
        require(take(']'), Lang.t("oxygen.detail.truncated"));
      }
      return a;
    }
    require(i < s.length(), Lang.t("oxygen.detail.missingValue"));
    if (s.charAt(i) == '"') return string();
    if (s.startsWith("true", i)) {
      i += 4;
      return true;
    }
    if (s.startsWith("false", i)) {
      i += 5;
      return false;
    }
    if (s.startsWith("null", i)) {
      i += 4;
      return null;
    }
    var m = NUMBER.matcher(s).region(i, s.length());
    require(m.lookingAt(), Lang.t("oxygen.detail.invalidJson"));
    i = m.end();
    return new java.math.BigDecimal(m.group());
  }
}
