// SPDX-License-Identifier: Apache-2.0
package varians;

import java.nio.file.*;
import java.util.*;

/**
 * Serializes native test evidence. Field names and versioned filenames are part of the contract
 * with installer/Resultats.html.
 */
final class RunBundle {
  static String quote(String s) {
    StringBuilder b = new StringBuilder("\"");
    for (char c : s.toCharArray()) {
      if (c == '\\' || c == '"') b.append('\\');
      if (c < 32) b.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
      else b.append(c);
    }
    return b.append('"').toString();
  }

  static String encode(
      String id,
      String log,
      String csv,
      String gesture,
      String network,
      boolean requested,
      boolean https) {
    if (!id.matches("[0-9]+")) throw new IllegalArgumentException("Identifiant invalide");
    return "{\"version\":\"0.36.0\",\"id\":"
        + quote(id)
        + ",\"dragRequested\":"
        + requested
        + ",\"httpsRequested\":"
        + https
        + ",\"test\":"
        + quote(log)
        + ",\"csv\":"
        + quote(csv)
        + ",\"gesture\":"
        + quote(gesture)
        + ",\"https\":"
        + quote(network)
        + "}\n";
  }

  static Path save(Path dir, String data) throws Exception {
    var values = (Map<?, ?>) Json.parse(data);
    String id = (String) values.get("id");
    if (!id.matches("[0-9]+")) throw new IllegalArgumentException("Identifiant invalide");
    Path result = dir.resolve("Retour-Varians-Oxygen-0.36.0-" + id + ".json");
    Path tmp = Files.createTempFile(dir, ".varians-", ".tmp");
    try {
      Files.writeString(tmp, data);
      Safety.flush(tmp);
      if (!Files.readString(tmp).equals(data)) throw new java.io.IOException("Échec de relecture");
      return Files.move(tmp, result);
    } finally {
      Files.deleteIfExists(tmp);
    }
  }
}
