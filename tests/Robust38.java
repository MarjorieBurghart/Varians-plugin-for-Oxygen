// SPDX-License-Identifier: Apache-2.0
package varians;

import java.awt.image.BufferedImage;
import java.net.URI;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.SwingUtilities;

public class Robust38 {
  static int checks;
  static void check(boolean b,String label){
    if(!b)throw new AssertionError(label);
    checks++;
  }
  static void images()throws Exception{
    check(Resources.stride(8000,5000,0,40000000)==1,"threshold");
    check(Resources.stride(10000,8000,0,40000000)==2,"large");
    check(Resources.stride(1,80000000,0,5000000)==16,"narrow");
    var attempts=new AtomicInteger();
    var store=new TileStore(10000,Runnable::run,u->{
      if(attempts.incrementAndGet()==1)throw new OutOfMemoryError("synthetic");
      return new BufferedImage(10,10,BufferedImage.TYPE_INT_RGB);
    });
    URI uri=Path.of("demonstration/A1.png").toUri();
    check(store.image(uri).isCompletedExceptionally()&&store.loading.isEmpty(),"out of memory");
    check(store.image(uri).join().getWidth()==10&&attempts.get()==2,"retry");
    var image=Resources.sampled(uri,40);
    int stride=Resources.strideOf(image);
    check(stride>1 && Math.max(image.getWidth(),image.getHeight())<=40,"decode");
    SwingUtilities.invokeAndWait(()->{
      var pic=new WitnessPanel.Picture();
      pic.image=image;
      var box=new Sync.Box(10,20,30,40);
      var px=pic.pixels(new Reading.Region(box,null,0,""));
      check(Math.abs(px.x*stride-10)<1e-6&&Math.abs(px.height*stride-40)<1e-6,"pixel coordinates");
      px=pic.pixels(new Reading.Region(box,new Sync.Scale(0,0,100,100),0,""));
      check(Math.abs(px.x-image.getWidth()*.1)<1e-6,"grid coordinates");
    });
  }
  static void compatibility(Path root)throws Exception{
    Path config=root.resolve("project.xml");
    String project="<project version='2'><edition file='main.xml'/><witnesses base='A'><witness id='A'><images type='FILES'><image file='a.png' surface='a'/><image file='b.png' surface='b'/></images></witness><witness id='B'><images type='files'><image file='c.png' surface='c'/></images></witness></witnesses></project>";
    Files.writeString(config,project);
    String xml="<TEI xmlns='http://www.tei-c.org/ns/1.0'><text><body><p><pb edRef='#A #B' facs='#a #c'/>one<pb edRef='#A' facs='#a #b'/>two</p></body></text></TEI>";
    Files.writeString(root.resolve("main.xml"),xml);
    var sync=Sync.project(config);
    var pages=sync.pages(xml.indexOf("one"));
    check(pages.get("A").image().endsWith("/a.png")&&pages.get("B").image().endsWith("/c.png"),"owned targets");
    check(sync.pages(xml.indexOf("two")).get("A").image().isEmpty(),"ambiguous targets");
    check(sync.report().toString().contains("multiple_facs")&&sync.report().toString().contains("project_version"),"diagnostics");
    Files.writeString(config,"<!DOCTYPE project>"+project);
    check(Diagnostics.inspect(config).contains("doctype_blocked"),"doctype");
    String cache="""
      {"_format":"varians-iiif-manifest-cache","manifest":{"items":[{"type":"Canvas","width":900.75,"items":[{"items":[{"body":{"id":"https://example.org/page"}}]}]}]}}
      """;
    check(Resources.manifest(cache,"https://example.org/m").get(0).width()==900,"width");
    try{
      Resources.manifest(cache.replace("\"manifest\":","\"source\":\"other\",\"manifest\":"),"https://example.org/m");
      throw new AssertionError("foreign cache");
    }catch(IllegalArgumentException expected){checks++;}
    Files.writeString(config,project.replace("type='FILES'","type='IIIF' manifest='http://example.org/m'"));
    check(Diagnostics.inspect(config).contains("http_blocked"),"HTTP");
  }
  public static void main(String[] args)throws Exception{
    images();
    Path temp=Files.createTempDirectory("compat38");
    try{compatibility(temp);}
    finally{try(var files=Files.walk(temp)){for(Path p:files.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}}
    System.out.println("OK #10 C3 C4 "+checks);
  }
}
