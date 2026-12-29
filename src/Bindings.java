// SPDX-License-Identifier: Apache-2.0
package varians;

import static varians.Project.*;
import static varians.Resources.*;

import java.nio.file.*;
import java.util.*;

/** Resolve only documented links. Missing layouts never create an alignment. */
final class Bindings {
  final Map<String, Layout> layouts = new HashMap<>();
  Path root;
  final Map<String, ImagePolicy> policies = new HashMap<>();
  final Map<String, Sync.Target> surfaces = new LinkedHashMap<>();
  final Map<String, String> owners = new HashMap<>();
  final List<String> warnings = new ArrayList<>();

  static String key(String... ids) {
    return String.join("\u0000", ids);
  }

  static Path cache(Path dir, String id) {
    String name =
        or(id.replaceAll("[^A-Za-z0-9_.-]+", "_").replaceAll("^[._]+|[._]+$", ""), "witness");
    return dir.resolve("iiif/" + name + ".manifest.json");
  }

  Bindings() {}

  Bindings(Path config) throws Exception {
    this(config, false);
  }

  Bindings(Path config, boolean tolerant) throws Exception {
    var dir = config.toAbsolutePath().getParent();
    root=dir;
    var document = parse(Safety.text(config, Safety.XML_BYTES));
    String version=a(document.getDocumentElement(),"version").strip();
    if(!version.isEmpty()&&!version.equals("1"))
      warnings.add("project_version · "+Lang.t("oxygen.msg.versionRead")+" · "+version);
    for (var witnessElement :
        children(children(document.getDocumentElement(), "witnesses").get(0), "witness")) {
      String id = a(witnessElement, "id");
      try {
        for (var alto : children(witnessElement, "alto"))
          for (var file : children(alto, "file")) {
            var path = dir.resolve(or(a(file, "file"), a(file, "path")));
            if (!Files.isRegularFile(path)) {
              warnings.add(Lang.t("oxygen.detail.ocr") + " " + path);
              continue;
            }
            for (var line : layout(path))
              require(
                  layouts.put(key(id, line.page(), line.id()), line) == null,
                  Lang.t("oxygen.detail.ocrId") + " " + line.id());
          }
      } catch (Exception failure) {
        if (!tolerant) throw failure;
        layouts.keySet().removeIf(k -> k.startsWith(key(id, "")));
        warnings.add(Lang.t("oxygen.detail.ocrStop") + " " + id + " · " + Diagnostics.message(failure));
      }
      var rule = new ImagePolicy(dir,id,warnings);
      policies.put(id,rule);
      try {
        for (var images : children(witnessElement, "images")) {
          if (!"iiif".equalsIgnoreCase(a(images, "type").strip())) continue;
          rule.configure(images);
          for (var canvas : rule.canvases.values()) {
            String surface = id + "-p%04d".formatted(canvas.ordinal());
            surfaces.put(surface, new Sync.Target(surface, rule.url(canvas), null));
            owners.put(surface, id);
          }
        }
      } catch (Exception failure) {
        if (!tolerant) throw failure;
        rule.blocked=true;
        surfaces.keySet().removeIf(k -> id.equals(owners.get(k)));
        owners.values().removeIf(id::equals);
        warnings.add(Lang.t("oxygen.detail.manifestStop") + " " + id + " · " + Diagnostics.message(failure));
      }
    }
  }
}
