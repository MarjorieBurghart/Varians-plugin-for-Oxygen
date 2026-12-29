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
    Path dir = Files.createTempDirectory(root, "Recette-0.31.0-");
    for (String name : hashes.keySet()) {
      try (var in = Probe.class.getResourceAsStream("/varians/demo/" + name)) {
        if (in == null) throw new IOException("Démonstration absente du JAR");
        Files.copy(in, dir.resolve(name));
      }
    }
    check(dir);
    return dir.resolve("Deux-temoins.xml").toRealPath();
  }

  // Only called in the freshly created, private demonstration directory.
  static Path split(Path demo) throws Exception {
    Path dir=demo.getParent();
    check(dir);
    String xml=Files.readString(demo);
    // A third synthetic witness has its own surface and line identifiers.
    String surface=xml.substring(xml.indexOf("<surface"),xml.indexOf("</surface>")+10)
        .replace("A1","C1").replace("AL","CL");
    Files.copy(dir.resolve("A1.png"),dir.resolve("C1.png"));
    xml=xml.replace("</listWit>","<witness xml:id='C'>Exercice C</witness></listWit>")
        .replace("</facsimile>",surface+"</facsimile>")
        .replace("<pb edRef=\"#A\"","<pb edRef='#C' facs='#C1'/><pb edRef=\"#A\"")
        .replaceAll("(<lb edRef=\"#A\" facs=\"#AL([0-5])\"/>)","$1<lb edRef=\"#C\" facs=\"#CL$2\"/>");
    int body=xml.indexOf("<text><body><p>");
    int cut=xml.indexOf("<pb edRef=\"#B\" facs=\"#B2\"");
    int end=xml.indexOf("</p></body></text>");
    if(body<0 || cut<=body || end<=cut) throw new IOException("Demo boundaries");
    String ns=" xmlns='http://www.tei-c.org/ns/1.0'";
    String p="<p"+ns+">";
    String include="<xi:include xmlns:xi='http://www.w3.org/2001/XInclude' href='";
    Files.writeString(dir.resolve("first.xml"),p+xml.substring(body+"<text><body><p>".length(),cut)+"</p>",StandardOpenOption.CREATE_NEW);
    Files.writeString(dir.resolve("second.xml"),p+xml.substring(cut,end)+"</p>",StandardOpenOption.CREATE_NEW);
    Files.writeString(dir.resolve("chapter.xml"),"<div"+ns+">"+
        include+"first.xml'/>"+include+"second.xml'/></div>",StandardOpenOption.CREATE_NEW);
    Files.writeString(dir.resolve("master.xml"),xml.substring(0,body)+"<text><body>"+
        include+"chapter.xml'/></body></text></TEI>",StandardOpenOption.CREATE_NEW);
    return Files.writeString(dir.resolve("project.xml"),
        "<project version='1'><edition file='master.xml'/><witnesses base='A'>"+
        "<witness id='A'/><witness id='B'/><witness id='C'/></witnesses></project>",StandardOpenOption.CREATE_NEW);
  }

  static void pair(Reading r,int offset,int line) {
    for(String id:List.of("A","B","C")) {
      var frame=r.frame(id,offset);
      String image=id+(id.equals("B") && line>=3?"2":"1")+".png";
      if(!frame.url().endsWith(image) || frame.regions().size()!=1 ||
          frame.regions().get(0).position()!=r.assembledText.indexOf("<lb edRef=\"#"+id+"\" facs=\"#"+id+"L"+line+"\""))
        throw new IllegalStateException("Mismatch "+id+" "+line);
    }
  }

  static void check(Path dir) throws Exception {
    for (var e : hashes.entrySet())
      if (!e.getValue().equals(ProjectEdit.hash(dir.resolve(e.getKey()))))
        throw new IOException("Démonstration modifiée · " + e.getKey());
  }

  static String id(Path dir) {
    String name = dir.getFileName().toString();
    return name.startsWith("Recette-0.31.0-")
        ? name.substring("Recette-0.31.0-".length())
        : Long.toString(System.currentTimeMillis());
  }

  static Path write(Path dir, String type, String data) throws IOException {
    return Files.writeString(
        dir.resolve(type + "-0.31.0-" + id(dir) + ".txt"), data, StandardOpenOption.CREATE_NEW);
  }

  interface Fetch {
    BufferedImage load(URI uri) throws Exception;
  }

  static String network(Fetch fetch) {
    StringBuilder out = new StringBuilder("Varians pour Oxygen 0.31.0 · HTTPS\n");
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
