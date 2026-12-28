// SPDX-License-Identifier: Apache-2.0
package varians;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.UUID;
import java.util.prefs.Preferences;

/** Remembers witness selection and zoom independently of the shared scholarly edition. */
final class DisplayPrefs {
  static final String ROOT = "/org/varians/oxygen/display/v1";

  record State(String witness, boolean follow, double zoom, boolean automatic) {}

  private final String key;

  DisplayPrefs(Path edition, int slot) {
    key =
        UUID.nameUUIDFromBytes(
                edition
                    .toAbsolutePath()
                    .normalize()
                    .toUri()
                    .toString()
                    .getBytes(StandardCharsets.UTF_8))
            + "/"
            + slot;
  }

  private Preferences node() {
    return Preferences.userRoot().node(ROOT).node(key);
  }

  State read() {
    try {
      var p = node();
      boolean auto = p.getBoolean("autoLines", true);
      double zoom = auto ? 1 : p.getDouble("zoom", 1);
      return new State(
          p.get("witness", null),
          p.getBoolean("follow", true),
          zoom >= .25 && zoom <= 32 ? zoom : 1,
          auto);
    } catch (RuntimeException failure) {
      return new State(null, true, 1, true);
    }
  }

  void save(String witness, boolean follow, double zoom, boolean automatic) {
    try {
      var p = node();
      if (witness != null) p.put("witness", witness);
      p.putBoolean("autoLines", automatic);
      p.putBoolean("follow", follow);
      p.putDouble("zoom", zoom);
    } catch (RuntimeException ignored) {
    }
  }
}
