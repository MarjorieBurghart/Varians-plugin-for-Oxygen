// SPDX-License-Identifier: Apache-2.0
package varians;

import static java.nio.file.StandardCopyOption.*;
import static varians.Project.*;

import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import javax.xml.transform.*;
import javax.xml.transform.dom.*;
import javax.xml.transform.stream.*;
import org.w3c.dom.*;

/** Additive changes only. Always snapshot before committing a user-approved change. */
public final class ProjectEdit {
  private final Path file;
  private final String expected;
  private final Document doc;
  private final Map<Path, String> checks = new LinkedHashMap<>();
  private boolean changed;

  /** Fingerprint the original bytes to detect concurrent edits. */
  public static String hash(Path path) throws Exception {
    var digest = MessageDigest.getInstance("SHA-256");
    try (var in = Files.newInputStream(path)) {
      byte[] buf = new byte[65536];
      for (int n; (n = in.read(buf)) != -1; ) digest.update(buf, 0, n);
    }
    return HexFormat.of().formatHex(digest.digest());
  }

  public ProjectEdit(Path path, String expectedHash) throws Exception {
    file = path.toAbsolutePath().normalize();
    expected = expectedHash;
    require(!Files.isSymbolicLink(file) && hash(file).equals(expected), "Projet modifié ou lien");
    doc = parse(Safety.text(file, Safety.XML_BYTES));
    var project = read(file);
    for (var part : Assembly.open(project.edition()).files()) checks.put(part, hash(part));
    for (var witness : project.witnesses())
      for (var im : witness.images()) checks.put(im.file(), hash(im.file()));
    for (var witnessElement :
        children(children(doc.getDocumentElement(), "witnesses").get(0), "witness")) {
      for (var alto : children(witnessElement, "alto"))
        for (var item : children(alto, "file")) {
          var resource = file.getParent().resolve(or(a(item, "file"), a(item, "path")));
          checks.put(resource, hash(resource));
        }
      var cache = Bindings.cache(file.getParent(), a(witnessElement, "id"));
      if (Files.isRegularFile(cache)) checks.put(cache, hash(cache));
    }
    for (var witness : project.witnesses())
      if (witness.alignment() != null) checks.put(witness.alignment(), hash(witness.alignment()));
    require(hash(file).equals(expected), "Conflit de lecture");
  }

  private Element witness(String id) {
    var ws = children(doc.getDocumentElement(), "witnesses");
    require(ws.size() == 1, "Conteneur ambigu");
    return children(ws.get(0), "witness").stream()
        .filter(element -> a(element, "id").equals(id))
        .findFirst()
        .orElseThrow();
  }

  private String relative(Path resource) throws Exception {
    var path = resource.toAbsolutePath().normalize();
    require(Files.isRegularFile(path) && !Files.isSameFile(file, path), "Ressource invalide");
    checks.put(path, hash(path));
    return file.getParent().relativize(path).toString().replace(java.io.File.separatorChar, '/');
  }

  private Element group(Element witnessElement, String name, String type) {
    var groups = children(witnessElement, name);
    require(groups.size() <= 1, "Groupe ambigu");
    if (!groups.isEmpty()) {
      require(type.equals(a(groups.get(0), "type")), "Source déjà configurée");
      return groups.get(0);
    }
    var element = doc.createElement(name);
    element.setAttribute("type", type);
    witnessElement.appendChild(element);
    return element;
  }

  /** Stage a title change in the existing XML tree. */
  public ProjectEdit title(String value) {
    var nodes = children(doc.getDocumentElement(), "title");
    require(
        nodes.size() == 1
            && !value.isBlank()
            && nodes.get(0).getChildNodes().getLength() == 1
            && nodes.get(0).getFirstChild().getNodeType() == Node.TEXT_NODE,
        "Titre simple requis");
    nodes.get(0).setTextContent(value);
    changed = true;
    return this;
  }

  /** Associate a layout resource with a witness in the pending edit. */
  public ProjectEdit layout(String id, Path resource) throws Exception {
    String path = relative(resource);
    require(!Resources.layout(resource).isEmpty(), "Aucune ligne OCR");
    var group = group(witness(id), "alto", "files");
    var element = doc.createElement("file");
    element.setAttribute("file", path);
    element.setAttribute("label", resource.getFileName().toString().replaceFirst("[.][^.]+$", ""));
    group.appendChild(element);
    changed = true;
    return this;
  }

  /** Stage one local image association for the selected witness. */
  public ProjectEdit image(String id, Image image) throws Exception {
    String path = relative(image.file());
    require(!image.surface().isBlank(), "Surface explicite requise");
    var group = group(witness(id), "images", "files");
    var element = doc.createElement("image");
    element.setAttribute("file", path);
    element.setAttribute("label", image.label());
    element.setAttribute("surface", image.surface());
    group.appendChild(element);
    changed = true;
    return this;
  }

  /** Stage a IIIF manifest reference for a witness. */
  public ProjectEdit manifest(String id, String url) {
    var witnessElement = witness(id);
    require(
        children(witnessElement, "images").isEmpty()
            && url.startsWith("https://")
            && java.net.URI.create(url).getHost() != null,
        "Déclaration IIIF invalide ou existante");
    group(witnessElement, "images", "iiif").setAttribute("manifest", url);
    changed = true;
    return this;
  }

  /** Stage the relative path of an alignment without rewriting its JSON. */
  public ProjectEdit alignment(String id, Path path) throws Exception {
    var witnessElement = witness(id);
    require(
        !witnessElement.hasAttribute("alignment")
            && !Files.exists(file.getParent().resolve("alignments/" + id + ".json")),
        "Alignement existant");
    witnessElement.setAttribute("alignment", relative(path));
    changed = true;
    return this;
  }

  /** Refuse to overwrite a project that changed after the caller inspected it. */
  private void verify() throws Exception {
    require(!Files.isSymbolicLink(file) && hash(file).equals(expected), "Projet modifié ailleurs");
    for (var e : checks.entrySet())
      require(hash(e.getKey()).equals(e.getValue()), "Ressource modifiée " + e.getKey());
  }

  /**
   * Check the original, validate a temporary candidate, back up the source and atomically replace
   * it. Return the backup path.
   */
  public Path commit() throws Exception {
    require(changed, "Aucune modification");
    var dir = file.getParent();
    try (var guard = SaveGuard.acquire(file, expected)) {
      verify();
      Path tmp = Files.createTempFile(dir, ".candidate-", ".xml");
      try {
        var transform = TransformerFactory.newInstance().newTransformer();
        try (var out = Files.newOutputStream(tmp)) {
          transform.transform(new DOMSource(doc), new StreamResult(out));
        }
        Safety.flush(tmp);
        String candidateHash = hash(tmp);
        var result = Sync.project(tmp);
        require(result.warnings().isEmpty(), "Ressources non vérifiées " + result.warnings());
        verify();
        guard.snapshot(file);
        verify();
        guard.publish(tmp, file, candidateHash);
        changed = false;
        return guard.backup;
      } finally {
        Files.deleteIfExists(tmp);
      }
    }
  }
}
