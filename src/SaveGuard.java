// SPDX-License-Identifier: Apache-2.0
package varians;

import java.io.*;
import java.nio.file.*;
import java.util.UUID;

final class SaveGuard {
  private SaveGuard() {}

  /** Read-only triage. Derive a sibling name from a UUID, never a path supplied by a marker. */
  static String status(Path project) {
    Path marker = project.resolveSibling(".varians-oxygen.lock");
    if (Files.notExists(marker, LinkOption.NOFOLLOW_LINKS)) return "";
    String warning =
        Lang.t("oxygen.msg.locked");
    try {
      if (!Files.isRegularFile(marker, LinkOption.NOFOLLOW_LINKS)) return warning;
      var fields = Safety.text(marker, 256).split("\n");
      if (fields.length != 3
          || !fields[0].equals("Varians-save-v1")
          || !fields[2].matches("[0-9a-f]{64}")) return warning;
      String id = UUID.fromString(fields[1]).toString();
      Path backup = project.resolveSibling(project.getFileName() + "." + id + ".bak");
      if (!Files.isRegularFile(backup, LinkOption.NOFOLLOW_LINKS)
          || !fields[2].equals(FileDigest.hash(backup)))
        return warning + " " + Lang.t("oxygen.msg.unconfirmed");
      boolean same =
          Files.isRegularFile(project, LinkOption.NOFOLLOW_LINKS)
              && fields[2].equals(FileDigest.hash(project));
      return warning
          + " " + Lang.t("oxygen.msg.verified") + " · "
          + backup.getFileName()
          + (same ? " · " + Lang.t("oxygen.msg.unchanged") : " · " + Lang.t("oxygen.msg.compare"));
    } catch (Exception failure) {
      return warning + " " + Lang.t("oxygen.msg.incomplete");
    }
  }
}
