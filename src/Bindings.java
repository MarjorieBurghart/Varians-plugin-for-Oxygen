// SPDX-License-Identifier: Apache-2.0
package varians;

import static varians.Project.*;
import static varians.Resources.*;

import java.nio.file.*;
import java.util.*;

/** Resolve only documented links. Missing layouts never create an alignment. */
final class Bindings {
  final Map<String, Layout> layouts = new HashMap<>();
  final Map<String, String> pages = new HashMap<>();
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
    var document = parse(Safety.text(config, Safety.XML_BYTES));
    for (var parts : children(document.getDocumentElement(), "parts"))
      require(children(parts, "part").isEmpty(), "Pivots propres aux parties non pris en charge");
    for (var witnessElement :
        children(children(document.getDocumentElement(), "witnesses").get(0), "witness")) {
      String id = a(witnessElement, "id");
      try {
        for (var alto : children(witnessElement, "alto"))
          for (var file : children(alto, "file")) {
            var path = dir.resolve(or(a(file, "file"), a(file, "path")));
            if (!Files.isRegularFile(path)) {
              warnings.add("OCR absent " + path);
              continue;
            }
            for (var line : layout(path))
              require(
                  layouts.put(key(id, line.page(), line.id()), line) == null,
                  "Identifiant OCR ambigu " + line.id());
          }
      } catch (Exception failure) {
        if (!tolerant) throw failure;
        layouts.keySet().removeIf(k -> k.startsWith(key(id, "")));
        warnings.add("OCR suspendu " + id + " · " + Diagnostics.message(failure));
      }
      try {
        for (var images : children(witnessElement, "images")) {
          if (!"iiif".equals(a(images, "type"))) continue;
          var path = cache(dir, id);
          String source = a(images, "manifest");
          if (!Files.isRegularFile(path) && !source.contains(":") && !source.isBlank())
            path = dir.resolve(source);
          if (!Files.isRegularFile(path)) {
            warnings.add("Manifeste non disponible localement " + id);
            continue;
          }
          var choices = new HashSet<String>();
          for (var canvasElement : children(images, "canvas")) choices.add(a(canvasElement, "ref"));
          var links = new HashMap<String, String>();
          for (var lineElement : children(images, "pageLink"))
            require(
                links.put(a(lineElement, "page"), a(lineElement, "canvas")) == null,
                "Lien IIIF ambigu");
          for (var canvas : manifest(Safety.text(path, Safety.MANIFEST_BYTES), source)) {
            if (a(images, "selectionMode").equals("selected") && !choices.contains(canvas.id()))
              continue;
            String surface = id + "-p%04d".formatted(canvas.ordinal());
            surfaces.put(surface, new Sync.Target(surface, canvas.url(), null));
            owners.put(surface, id);
            for (var entry : links.entrySet())
              if (entry.getValue().equals(canvas.id()))
                pages.put(key(id, entry.getKey()), canvas.url());
            pages.put(key(id, "canvas", canvas.id()), canvas.url());
          }
        }
      } catch (Exception failure) {
        if (!tolerant) throw failure;
        pages.keySet().removeIf(k -> k.startsWith(key(id, "")));
        surfaces.keySet().removeIf(k -> id.equals(owners.get(k)));
        owners.values().removeIf(id::equals);
        warnings.add("Manifeste suspendu " + id + " · " + Diagnostics.message(failure));
      }
    }
  }
}
