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

  final Set<String> uncertain = new HashSet<>();
  boolean uncertainBase;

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
      return Lang.t("oxygen.msg.xmlLine") + " "
          + x.getLineNumber()
          + ", " + Lang.t("oxygen.msg.column") + " "
          + x.getColumnNumber()
          + " · "
          + x.getMessage();
    if (failure instanceof NoSuchFileException) return Lang.t("oxygen.msg.missing") + " · " + failure.getMessage();
    if (failure instanceof ClassCastException || failure instanceof NullPointerException)
      return Lang.t("oxygen.msg.invalid");
    return Objects.toString(failure.getMessage(), failure.getClass().getSimpleName());
  }

  static String inspect(Path config) {
    StringBuilder text = new StringBuilder(Lang.t("oxygen.msg.projectName") + " · " + config + "\n");
    try {
      String recovery = SaveGuard.status(config);
      if (!recovery.isEmpty()) text.append(recovery).append('\n');
      var project = Project.read(config);
      text.append(Lang.t("oxygen.msg.pivot") + " · ")
          .append(project.base())
          .append("\n" + Lang.t("oxygen.msg.edition") + " · ")
          .append(project.edition())
          .append('\n');
      for (var witness : project.witnesses()) {
        text.append(witness.id())
            .append(" · ")
            .append(witness.alignment() == null ? Lang.t("oxygen.msg.none") : witness.alignment())
            .append('\n');
        for (var im : witness.images())
          if (!Files.isRegularFile(im.file()))
            text.append(Lang.t("oxygen.msg.imageMissing") + " · ").append(im.file()).append('\n');
      }
      var assembly=Assembly.open(project.edition());
      var plan=new Segments(config,project,assembly);
      for (var item:plan.projects.entrySet())
        if (!item.getKey().equals(plan.master))
          text.append(item.getKey().getFileName()).append(" · ").append(Lang.t("oxygen.msg.pivot"))
              .append(" · ").append(item.getValue().base()).append('\n');
      var sync=Sync.select(config,assembly.xml(),assembly,plan,plan.master,true);
      text.append(Lang.t("oxygen.msg.validLines") + " · ").append(sync.pivotPositions().size()).append('\n');
      var rows = sync.report();
      if (rows.isEmpty()) text.append(Lang.t("oxygen.msg.clean") + "\n");
      else for (var row : rows) text.append(row).append('\n');
    } catch (Exception failure) {
      text.append(Lang.t("oxygen.msg.blocked") + " · ").append(message(failure)).append('\n');
    }
    return text.append(Lang.t("oxygen.msg.localOnly"))
        .toString();
  }
}
