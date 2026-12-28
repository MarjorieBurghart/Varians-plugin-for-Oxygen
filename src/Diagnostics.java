// SPDX-License-Identifier: Apache-2.0
package varians;

import static varians.Project.*;

import java.nio.file.*;
import java.util.*;

/** Bounded, grouped messages for read-only inspection. */
final class Diagnostics {
  private final Map<String, Integer> counts = new LinkedHashMap<>();
  private final Map<String, String> examples = new LinkedHashMap<>();
  final Set<String> unavailable = new LinkedHashSet<>(), secondary = new HashSet<>();

  void note(String id, String reason, String sample) {
    String key = id + " · " + reason;
    counts.merge(key, 1, Integer::sum);
    examples.putIfAbsent(key, sample);
  }

  List<String> rows() {
    var out = new ArrayList<String>();
    counts.forEach((key, n) -> out.add(key + " (" + n + ") · " + examples.get(key)));
    return out;
  }

  static String message(Exception failure) {
    if (failure instanceof org.xml.sax.SAXParseException x)
      return "XML ligne "
          + x.getLineNumber()
          + ", colonne "
          + x.getColumnNumber()
          + " · "
          + x.getMessage();
    if (failure instanceof NoSuchFileException) return "Fichier absent · " + failure.getMessage();
    if (failure instanceof ClassCastException || failure instanceof NullPointerException)
      return "Structure incompatible · vérifier les types et les champs obligatoires";
    return Objects.toString(failure.getMessage(), failure.getClass().getSimpleName());
  }

  static String inspect(Path config) {
    StringBuilder text = new StringBuilder("Projet · " + config + "\n");
    try {
      String recovery = SaveGuard.status(config);
      if (!recovery.isEmpty()) text.append(recovery).append('\n');
      var project = Project.read(config);
      text.append("Pivot · ")
          .append(project.base())
          .append("\nÉdition · ")
          .append(project.edition())
          .append('\n');
      for (var witness : project.witnesses()) {
        text.append(witness.id())
            .append(" · ")
            .append(witness.alignment() == null ? "sans alignement déclaré" : witness.alignment())
            .append('\n');
        for (var im : witness.images())
          if (!Files.isRegularFile(im.file()))
            text.append("Image locale absente · ").append(im.file()).append('\n');
      }
      var sync = Sync.consult(config, Assembly.open(project.edition()).xml());
      text.append("Lignes pivot utilisables · ").append(sync.pivotPositions().size()).append('\n');
      var rows = sync.report();
      if (rows.isEmpty()) text.append("Aucune anomalie détectée dans les ressources contrôlées.\n");
      else for (var row : rows) text.append(row).append('\n');
    } catch (Exception failure) {
      text.append("Lecture bloquée · ").append(message(failure)).append('\n');
    }
    return text.append("Contrôle local sur disque, sans téléchargement ni modification.")
        .toString();
  }
}
