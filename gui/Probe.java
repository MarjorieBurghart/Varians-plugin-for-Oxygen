// SPDX-License-Identifier: Apache-2.0
package varians;

import java.awt.image.BufferedImage;
import java.io.*;
import java.net.URI;
import java.nio.file.*;
import java.util.*;

/**
 * Prepares an isolated demonstration and verifies the local files used by the optional native
 * checks.
 */
final class Probe {
  static final Map<String, String> hashes =
      Map.of(
          "Deux-temoins.xml", NativeRun.DEMO,
          "A1.png", "b129dc1a2c6b92961635506347df0488af636df9db0451c2b58779030fe6769b",
          "B1.png", "b53a948dfc66bfedeae3404bfabf545053903107933487a93e5e3cd0c6f33f4e",
          "B2.png", "d6f2ca583b1374eb72ed849b49c7c7c3401b48f02f9aab5a2e15446250dfb8bf");

  static Path prepare(Path root) throws Exception {
    Files.createDirectories(root);
    Path dir = Files.createTempDirectory(root, "Recette-0.27.0-");
    for (String name : hashes.keySet()) {
      try (var in = Probe.class.getResourceAsStream("/varians/demo/" + name)) {
        if (in == null) throw new IOException("Démonstration absente du JAR");
        Files.copy(in, dir.resolve(name));
      }
    }
    check(dir);
    return dir.resolve("Deux-temoins.xml").toRealPath();
  }

  static void check(Path dir) throws Exception {
    for (var e : hashes.entrySet())
      if (!e.getValue().equals(ProjectEdit.hash(dir.resolve(e.getKey()))))
        throw new IOException("Démonstration modifiée · " + e.getKey());
  }

  static String id(Path dir) {
    String name = dir.getFileName().toString();
    return name.startsWith("Recette-0.27.0-")
        ? name.substring("Recette-0.27.0-".length())
        : Long.toString(System.currentTimeMillis());
  }

  static Path write(Path dir, String type, String data) throws IOException {
    return Files.writeString(
        dir.resolve(type + "-0.27.0-" + id(dir) + ".txt"), data, StandardOpenOption.CREATE_NEW);
  }

  interface Fetch {
    BufferedImage load(URI uri) throws Exception;
  }

  static String network(Fetch fetch) {
    StringBuilder out = new StringBuilder("Varians pour Oxygen 0.27.0 · HTTPS\n");
    String[] names = {"BnF-T2", "BnF-P", "IRHT"};
    String[] urls = {
      "https://gallica.bnf.fr/iiif/ark:/12148/btv1b10510386g/f493/full/full/0/native.jpg",
      "https://gallica.bnf.fr/iiif/ark:/12148/btv1b100363714/f217/full/full/0/native.jpg",
      "https://iiif.irht.cnrs.fr/iiif/ark:/63955/v8l9jte466ts/full/full/0/default.jpg"
    };
    for (int i = 0; i < urls.length; i++) {
      try {
        var uri = URI.create(urls[i]);
        var image = fetch.load(i < 2 ? Gallica.resolve(uri, 960) : Resources.preview(uri, 960));
        if (image == null || Math.min(image.getWidth(), image.getHeight()) < 100)
          throw new IOException();
        out.append("OK ")
            .append(names[i])
            .append(" ")
            .append(image.getWidth())
            .append("x")
            .append(image.getHeight());
      } catch (Exception failure) {
        out.append("ÉCHEC ")
            .append(names[i])
            .append(" ")
            .append(
                failure instanceof Resources.HttpFailure h
                    ? "HTTP " + h.status
                    : failure.getClass().getSimpleName());
      }
      out.append('\n');
    }
    return out.toString();
  }
}
