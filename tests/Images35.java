// SPDX-License-Identifier: Apache-2.0
package varians;

import java.nio.file.*;
import java.util.*;

public final class Images35 {
  static int checks, failures;
  static Path root, config, edition;
  static String xml;
  static String remote="https://example.org/";
  static void check(boolean ok,String name){
    checks++;
    if(!ok){ failures++; System.err.println("FAIL "+name); }
  }
  static String canvas(String id,String label,String image){
    return """
        {"type":"Canvas","id":"%s","label":{"en":["%s"]},
         "items":[{"items":[{"body":{"type":"Image","id":"%s","service":{"id":"%s","type":"ImageService3"}}}]}]}
        """.formatted(remote+id,label,remote+image+".jpg",remote+"svc/"+image);
  }
  static String files="<images type='files'><image file='a.png'/><image file='b.png'/><image file='c.png'/></images>";
  static String iiif(String attrs,String links){
    return "<images type='iiif' manifest='manifest.json' "+attrs+">"+links+"</images>";
  }
  static Reading load(String rule,String... blocks)throws Exception{
    Files.writeString(config,"<project version='1'><edition file='xml/main.xml'/><witnesses base='A'><witness id='A'"
        +(blocks.length==0?"":" alignment='a.json'")+">"+rule+"</witness></witnesses></project>");
    StringJoiner pages=new StringJoiner(",");
    for(int i=0;i<blocks.length;i++) pages.add("""
       {"id":"p%d",%s"lines":[{"line":1,"bbox":{"hpos":1,"vpos":2,"width":5,"height":6}}]}
       """.formatted(i+1,blocks[i].isEmpty()?"":blocks[i]+","));
    Files.writeString(root.resolve("a.json"),"""
        {"meta":{"format":"tei-manuscript-alignment","format_version":1},"pages":[%s]}
        """.formatted(pages));
    return new Reading(edition,config,xml,null);
  }
  static String ref(String id){return "\"image\":{\"canvas\":\""+remote+id+"\"}";}
  static void expect(Reading r,String... names){
    for(int i=0;i<names.length;i++){
      int pos=xml.indexOf("word"+i);
      String actual=r.frame("A",pos).url();
      check(names[i].isEmpty()?actual.isEmpty():actual.equals(names[i]),"word"+i+" "+actual+" expected "+names[i]);
      if(names[i].isEmpty())check(r.frame("A",pos).regions().isEmpty(),"no stale region "+i);
      check(r.sync.lines(pos).size()==1,"retain line "+i);
    }
  }
  // Synthetic golden data from Varians 1ead219. Only expected targets, no Python runtime.
  static void parity()throws Exception{
    var data=Resources.map(Json.parse(Files.readString(Path.of("tests/images35.json"))));
    Files.writeString(root.resolve("manifest.json"),Resources.str(data.get("manifest")));
    int total=0;
    for(Object item:Resources.list(data.get("cases"))){
      var row=Resources.map(item);
      Files.writeString(config,"<project version='1'><edition file='xml/main.xml'/><witnesses base='A'><witness id='A'>"
          +row.get("rule")+"</witness></witnesses></project>");
      var policy=new Bindings(config).policies.get("A");
      var urls=policy.resolvePages(Project.read(config).witnesses().get(0),Resources.list(row.get("pages")));
      var expected=Resources.list(row.get("expected"));
      if(expected.size()!=urls.length)throw new AssertionError("Page count");
      for(int i=0;i<urls.length;i++){
        String target=Resources.str(expected.get(i));
        if(!target.isEmpty()&&!target.startsWith("https:"))target=root.resolve(target).toUri().toString();
        check(target.equals(urls[i]),row.get("scenario")+" "+total+" "+urls[i]+" expected "+target);
        total++;
      }
    }
    if(total!=228)throw new AssertionError("Incomplete matrix");
  }

  static void run()throws Exception{
    config=root.resolve("project.xml");
    edition=Files.createDirectories(root.resolve("xml")).resolve("main.xml");
    xml="<TEI xmlns='http://www.tei-c.org/ns/1.0'><facsimile><surface xml:id='s'><graphic url='wrong.png'/></surface></facsimile><text><body><p>";
    for(int i=0;i<3;i++)xml+="<pb edRef='#A' facs='#s'/><lb edRef='#A'/>word"+i;
    xml+="</p></body></text></TEI>";
    Files.writeString(edition,xml);
    for(String name:List.of("a.png","b.png","c.png","été 1.png"))Files.copy(Path.of("exemple/page.png"),root.resolve(name));
    String a=root.resolve("a.png").toUri().toString(), b=root.resolve("b.png").toUri().toString(), c=root.resolve("c.png").toUri().toString();
    var off=load("<images type='none'/>",ref("a"),"","");
    expect(off,"","","");
    check(off.hits.isEmpty() && off.sync.pages(xml.indexOf("word0")).get("A").image().isEmpty(),"none blocks TEI hits");
    expect(load("","\"image\":{\"type\":\"file\",\"path\":\"été 1.png\"}","\"image\":{\"type\":\"file\",\"file\":\"a.png\"}","\"image\":{\"type\":\"none\"}"),
        root.resolve("été 1.png").toUri().toString(),a,"");
    expect(load("","\"image\":{\"type\":\"iiif\",\"url\":\"https://example.org/a\"}","\"iiif\":{\"service\":\"https://example.org/x\",\"iiif_version\":1}","\"image\":{\"type\":\"iiif\",\"id\":\"https://example.org/c\"}"),
        remote+"a",remote+"x/full/full/0/native.jpg",remote+"c");
    var detached=load(files);
    for(int i=0;i<3;i++)check(detached.frame("A",xml.indexOf("word"+i)).url().equals(List.of(a,b,c).get(i)),"files without OCR "+i);
    check(load("<images type='none'/>").frame("A",xml.indexOf("word0")).url().isEmpty(),"none without JSON");
    expect(load(files,"","",""),a,b,c);
    expect(load(files,"","\"alto_source_image\":\"a.tif\"",""),b,a,c);
    expect(load("<images type='files'><image file='a.png'/></images>","","",""),a,"","");
    var manifest="{\"items\":[{\"type\":\"Canvas\",\"items\":[]},"+canvas("one","1r","a")+","+canvas("two","2r","b")+","+canvas("three","2r","c")+"]}";
    Files.writeString(root.resolve("manifest.json"),manifest);
    check(Resources.manifest(manifest,"").get(0).ordinal()==1,"skip empty canvas");
    var v2=Resources.manifest("{\"sequences\":[{\"canvases\":[{},{\"images\":[{\"resource\":{\"@id\":\"https://example.org/v2\"}}]}]}]}","");
    check(v2.get(0).ordinal()==1 && v2.get(0).id().equals("iiif-0002"),"v2 raw ID vs surface");
    String all=iiif("","");
    expect(load(all,ref("three"),ref("one"),ref("two")),remote+"svc/c/full/max/0/default.jpg",remote+"svc/a/full/max/0/default.jpg",remote+"svc/b/full/max/0/default.jpg");
    expect(load(all,ref("one"),ref("one"),"\"label\":\"2r\""),"","","");
    expect(load(all,"\"image\":{\"service\":\"https://example.org/svc/b\"}","\"label\":\"1r\"",""),remote+"svc/b/full/max/0/default.jpg",remote+"svc/a/full/max/0/default.jpg","");
    expect(load(iiif("","<pageLink page='p1' canvas='https://example.org/two'/><ocrLink file='ocr/x.xml' canvas='https://example.org/one'/>"),
        ref("one"),"\"alto_source_file\":\"ocr/x.xml\"",ref("two")),remote+"svc/b/full/max/0/default.jpg",remote+"svc/a/full/max/0/default.jpg","");
    expect(load(iiif("selectionMode='selected'","<canvas ref='https://example.org/two'/>"),ref("one"),ref("two"),""),"",remote+"svc/b/full/max/0/default.jpg","");
    var dir=Files.createDirectories(root.resolve("iiif/local/A"));
    String name="0123456789abcdef0123456789abcdef.png";
    Files.copy(root.resolve("a.png"),dir.resolve(name));
    Files.writeString(dir.resolve("index.json"),"""
        {"format":"varians-iiif-local-1","images":{"key":{"source":"https://example.org/svc/a/full/max/0/default.jpg","file":"%s"}}}
        """.formatted(name));
    expect(load(iiif("localCopy='true'",""),ref("one"),ref("two"),ref("three")),dir.resolve(name).toUri().toString(),remote+"svc/b/full/max/0/default.jpg",remote+"svc/c/full/max/0/default.jpg");
    var weak=load(all,"\"image\":{\"label\":\"1r\"}","\"image\":{\"id\":\"https://example.org/stale\",\"label\":\"1r\"}","\"image\":{\"url\":\"https://EXAMPLE.org/svc/b/full/800,/0/default.jpg#x\"}");
    expect(weak,remote+"svc/a/full/max/0/default.jpg","",remote+"svc/b/full/max/0/default.jpg");
    check(weak.sync.backup(remote+"svc/b/full/max/0/default.jpg").equals(remote+"b.jpg"),"direct derivative as backup");
    expect(load("","\"image\":{\"type\":\"file\",\"path\":\"deleted.png\",\"remote_iiif\":{\"type\":\"iiif\",\"image\":\"https://example.org/c\"}}","",""),remote+"c",root.resolve("xml/wrong.png").toUri().toURL().toString(),root.resolve("xml/wrong.png").toUri().toURL().toString());
    var sample=Path.of("exemple-02/project.xml").toRealPath();
    var part=sample.resolveSibling("part.xml");
    var r=new Reading(part,sample,Files.readString(part),null);
    check(r.frame("B",r.toXml(r.source.indexOf("gamma"))).url().equals(remote+"b.jpg"),"existing PAGE and IIIF");
  }
  public static void main(String[] args)throws Exception{
    root=Files.createTempDirectory("images 35 ").toRealPath();
    try { run(); parity(); } finally {
      try(var stream=Files.walk(root)){for(Path p:stream.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}
    }
    if(failures>0)throw new AssertionError(failures+"/"+checks);
    System.out.println("OK #10 B2 "+checks+" image checks");
  }
}
