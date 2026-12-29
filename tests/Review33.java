// SPDX-License-Identifier: Apache-2.0
package varians;

import java.nio.file.*;
import java.util.*;

public class Review33 {
  static int failures;
  static void check(boolean ok, String label) {
    if (!ok) { System.err.println("FAIL " + label); failures++; }
  }
  static void exercise(Path root) throws Exception {
    Path cfg=root.resolve("project.xml"), file=root.resolve("édition test.xml");
    String project=Files.readString(cfg).replace("id=\"A\"", "id=\"A\" siglum=\"1760\"")
        .replace("id=\"B\"", "id=\"B\" siglum=\"β\"");
    Files.writeString(cfg,project);
    String a=Files.readString(root.resolve("a.json")), b=Files.readString(root.resolve("b.json"));
    String xml=Files.readString(file);
    int pos=xml.indexOf("alpha");
    for(String test:List.of("siglum","missing","mismatch","pivot","foreign","decimal","fraction","large","invalid")){
      String first=a, second=b;
      switch(test){
        case "siglum" -> {
          first=a.replace("\"A\"","\"1760\"").replace("\"base_witness\": \"1760\"","\"base_witness\": \"other\"");
          second=b.replace("\"B\"","\"β\"").replace("\"A\"","\"1760\"");
        }
        case "missing" -> {
          first=a.replace("\"witness\": \"A\", ","");
          second=b.replace("\"base_witness\": \"A\", ","");
        }
        case "mismatch" -> second=b.replace("\"B\"","\"Lyon\"");
        case "pivot" -> second=b.replace("\"A\"","\"other\"");
        case "foreign" -> first=a.replace("tei-manuscript-alignment","unrelated");
        case "decimal" -> second=b.replace("\"order\": 2","\"order\": 2.0");
        case "fraction" -> second=b.replace("\"order\": 2","\"order\": 1.5");
        case "large" -> second=b.replace("\"order\": 2","\"order\": 2147483648");
        case "invalid" -> second=b.replace("\"order\": 2","\"order\": \"x\"");
      }
      Files.writeString(root.resolve("a.json"),first);
      Files.writeString(root.resolve("b.json"),second);
      var r=new Reading(file,cfg,xml,null);
      var lines=r.sync.lines(pos);
      if(test.equals("foreign")) { check(lines.isEmpty(),"unknown format"); continue; }
      check(lines.size()==3,test+" keeps links");
      String rows=r.sync.report().toString();
      check(rows.contains("witness_mismatch")==test.equals("mismatch"),test+" witness");
      check(rows.contains("pivot_mismatch")==test.equals("pivot"),test+" pivot");
      if(test.equals("pivot")||test.equals("mismatch"))
        check(!r.frame("B",pos).notice().isEmpty(),test+" visible");
      check(rows.contains("invalid_order")==Set.of("fraction","large","invalid").contains(test),test+" order");
      if(test.equals("decimal") && lines.size()==3) check(lines.get(1).key().equals("q::7"),"exact order");
      try { check(Sync.project(cfg).lines(pos).size()==3,test+" strict"); }
      catch(Exception e) {check(false,test+" strict "+e);}
    }
  }
  public static void main(String[] args) throws Exception {
    Path root=Files.createTempDirectory("review33");
    try(var files=Files.list(Path.of("exemple"))){
      for(Path p:files.toList()) Files.copy(p,root.resolve(p.getFileName()));
      exercise(root.toRealPath());
    } finally {
      try(var paths=Files.walk(root)){
        for(Path p:paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
      }
    }
    for(String bad:List.of("","[","{\"x\":","\"a\\","\"\\u12","\"\\u+001\"","\"\\uZZZZ\"",
        "\"\\uD800\"","\"\\uDC00\"","\"\uD800x\"","{\"x\":1,\"x\":2}","[1]x")){
      try { Json.parse(bad); check(false,"invalid JSON accepted"); }
      catch(IllegalArgumentException e){check(e.getMessage().contains("UTF-16"),"JSON position");}
      catch(RuntimeException e){check(false,"JSON "+e.getClass());}
    }
    check("𝔄".equals(Json.parse("\"\\uD835\\uDD04\"")),"Unicode pair");
    check("𝔄".equals(Json.parse("\"𝔄\"")),"Unicode literal");
    if(failures!=0) throw new AssertionError(failures);
    System.out.println("OK #10 A3 C1 C2");
  }
}
