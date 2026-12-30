// SPDX-License-Identifier: Apache-2.0
package varians;

import java.awt.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import javax.swing.*;

/**
 * Records monitor geometry and intermediate checkpoints for a native run. A checkpoint documents
 * progress and cannot certify a completed run.
 */
final class RunJournal {
  record Screen(Rectangle area, Insets edges, double sx, double sy) {
    String json() {
      return "["
          + area.x
          + ","
          + area.y
          + ","
          + area.width
          + ","
          + area.height
          + ","
          + sx
          + ","
          + sy
          + "]";
    }
  }

  static List<Screen> screens(GraphicsDevice[] devices) {
    List<Screen> result = new ArrayList<>();
    for (var device : devices) {
      var configuration = device.getDefaultConfiguration();
      var tx = configuration.getDefaultTransform();
      result.add(
          new Screen(
              configuration.getBounds(),
              Toolkit.getDefaultToolkit().getScreenInsets(configuration),
              tx.getScaleX(),
              tx.getScaleY()));
    }
    return result;
  }

  static void validate(List<Screen> list) {
    if (list.isEmpty() || list.size() > 32)
      throw new IllegalArgumentException(Lang.t("oxygen.tech.count"));
    Set<Point> seen = new HashSet<>();
    for (var screen : list) {
      if (!seen.add(screen.area.getLocation()))
        throw new IllegalArgumentException(Lang.t("oxygen.tech.overlap"));
      if (!(screen.sx > 0
          && screen.sy > 0
          && Double.isFinite(screen.sx)
          && Double.isFinite(screen.sy))) throw new IllegalArgumentException(Lang.t("oxygen.tech.scale"));
      DockSlot.place(screen.area, screen.edges);
    }
  }

  static void stable(List<Screen> before, List<Screen> now) {
    if (!before.equals(now))
      throw new IllegalStateException(Lang.t("oxygen.tech.layout"));
  }

  static String describe(String json, List<Screen> list, String stage) {
    String screens = String.join(",", list.stream().map(Screen::json).toList());
    return "{\"screens\":["
        + screens
        + "],\"stage\":"
        + RunBundle.quote(stage)
        + ",\"saved\":"
        + RunBundle.quote(Instant.now().toString())
        + ","
        + json.substring(1);
  }

  static final class Target {
    final Path path;
    String previous;

    Target(Path dir, String id) {
      path = dir.resolve("Etape-Varians-Oxygen-0.42.0-" + id + ".json");
    }

    boolean same() throws Exception {
      return previous != null
          && Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
          && Files.size(path) <= Safety.REPORT_BYTES
          && Safety.text(path, Safety.REPORT_BYTES).equals(previous);
    }

    void write(String data) throws Exception {
      var tmp = Files.createTempFile(path.getParent(), ".etape-", ".tmp");
      try {
        Files.writeString(tmp, data);
        Safety.flush(tmp);
        if (previous == null) Files.move(tmp, path);
        else {
          if (!same()) throw new java.io.IOException(Lang.t("oxygen.tech.step"));
          try {
            Files.move(
                tmp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
          } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
          }
        }
        previous = data;
      } finally {
        Files.deleteIfExists(tmp);
      }
    }

    void done() throws Exception {
      if (same()) Files.delete(path);
    }
  }

  final Target local, copy;
  CompletableFuture<Void> pending = CompletableFuture.completedFuture(null);
  volatile boolean fault;

  RunJournal(Path dir, Path external) {
    String id = Probe.id(dir);
    local = new Target(dir, id);
    copy = external == null || dir.equals(external) ? null : new Target(external, id);
  }

  void record(String data) {
    pending =
        pending.thenRunAsync(
            () -> {
              try {
                local.write(data);
              } catch (Exception failure) {
                fault = true;
              }
              if (copy != null)
                try {
                  copy.write(data);
                } catch (Exception failure) {
                  fault = true;
                }
            });
  }

  static List<Path> find(Path root) throws Exception {
    if (!Files.isDirectory(root)) return List.of();
    List<Path> files = new ArrayList<>();
    try (var dirs = Files.list(root)) {
      for (var d :
          dirs.filter(
                  p ->
                      Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)
                          && p.getFileName()
                              .toString()
                              .matches("Recette-0\\.(1[6789]|20|21|22|23|24|25|26|27|28|29|30|31|32|33|34|35|36|37|38|39|40|41|42)\\.0-\\d+"))
              .toList()) {
        String suffix = d.getFileName().toString().substring(8);
        for (String prefix : List.of("Retour-", "Etape-")) {
          Path f = d.resolve(prefix + "Varians-Oxygen-" + suffix + ".json");
          if (Files.isRegularFile(f, LinkOption.NOFOLLOW_LINKS)
              && Files.size(f) <= Safety.REPORT_BYTES) files.add(f);
        }
      }
    }
    files.sort(Comparator.comparingLong((Path f) -> f.toFile().lastModified()).reversed());
    return files;
  }

  /**
   * Copy an identified non-simulated report to a new file without overwriting an earlier result.
   */
  static Path recover(Path file, Path dir) throws Exception {
    if (Files.isSymbolicLink(file) || Files.size(file) > Safety.REPORT_BYTES)
      throw new java.io.IOException();
    String data = Safety.text(file, Safety.REPORT_BYTES);
    var map = (Map<?, ?>) Json.parse(data);
    String version = (String) map.get("version"),
        id = (String) map.get("id"),
        test = (String) map.get("test");
    boolean partial = file.getFileName().toString().startsWith("Etape-");
    String name =
        (partial ? "Etape-" : "Retour-") + "Varians-Oxygen-" + version + "-" + id + ".json";
    if (!Set.of("0.16.0", "0.17.0", "0.18.0", "0.19.0", "0.20.0", "0.21.0", "0.22.0", "0.23.0", "0.24.0", "0.25.0", "0.26.0", "0.27.0", "0.28.0", "0.29.0", "0.30.0", "0.31.0", "0.32.0", "0.33.0", "0.34.0", "0.35.0", "0.36.0", "0.37.0", "0.38.0", "0.39.0", "0.40.0", "0.41.0", "0.42.0")
            .contains(version)
        || !id.matches("\\d+")
        || !name.equals(file.getFileName().toString())
        || !test.startsWith("Varians pour Oxygen " + version + "\n")
        || test.contains("Oxygen SIMULATION")
        || !(map.get("csv") instanceof String)) throw new java.io.IOException(Lang.t("oxygen.tech.report"));
    return Files.writeString(dir.resolve(name), data, StandardOpenOption.CREATE_NEW);
  }

  static void choose(Component parent) {
    try {
      var list = find(Path.of(System.getProperty("user.home"), "Varians-Tests"));
      if (list.isEmpty()) {
        JOptionPane.showMessageDialog(parent, Lang.t("oxygen.msg.noReport"));
        return;
      }
      var names = list.stream().map(p -> p.getFileName().toString()).toArray(String[]::new);
      var pick =
          JOptionPane.showInputDialog(
              parent,
              Lang.t("oxygen.msg.selectReport"),
              Lang.t("oxygen.msg.reports"),
              JOptionPane.QUESTION_MESSAGE,
              null,
              names,
              names[0]);
      if (pick == null) return;
      var folder = new JFileChooser();
      folder.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
      if (folder.showDialog(parent, Lang.t("oxygen.msg.copyHere")) == JFileChooser.APPROVE_OPTION)
        JOptionPane.showMessageDialog(
            parent,
            Lang.t("oxygen.msg.copy") + " · "
                + recover(
                    list.get(Arrays.asList(names).indexOf(pick)),
                    folder.getSelectedFile().toPath()));
    } catch (Exception failure) {
      JOptionPane.showMessageDialog(
          parent, Lang.t("oxygen.msg.copyError") + " · " + failure.getClass().getSimpleName());
    }
  }
}
