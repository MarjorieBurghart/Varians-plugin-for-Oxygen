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
    Object result = j.value(0);
    j.space();
    require(j.i == text.length(), "Fin JSON invalide");
    return result;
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
    require(take('"'), "Chaîne attendue");
    var b = new StringBuilder();
    while (i < s.length()) {
      char c = s.charAt(i++);
      if (c == '"') return b.toString();
      require(c >= 32, "Contrôle JSON");
      if (c == '\\') {
        c = s.charAt(i++);
        if (c == 'u') {
          c = (char) Integer.parseInt(s.substring(i, i + 4), 16);
          i += 4;
        } else {
          int k = "\"\\/bfnrt".indexOf(c);
          require(k >= 0, "Échappement invalide");
          c = "\"\\/\b\f\n\r\t".charAt(k);
        }
      }
      b.append(c);
    }
    throw new IllegalArgumentException("Chaîne incomplète");
  }

  Object value(int depth) {
    require(depth < Safety.JSON_DEPTH, "JSON trop profond");
    space();
    if (take('{')) {
      var m = new LinkedHashMap<String, Object>();
      if (!take('}')) {
        do {
          String key = string();
          require(!m.containsKey(key) && take(':'), "Clé JSON ambiguë");
          m.put(key, value(depth + 1));
        } while (take(','));
        require(take('}'), "Objet incomplet");
      }
      return m;
    }
    if (take('[')) {
      var a = new ArrayList<Object>();
      if (!take(']')) {
        do {
          a.add(value(depth + 1));
        } while (take(','));
        require(take(']'), "Tableau incomplet");
      }
      return a;
    }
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
    require(m.lookingAt(), "Valeur JSON invalide à " + i);
    i = m.end();
    return new java.math.BigDecimal(m.group());
  }
}
