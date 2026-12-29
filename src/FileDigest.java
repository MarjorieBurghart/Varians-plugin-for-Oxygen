// SPDX-License-Identifier: Apache-2.0
package varians;

import java.nio.file.*;
import java.util.HexFormat;
import java.security.MessageDigest;

final class FileDigest {
  private FileDigest() {}

  /** Fingerprint the original bytes to detect concurrent edits. */
  public static String hash(Path path) throws Exception {
    var digest = MessageDigest.getInstance("SHA-256");
    try (var in = Files.newInputStream(path)) {
      byte[] buf = new byte[65536];
      for (int n; (n = in.read(buf)) != -1; ) digest.update(buf, 0, n);
    }
    return HexFormat.of().formatHex(digest.digest());
  }
}
