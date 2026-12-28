// SPDX-License-Identifier: Apache-2.0
package varians;

import java.io.*;
import java.nio.file.*;
import java.util.UUID;

/**
 * An exclusive, transaction-specific marker doubles as a recovery record. A marker left by another
 * writer is evidence, never permission to take its place.
 */
final class SaveGuard implements AutoCloseable {
  private final Path marker;
  final Path backup;
  private final String receipt;
  private final String originalHash;
  private boolean preserve;

  private SaveGuard(Path project, String expected) throws IOException {
    marker = project.resolveSibling(".varians-oxygen.lock");
    String id = UUID.randomUUID().toString();
    backup = project.resolveSibling(project.getFileName() + "." + id + ".bak");
    originalHash = expected;
    receipt = "Varians-save-v1\n" + id + "\n" + expected + "\n";
    Files.writeString(marker, receipt, StandardOpenOption.CREATE_NEW);
    Safety.flush(marker);
  }

  static SaveGuard acquire(Path project, String expected) throws IOException {
    return new SaveGuard(project, expected);
  }

  private boolean owned() throws IOException {
    return Files.isRegularFile(marker, LinkOption.NOFOLLOW_LINKS)
        && Safety.text(marker, 256).equals(receipt);
  }

  void snapshot(Path project) throws Exception {
    if (!owned()) throw new IOException("Verrou de sauvegarde modifié");
    Files.copy(project, backup, StandardCopyOption.COPY_ATTRIBUTES);
    Safety.flush(backup);
    if (!ProjectEdit.hash(backup).equals(originalHash))
      throw new IOException("Sauvegarde divergente");
  }

  /**
   * Force both files before publishing. Retain the receipt if the move has an uncertain outcome.
   */
  void publish(Path candidate, Path project, String candidateHash) throws Exception {
    if (!owned()
        || !Files.isRegularFile(backup, LinkOption.NOFOLLOW_LINKS)
        || !originalHash.equals(ProjectEdit.hash(backup))
        || !Files.isRegularFile(candidate, LinkOption.NOFOLLOW_LINKS)
        || !candidateHash.equals(ProjectEdit.hash(candidate))
        || !Files.isRegularFile(project, LinkOption.NOFOLLOW_LINKS)
        || !originalHash.equals(ProjectEdit.hash(project)))
      throw new IOException("Conflit de sauvegarde · recharger le projet");
    preserve = true;
    Files.move(
        candidate, project, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    if (!candidateHash.equals(ProjectEdit.hash(project)))
      throw new IOException("Projet modifié après publication · conserver la sauvegarde");
    preserve = false;
  }

  @Override
  public void close() throws IOException {
    if (!preserve && owned()) Files.delete(marker);
  }

  /** Read-only triage. Derive a sibling name from a UUID, never a path supplied by a marker. */
  static String status(Path project) {
    Path marker = project.resolveSibling(".varians-oxygen.lock");
    if (Files.notExists(marker, LinkOption.NOFOLLOW_LINKS)) return "";
    String warning =
        "Verrou présent · sauvegarde en cours ou interrompue. Vérifier les autres postes avant toute intervention.";
    try {
      if (!Files.isRegularFile(marker, LinkOption.NOFOLLOW_LINKS)) return warning;
      var fields = Safety.text(marker, 256).split("\n");
      if (fields.length != 3
          || !fields[0].equals("Varians-save-v1")
          || !fields[2].matches("[0-9a-f]{64}")) return warning;
      String id = UUID.fromString(fields[1]).toString();
      Path backup = project.resolveSibling(project.getFileName() + "." + id + ".bak");
      if (!Files.isRegularFile(backup, LinkOption.NOFOLLOW_LINKS)
          || !fields[2].equals(ProjectEdit.hash(backup)))
        return warning + " Sauvegarde non confirmée.";
      boolean same =
          Files.isRegularFile(project, LinkOption.NOFOLLOW_LINKS)
              && fields[2].equals(ProjectEdit.hash(project));
      return warning
          + " Sauvegarde vérifiée · "
          + backup.getFileName()
          + (same ? " · projet inchangé." : " · comparer les versions.");
    } catch (Exception failure) {
      return warning + " Contrôle incomplet.";
    }
  }
}
