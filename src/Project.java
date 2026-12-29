// SPDX-License-Identifier: Apache-2.0
package varians;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.xml.parsers.*;
import javax.xml.transform.*;
import javax.xml.transform.dom.*;
import javax.xml.transform.stream.*;
import org.w3c.dom.*;
import org.xml.sax.InputSource;

/**
 * Resolved project configuration. A witness is a manuscript copy. The base witness supplies the
 * line sequence shared by all aligned copies.
 */
public record Project(Path edition, String base, List<Witness> witnesses) {
  /** Local image association with the manuscript surface used in the TEI. */
  public record Image(Path file, String surface, String label) {}

  /** One manuscript, its alignment path and its configured image source. */
  public record Witness(
      String id, String label, Path alignment, String type, String manifest, List<Image> images,
      String siglum) {
    public Witness(String id, String label, Path alignment, String type, String manifest, List<Image> images) {
      this(id, label, alignment, type, manifest, images, id);
    }
    public Witness {
      if (siglum == null || siglum.isBlank()) siglum = id;
      images = List.copyOf(images);
    }
  }

  public Project {
    edition = edition.toAbsolutePath().normalize();
    witnesses = List.copyOf(witnesses);
    var ids = new HashSet<String>();
    for (var witness : witnesses) {
      require(!witness.id.isBlank() && ids.add(witness.id), Lang.t("oxygen.tech.siglum"));
      require(
          Set.of("auto", "files", "iiif", "none").contains(witness.type), Lang.t("oxygen.tech.type"));
    }
    require(ids.isEmpty() ? base.isEmpty() : ids.contains(base), Lang.t("oxygen.tech.pivot"));
  }

  static void require(boolean ok, String message) {
    if (!ok) throw new IllegalArgumentException(message);
  }

  /** Parse namespace-aware XML using the project parser settings. */
  static Document parse(String xml) throws Exception {
    var f = DocumentBuilderFactory.newDefaultInstance();
    f.setNamespaceAware(true);
    f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
    f.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_DTD, "");
    f.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
    var builder = f.newDocumentBuilder();
    builder.setErrorHandler(new org.xml.sax.helpers.DefaultHandler());
    return builder.parse(
        new InputSource(new StringReader(xml.startsWith("\uFEFF") ? xml.substring(1) : xml)));
  }

  static List<Element> children(Element pageElement, String tag) {
    var out = new ArrayList<Element>();
    for (Node n = pageElement.getFirstChild(); n != null; n = n.getNextSibling())
      if (n instanceof Element e && tag.equals(e.getTagName())) out.add(e);
    return out;
  }

  static String a(Element element, String k) {
    return element.getAttribute(k).strip();
  }

  static String or(String s, String fallback) {
    return s.isEmpty() ? fallback : s;
  }

  /**
   * Resolve paths relative to project.xml. Recognize explicit alignment paths as well as
   * conventional per-witness files.
   */
  public static Project read(Path file) throws Exception {
    var dir = file.toAbsolutePath().getParent();
    var rootElement = parse(Safety.text(file, Safety.XML_BYTES)).getDocumentElement();
    require(
        Set.of("project", "teiManuscriptProject").contains(rootElement.getTagName()),
        Lang.t("oxygen.tech.root"));
    require(
        a(rootElement, "version").isEmpty() || a(rootElement, "version").equals("1"),
        Lang.t("oxygen.tech.version") + " · " + a(rootElement, "version"));
    require(children(rootElement, "edition").size() == 1, Lang.t("oxygen.tech.edition"));
    require(children(rootElement, "witnesses").size() == 1, Lang.t("oxygen.tech.witnesses"));
    var editionElement = children(rootElement, "edition").get(0);
    var witnessList = children(rootElement, "witnesses").get(0);
    String base = a(witnessList, "base"), role = "";
    var list = new ArrayList<Witness>();
    for (var witnessElement : children(witnessList, "witness")) {
      String id = a(witnessElement, "id");
      if (base.isEmpty() && a(witnessElement, "role").equalsIgnoreCase("base")) {
        require(role.isEmpty(), Lang.t("oxygen.tech.multiple"));
        role = id;
      }
      Path json = dir.resolve("alignments").resolve(id + ".json");
      if (!a(witnessElement, "alignment").isEmpty())
        json = dir.resolve(a(witnessElement, "alignment"));
      else if (!Files.isRegularFile(json)) json = null;
      var images = new ArrayList<Image>();
      String type = "auto", manifest = "";
      for (var imagesElement : children(witnessElement, "images")) {
        type = or(a(imagesElement, "type").strip(), "none").toLowerCase(Locale.ROOT);
        manifest = a(imagesElement, "manifest");
        if (!type.equals("files")) continue;
        for (var element : children(imagesElement, "image")) {
          String f = or(a(element, "file"), a(element, "path"));
          if (!f.isEmpty())
            images.add(
                new Image(dir.resolve(f).normalize(), a(element, "surface"), a(element, "label")));
        }
        if (images.isEmpty() && !a(imagesElement,"path").isBlank()) {
          try (var stream=Files.list(dir.resolve(a(imagesElement,"path")))) {
            stream.filter(Files::isRegularFile)
                .filter(f->f.getFileName().toString().matches("(?i).+[.](png|jpe?g|tiff?|bmp|webp)"))
                .sorted(Comparator.comparing(f->f.getFileName().toString(),String.CASE_INSENSITIVE_ORDER))
                .forEach(f->images.add(new Image(f.normalize(),"","")));
          } catch (IOException | UncheckedIOException | InvalidPathException ignored) {
            images.clear(); // The policy reports missing images without discarding the alignment.
          }
        }
      }
      list.add(
          new Witness(
              id,
              or(a(witnessElement, "label"), or(a(witnessElement, "siglum"), id)),
              json == null ? null : json.normalize(),
              type,
              manifest,
              images, a(witnessElement, "siglum")));
    }
    return new Project(
        dir.resolve(
            or(
                a(editionElement, "file"),
                Files.exists(dir.resolve("edition.xml")) ? "edition.xml" : "xml/edition.xml")),
        or(base, role),
        list);
  }

  private static Element add(Element parent, String name, String... attrs) {
    var element = parent.getOwnerDocument().createElement(name);
    for (int i = 0; i < attrs.length; i += 2) element.setAttribute(attrs[i], attrs[i + 1]);
    parent.appendChild(element);
    return element;
  }

  private static String relative(Path dir, Path path) {
    require(Files.isRegularFile(path), Lang.t("oxygen.tech.absent") + " " + path);
    return dir.relativize(path.toAbsolutePath().normalize())
        .toString()
        .replace(File.separatorChar, '/');
  }

  // Only for new projects. No serialization of partially understood existing projects.
  /**
   * Create a fresh native project. Use ProjectEdit to preserve unknown elements when changing an
   * existing one.
   */
  public Path create(Path directory, String title) throws Exception {
    Path dir = directory.toAbsolutePath().normalize(), target = dir.resolve("project.xml");
    if (Files.exists(target, LinkOption.NOFOLLOW_LINKS))
      throw new FileAlreadyExistsException(target.toString());
    var document = parse("<teiManuscriptProject version='1'/>");
    var rootElement = document.getDocumentElement();
    add(rootElement, "title").setTextContent(title);
    add(rootElement, "edition", "file", relative(dir, edition));
    add(rootElement, "rendering", "xsltMode", "builtin");
    var witnessList = add(rootElement, "witnesses");
    if (!base.isEmpty()) witnessList.setAttribute("base", base);
    for (var witness : witnesses) {
      require(
          witness.id.matches("[\\p{L}_][\\p{L}\\p{M}0-9._-]*"), Lang.t("oxygen.tech.identifier"));
      var witnessElement = add(witnessList, "witness", "id", witness.id, "label", witness.label);
      if (witness.id.equals(base)) witnessElement.setAttribute("role", "base");
      if (witness.alignment != null)
        witnessElement.setAttribute("alignment", relative(dir, witness.alignment));
      require(witness.type.equals("files") || witness.images.isEmpty(), Lang.t("oxygen.tech.images"));
      require(witness.type.equals("iiif") == !witness.manifest.isBlank(), Lang.t("oxygen.tech.manifest"));
      if (witness.type.equals("auto")) continue;
      var imagesElement = add(witnessElement, "images", "type", witness.type);
      if (witness.type.equals("iiif")) imagesElement.setAttribute("manifest", witness.manifest);
      for (var i : witness.images)
        add(
            imagesElement,
            "image",
            "file",
            relative(dir, i.file),
            "surface",
            i.surface,
            "label",
            i.label);
    }
    Path tmp = Files.createTempFile(dir, ".varians-", ".xml");
    try {
      var t = TransformerFactory.newInstance().newTransformer();
      t.setOutputProperty(OutputKeys.INDENT, "yes");
      try (var os = Files.newOutputStream(tmp)) {
        t.transform(new DOMSource(document), new StreamResult(os));
      }
      require(read(tmp).equals(this), Lang.t("oxygen.tech.readback"));
      Sync.open(this);
      Files.move(tmp, target);
      return target;
    } finally {
      Files.deleteIfExists(tmp);
    }
  }
}
