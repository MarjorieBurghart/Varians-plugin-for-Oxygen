// SPDX-License-Identifier: Apache-2.0
package varians;

import java.nio.file.*;
import java.util.*;

public final class Segments34 {
  static Path root;
  static String ns=" xmlns='http://www.tei-c.org/ns/1.0' xmlns:xi='http://www.w3.org/2001/XInclude'";
  static String inc(String f){return "<xi:include href='"+f+".xml'/>";}
  static String pair(String s){return "<lb edRef='#A'/><lb edRef='#B'/>"+s;}
  static Path write(String name,String s)throws Exception{
    Path p=root.resolve(name);
    Files.createDirectories(p.getParent());
    return Files.writeString(p,s);
  }
  static Path config(String parts)throws Exception{
    return write("project.xml","<project version='1'><edition file='master.xml'/><witnesses base='A'>"
      +"<witness id='A'/><witness id='B'/><witness id='C'/></witnesses>"+parts+"</project>");
  }
  static String json(String id,String pivot,String page){
    return "{\"meta\":{\"format\":\"tei-manuscript-alignment\",\"format_version\":1,\"witness\":\""
      +id+"\",\"base_witness\":\""+pivot+"\"},\"pages\":[{\"id\":\""+page
      +"\",\"lines\":[{\"line\":1,\"base_keys\":[\""+page+"::1\"]},{\"line\":2,\"base_keys\":[\""+page+"::2\"]}]}]}";
  }
  static void files(String base)throws Exception{
    for(String id:List.of("A","B")) write("alignments/s02/"+id+".json",json(id,base,"part"));
  }
  static Reading read(Path file,Path cfg,boolean author)throws Exception{
    String xml=Files.readString(file);
    return new Reading(file,cfg,xml,author?Reading.anchors(xml):null);
  }
  static void expect(boolean ok,String label){if(!ok)throw new AssertionError(label);}
  static void line(Reading r,String word,String base,String key){
    int pos=r.toXml(r.source.indexOf(word));
    var lines=r.sync.lines(pos);
    expect(lines.size()==2 && lines.get(0).witness().equals(base) && lines.get(0).key().equals(key),word+" "+lines);
    var inverse=r.sync.positions(lines.get(1).witness(),key);
    expect(inverse.size()==1 && inverse.get(0).equals(r.sync.lastPivot(pos)),word+" inverse");
    int local=r.toEditor(inverse.get(0));
    expect(local>=0 && r.sync.lines(r.toXml(local)).equals(lines),word+" round trip");
  }
  public static void main(String[] args)throws Exception{
    root=Files.createTempDirectory("Parties 𝔄 ").toRealPath();
    try{
      var master=write("master.xml","<TEI"+ns+"><text><body>"+inc("s01")+inc("s02")+pair("end")+"</body></text></TEI>");
      var first=write("s01.xml","<p"+ns+">"+pair("alpha")+"</p>");
      var second=write("s02.xml","<div"+ns+">"+pair("beta")+inc("sub/leaf")+"</div>");
      var leaf=write("sub/leaf.xml","<p"+ns+">"+pair("gamma")+"</p>");
      for(String id:List.of("A","B")) write("alignments/"+id+".json",json(id,"A","global"));
      files("A");
      Path cfg=config("");
      line(read(second,cfg,false),"beta","A","part::1");
      line(read(master,cfg,false),"end","A","global::2");
      files("B");
      String decl="<parts><part name='s02' base='B'/><part name='s02' base='A'/><part name='s01'/>"
        +"<part name='missing' base='B'/></parts>";
      config(decl);
      String full=Assembly.open(master).xml();
      var all=Reading.anchors(full);
      int caret=full.indexOf("gamma");
      var expanded=new Reading(master,cfg,Files.readString(master),all,null,caret);
      expect(expanded.sync.lines(expanded.toXml(caret)).get(0).key().equals("part::2")
          && !expanded.needsSegment(expanded.toXml(caret))
          && expanded.needsSegment(expanded.toXml(full.indexOf("end"))),"expanded Author master");
      expect(Sync.project(cfg).pivotPositions().size()==2,"strict count");
      for(boolean author:List.of(false,true)){
        line(read(first,cfg,author),"alpha","A","global::1");
        var r=read(second,cfg,author);
        line(r,"beta","B","part::1");
        line(read(leaf,cfg,author),"gamma","B","part::2");
        expect(r.sync.positions("B","global::1").isEmpty(),"no leakage");
        expect(r.displayed.contains("C") && !r.frame("C",r.toXml(r.source.indexOf("beta"))).caption().isBlank(),"absent witness");
        expect(r.sync.report().toString().contains("unknown_part"),"undeclared part");
      }
      var one=read(first,cfg,false);
      var two=read(second,cfg,false);
      javax.swing.SwingUtilities.invokeAndWait(()->{
        var panel=new WitnessPanel(0,(url,reply)->{},x->{});
        panel.managed=true;
        panel.update(one,one.toXml(one.source.indexOf("alpha")));
        panel.witness.setSelectedItem("C");
        panel.picture.automatic=false;
        panel.picture.factor=2;
        panel.update(null,-1);
        panel.update(two,two.toXml(two.source.indexOf("beta")));
        expect("C".equals(panel.witness.getSelectedItem()) && panel.picture.factor==2
            && !panel.picture.automatic && panel.url.isEmpty()
            && panel.status.getText().equals(Lang.t("oxygen.msg.absentText")),"panel state and absence");
      });
      write("alt/s02.xml","<p"+ns+">other</p>");
      write("master.xml",Files.readString(master).replace("</body>",inc("alt/s02")+"</body>"));
      write("alignments/s02/Z.json","{}");
      files("A");
      config("<parts><part name='s02' base='X'/></parts>");
      var r=read(second,cfg,false);
      line(r,"beta","A","part::1");
      for(String code:List.of("unknown_base","unknown_witness","duplicate_name"))
        expect(r.sync.report().toString().contains(code),code);
      Files.delete(root.resolve("alignments/s02/A.json"));
      expect(read(second,cfg,false).sync.report().toString().contains("no_base_alignment"),"missing base");
      line(read(first,cfg,false),"alpha","A","global::1");
      files("A");
      write("alignments/s02/B.json","{");
      expect(read(second,cfg,false).sync.diagnostics.unavailable.contains("B"),"broken secondary");
      line(read(master,cfg,false),"end","A","global::2");
      System.out.println("OK #10 A1 A2 segments, overrides, diagnostics, Text and Author");
    } finally {
      try(var paths=Files.walk(root)){for(Path p:paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);}
    }
  }
}
