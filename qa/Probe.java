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
    Path dir = Files.createTempDirectory(root, "Recette-0.39.0-");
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

  /** Extend the private demo with two independent sets of three alignments. */
  static Path segmented(Path demo) throws Exception {
    Path config=split(demo);
    Path root=Files.createDirectory(config.resolveSibling("alignments"));
    Path part=Files.createDirectory(root.resolve("second"));
    String project=Files.readString(config).replace("</project>",
        "<parts><part name='second' base='B'/></parts></project>");
    project=project.replace("<witness id='A'/>","<witness id='A'><images type='files'><image file='A1.png'/></images></witness>")
        .replace("<witness id='C'/>","<witness id='C'><images type='iiif' manifest='manifest.json' localCopy='true'/></witness>");
    Path master=config.resolveSibling("master.xml");
    Files.writeString(master,Files.readString(master).replace("url=\"","url=\"decoy-"));
    Files.writeString(config.resolveSibling("manifest.json"),"""
        {"items":[{"type":"Canvas","items":[]},{"type":"Canvas","id":"https://example.org/c",
        "items":[{"items":[{"body":{"type":"Image","id":"https://example.org/c.png"}}]}]}]}
        """);
    Path cache=Files.createDirectories(config.resolveSibling("iiif/local/C"));
    String copy="0000000000000000000000000000000c.png";
    Files.copy(config.resolveSibling("C1.png"),cache.resolve(copy));
    Files.writeString(cache.resolve("index.json"),"""
        {"format":"varians-iiif-local-1","images":{"c":{"source":"https://example.org/c.png","file":"%s"}}}
        """.formatted(copy));
    Files.writeString(config,project,StandardOpenOption.TRUNCATE_EXISTING);
    for(boolean separate:List.of(false,true)){
      String pivot=separate?"B":"A", page=separate?"part":"edition";
      for(String id:List.of("A","B","C")){
        String surface=id+(separate && id.equals("B")?"2":"1");
        var rows=new StringJoiner(",");
        for(int i=1;i<=3;i++){
          int y=171+(id.equals("B")?150*(i-1):128*(i-1+(separate?3:0)));
          rows.add(("""
              {"line":%d,"base_keys":["%s::%d"],"bbox":{"hpos":100,"vpos":%d,"width":740,"height":67}}
              """).formatted(i,page,i,y));
        }
        String json=("""
            {"meta":{"format":"tei-manuscript-alignment","format_version":1,
            "witness":"%s","base_witness":"%s"},
            "pages":[{"id":"%s","tei_surface_id":"%s","lines":[%s]}]}
            """).formatted(id,pivot,page,surface,rows);
        if(id.equals("B"))json=json.replace("\"lines\":","\"image\":{\"type\":\"file\",\"path\":\""+surface+".png\"},\"lines\":");
        if(id.equals("C"))json=json.replace("\"lines\":","\"image\":{\"canvas\":\"https://example.org/c\"},\"lines\":");
        Files.writeString((separate?part:root).resolve(id+".json"),json,StandardOpenOption.CREATE_NEW);
      }
    }
    return config;
  }

  // Generated only in the new QA directory, never in the current edition.
  static Path large(Path demo,int mib)throws IOException {
    if(mib!=5 && mib!=10)throw new IllegalArgumentException();
    Path file=demo.resolveSibling("author-"+mib+".xml");
    try(var writer=Files.newBufferedWriter(file,StandardOpenOption.CREATE_NEW)){
      writer.write("<TEI xmlns='http://www.tei-c.org/ns/1.0'><teiHeader><fileDesc>"+
          "<titleStmt><title>QA</title></titleStmt><publicationStmt><p>QA</p></publicationStmt>"+
          "<sourceDesc><p>QA</p></sourceDesc></fileDesc></teiHeader><text><body>");
      String row="<p><lb edRef='#A'/>"+"x".repeat(233)+"</p>";
      for(int i=0;i<4096*mib;i++)writer.write(row);
      writer.write("</body></text></TEI>");
    }
    return file;
  }

  static void segmentPair(Reading r,int offset,int line) throws Exception {
    boolean separate=line>=3;
    String base=separate?"B":"A";
    String key=(separate?"part":"edition")+"::"+(1+line%3);
    int target=NativeRun.mark(r,base+"L"+line);
    var links=r.sync.lines(offset);
    if(links.size()!=3 || !links.get(0).witness().equals(base)
        || r.sync.pivotPositions().size()!=3 || r.toEditor(target)<0)
      throw new IllegalStateException("Segment pivot "+base+" "+line);
    for(String id:List.of("A","B","C")){
      var frame=r.frame(id,offset);
      String image=id+(separate && id.equals("B")?"2":"1")+".png";
      int y=171+(id.equals("B")?150*(line%3):128*line);
      if(id.equals("C"))image="iiif/local/C/0000000000000000000000000000000c.png";
      String expected=hashes.get(id.equals("C")?"A1.png":image);
      if(!frame.url().startsWith("file:") || !frame.url().endsWith("/"+image) || !frame.label().equals(key)
          || !expected.equals(FileDigest.hash(Path.of(URI.create(frame.url()))))
          || frame.regions().size()!=1 || frame.regions().get(0).position()!=target
          || frame.regions().get(0).box().y()!=y || !r.sync.positions(id,key).equals(List.of(target)))
        throw new IllegalStateException("Segment inverse "+id+" "+key);
    }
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
      if (!e.getValue().equals(FileDigest.hash(dir.resolve(e.getKey()))))
        throw new IOException("Démonstration modifiée · " + e.getKey());
  }

  static String id(Path dir) {
    String name = dir.getFileName().toString();
    return name.startsWith("Recette-0.39.0-")
        ? name.substring("Recette-0.39.0-".length())
        : Long.toString(System.currentTimeMillis());
  }

  static Path write(Path dir, String type, String data) throws IOException {
    return Files.writeString(
        dir.resolve(type + "-0.39.0-" + id(dir) + ".txt"), data, StandardOpenOption.CREATE_NEW);
  }

  interface Fetch {
    BufferedImage load(URI uri) throws Exception;
  }

  static String network(Fetch fetch) {
    StringBuilder out = new StringBuilder("Varians pour Oxygen 0.39.0 · HTTPS\n");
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
