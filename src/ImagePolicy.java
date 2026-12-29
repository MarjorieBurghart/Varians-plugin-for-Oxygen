// SPDX-License-Identifier: Apache-2.0
package varians;

import static varians.Project.*;
import static varians.Resources.*;
import java.net.URI;
import java.nio.file.*;
import java.util.*;
import java.text.Normalizer;
import org.w3c.dom.Element;

/** Resolve page identities before indexing lines. No download or project writes. */
final class ImagePolicy {
  final Path root;
  final String id;
  final List<String> warnings;
  final Map<String,Canvas> canvases=new LinkedHashMap<>();
  final Map<String,String> manual=new HashMap<>();
  final Map<Path,Set<String>> ocr=new HashMap<>();
  final Map<String,String> copies=new HashMap<>();
  boolean available, blocked, restricted;

  ImagePolicy(Path root,String id,List<String> warnings){
    this.root=root;
    this.id=id;
    this.warnings=warnings;
  }

  static String labelText(Object value){
    if(value instanceof List<?>)return labelText(first(value));
    if(value instanceof Map<?,?> m){
      for(String k:List.of("@value","fr","en","none","und"))
        if(m.containsKey(k))return labelText(m.get(k));
      for(Object v:m.values()){String text=labelText(v); if(!text.isBlank())return text;}
      return "";
    }
    return str(value);
  }

  static String request(String service,int version){
    if(service.isBlank()) return "";
    return service.replaceFirst("/+$","")+"/full/"+(version==3?"max":"full")+
        (version==1?"/0/native.jpg":"/0/default.jpg");
  }

  static Path store(Path root,String id){
    String name=Bindings.cache(root,id).getFileName().toString();
    return root.resolve("iiif/local").resolve(name.substring(0,name.length()-".manifest.json".length()));
  }

  private void readCopies(){
    Path dir=store(root,id), index=dir.resolve("index.json");
    if(!Files.isRegularFile(index)) return;
    try {
      var data=map(Json.parse(Safety.text(index,Safety.MANIFEST_BYTES)));
      if(!"varians-iiif-local-1".equals(data.get("format"))) return;
      var entries=map(data.get("images"));
      var bySource=new HashMap<String,List<Map<?,?>>>();
      for(Object obj:entries.values()){
        var item=map(obj);
        bySource.computeIfAbsent(str(item.get("source")),x->new ArrayList<>()).add(item);
      }
      for(Canvas c:canvases.values()){
        String source=c.service().isEmpty()?c.image():request(c.service(),c.version());
        var matches=bySource.getOrDefault(source,List.of());
        if(matches.isEmpty()) continue;
        var chosen=matches.size()==1?matches.get(0):map(entries.get(cacheKey(c)));
        String file=str(chosen.get("file"));
        if(!source.equals(chosen.get("source")) || !file.matches("[0-9a-f]{32}[.][a-z0-9]+")) continue;
        Path local=dir.resolve(file);
        if(Files.isRegularFile(local,LinkOption.NOFOLLOW_LINKS) && Files.size(local)>0
            && local.toRealPath().startsWith(root.toRealPath()))
          copies.put(c.id(),local.toUri().toString());
      }
    } catch(Exception e){warnings.add("local_copy_unavailable · "+id);}
  }

  // The cache index uses the SHA-256 of a sorted, UTF-8 JSON object.
  private static String quote(String s){
    return s.isEmpty()?"null":"\""+s.replace("\\","\\\\").replace("\"","\\\"")+"\"";
  }
  static String cacheKey(Canvas c) throws Exception {
    String data="{\"canvas\": "+quote(c.id().equals(c.rawPage())?"":c.id())+
        ", \"height\": "+(c.height()>0?c.height():"null")+", \"iiif_version\": "+c.version()+
        ", \"image\": "+quote(c.image())+", \"service\": "+quote(c.service())+
        ", \"width\": "+(c.width()>0?c.width():"null")+"}";
    return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
        .digest(data.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
  }

  final Map<String,String> alternatives=new HashMap<>();
  private String prefer(String primary,String backup){
    if(primary.isEmpty())return backup;
    if(!backup.isEmpty()&&!backup.equals(primary))
      alternatives.merge(primary,backup,(a,b)->a.equals(b)?a:"");
    return primary;
  }
  String url(Canvas c){
    String remote=prefer(request(c.service(),c.version()),c.image());
    return prefer(copies.getOrDefault(c.id(),""),remote);
  }

  void configure(Element images) throws Exception {
    String source=a(images,"manifest").strip();
    if(source.startsWith("http://"))warnings.add("http_blocked · "+id+" · "+Lang.t("oxygen.msg.scheme"));
    restricted="selected".equalsIgnoreCase(a(images,"selectionMode").strip());
    Path path=Bindings.cache(root,id);
    if(!Files.isRegularFile(path) && !source.contains(":") && !source.isBlank()) path=root.resolve(source);
    if(!Files.isRegularFile(path)){
      warnings.add("manifest_unavailable · "+id);
      blocked=restricted;
      return;
    }
    var selected=new HashSet<String>();
    for(var e:children(images,"canvas")) selected.add(a(e,"ref").strip());
    var seen=new HashSet<String>();
    for(Canvas c:manifest(Safety.text(path,Safety.MANIFEST_BYTES),source)){
      require(seen.add(c.id()),"duplicate_canvas · "+c.id());
      if(!restricted || selected.contains(c.id())) canvases.put(c.id(),c);
    }
    require(!restricted || seen.containsAll(selected),"unknown_canvas");
    available=true;
    for(var e:children(images,"pageLink")){
      String pid=a(e,"page").strip(), key=a(e,"canvas").strip();
      if(pid.isEmpty() || key.isEmpty()) continue;
      require(canvases.containsKey(key) && manual.getOrDefault(pid,key).equals(key),"invalid_page_link");
      manual.put(pid,key);
    }
    require(new HashSet<>(manual.values()).size()==manual.size(),"duplicate_page_link");
    for(var e:children(images,"ocrLink")){
      String key=a(e,"canvas").strip(), file=a(e,"file").strip();
      if(!file.isEmpty() && canvases.containsKey(key))
        ocr.computeIfAbsent(resolve(file),k->new HashSet<>()).add(key);
    }
    if("true".equalsIgnoreCase(a(images,"localCopy")))readCopies();
  }

  Path resolve(String path){
    Path p=root.resolve(path).normalize();
    try {return p.toRealPath();} catch(java.io.IOException e){return p;}
  }

  private static String stem(Object value){
    String s=str(value).replace('\\','/');
    return s.substring(s.lastIndexOf('/')+1).replaceFirst("[.][^.]+$","")
        .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]","");
  }

  private static void local(List<Image> images,List<?> pages,String[] result){
    var names=new HashMap<String,Set<Integer>>();
    var free=new LinkedHashSet<Integer>();
    for(int i=0;i<images.size();i++){
      free.add(i);
      var im=images.get(i);
      for(String key:List.of(stem(im.file()),stem(im.label())))
        if(!key.isEmpty()) names.computeIfAbsent(key,x->new HashSet<>()).add(i);
    }
    for(int i=0;i<pages.size();i++){
      var candidates=new HashSet<Integer>();
      for(String attr:List.of("alto_source_image","label","id")){
        var options=names.get(stem(map(pages.get(i)).get(attr)));
        if(options!=null) candidates.addAll(options);
      }
      candidates.retainAll(free);
      if(candidates.size()==1){
        int n=candidates.iterator().next();
        free.remove(n);
        result[i]=images.get(n).file().toUri().toString();
      }
    }
    var rest=free.iterator();
    for(int i=0;i<result.length;i++) if(result[i]==null)
      result[i]=rest.hasNext()?images.get(rest.next()).file().toUri().toString():"";
  }

  // null permits a TEI fallback. An empty string explicitly forbids one.
  private String inline(Map<?,?> page){
    boolean legacy=!(page.get("image") instanceof Map);
    var im=map(page.get(legacy?"iiif":"image"));
    if(im.isEmpty())return legacy?null:"";
    String kind=or(str(im.get("type")),str(im.get("kind"))).strip().toLowerCase(Locale.ROOT);
    if(kind.equals("file")){
      String file=or(str(im.get("path")),str(im.get("file")));
      var remote=map(im.get("remote_iiif"));
      String backup="iiif".equals(remote.get("type"))?inline(Map.of("image",remote)):"";
      if(file.isBlank()) return backup;
      Path local=root.resolve(file).normalize();
      if(!backup.isEmpty()&&!Files.isRegularFile(local))return backup;
      return prefer(local.toUri().toString(),backup);
    }
    if(!kind.isEmpty() && !kind.equals("iiif"))return "";
    String v=or(str(im.get("iiif_version")),str(im.get("version")));
    String direct=web(or(str(im.get("image")),or(str(im.get("url")),str(im.get("id")))));
    return prefer(request(web(str(im.get("service"))),v.equals("3")?3:v.equals("1")?1:2),direct);
  }

  private static String uri(String value){
    String s=value.strip();
    try{
      URI u=URI.create(s);
      if(u.getRawAuthority()!=null && u.getScheme()!=null)
        return u.getScheme().toLowerCase(Locale.ROOT)+"://"+u.getRawAuthority().toLowerCase(Locale.ROOT)
            +u.getRawPath().replaceFirst("/+$","")+(u.getRawQuery()==null?"":"?"+u.getRawQuery());
    }catch(IllegalArgumentException ex){return "";}
    return s.replaceFirst("/+$","");
  }
  private static String identity(String s){
    int q=s.indexOf('?');
    String path=q<0?s:s.substring(0,q);
    return path.replaceFirst("(?i)/(?:full|square|pct:[0-9.]+|(?:[0-9]*,){3}[0-9]+)/"+
        "(?:full|max|pct:[0-9.]+|!?[0-9]*,[0-9]*)/!?[0-9]+(?:[.][0-9]+)?/"+
        "(?:default|native|color|gr[ae]y|bitonal)[.](?:jpe?g|png|webp|tiff?|jp2)$","")+(q<0?"":s.substring(q));
  }
  private static String derived(String url){
    String k=identity(url);
    return k.equals(url)?"":k;
  }
  private static String label(String s){
    String k=Normalizer.normalize(s,Normalizer.Form.NFKC).strip().toLowerCase(Locale.ROOT).replaceAll("\\s+"," ");
    return k.matches("(?:page|image|vue) *[0-9]+")?"":k;
  }
  private static void add(Map<String,Set<String>> index,String key,String canvas){
    if(!key.isEmpty()) index.computeIfAbsent(key,x->new HashSet<>()).add(canvas);
  }
  private static void find(Set<String> out,Map<String,Set<String>> index,String key){
    out.addAll(index.getOrDefault(key,Set.of()));
  }
  String[] resolvePages(Witness w,List<?> pages){
    String[] urls=new String[pages.size()];
    if(blocked || w.type().equals("none")) Arrays.fill(urls,"");
    else if(w.type().equals("files")) local(w.images(),pages,urls);
    else if(!available){
      for(int i=0;i<urls.length;i++)urls[i]=inline(map(pages.get(i)));
    }else{
      Arrays.fill(urls,"");
      var ids=new HashMap<String,Set<String>>();
      var services=new HashMap<String,Set<String>>();
      var images=new HashMap<String,Set<String>>();
      var labels=new HashMap<String,Set<String>>();
      for(Canvas c:canvases.values()){
        add(ids,uri(c.id()),c.id());
        add(services,uri(c.service()),c.id());
        add(services,derived(uri(c.image())),c.id());
        add(images,identity(uri(c.image())),c.id());
        add(labels,label(c.label()),c.id());
      }
      var pageIds=new HashSet<String>();
      for(Object obj:pages)require(pageIds.add(str(map(obj).get("id"))),"duplicate_page");
      require(pageIds.containsAll(manual.keySet()),"unknown_page_link");
      var claims=new HashMap<String,List<Integer>>();
      for(int i=0;i<urls.length;i++){
        var p=map(pages.get(i));
        String pid=str(p.get("id"));
        var image=map(p.get("image"));
        var blocks=List.of(map(p.get("iiif")),image,map(image.get("remote_iiif")));
        var refs=new HashSet<String>();
        var svc=new HashSet<String>();
        var pics=new HashSet<String>();
        var byLabel=new HashSet<String>();
        find(byLabel,labels,label(str(p.get("label"))));
        String key=str(p.get("iiif_canvas_key"));
        boolean explicit=!key.isBlank();
        find(refs,ids,uri(key));
        for(var block:blocks){
          for(String attr:List.of("canvas","@id","id")){
            String value=str(block.get(attr));
            if(value.isBlank())continue;
            explicit=true;
            find(refs,ids,uri(value));
          }
          find(byLabel,labels,label(str(block.get("label"))));
          find(svc,services,uri(str(block.get("service"))));
          for(String attr:List.of("image","url")){
            String value=uri(str(block.get(attr)));
            find(pics,images,identity(value));
            find(svc,services,derived(value));
          }
        }
        Set<String> choices=manual.containsKey(pid)?Set.of(manual.get(pid)):
            !refs.isEmpty()?refs:!svc.isEmpty()?svc:pics;
        String file=str(p.get("alto_source_file"));
        if(choices.isEmpty()&&!file.isBlank())choices=ocr.getOrDefault(resolve(file),Set.of());
        if(choices.isEmpty()&&!explicit)choices=byLabel;
        if(choices.size()==1)
          claims.computeIfAbsent(choices.iterator().next(),k->new ArrayList<>()).add(i);
        else if(choices.size()>1) warnings.add("ambiguous_canvas · "+id+" · "+pid);
      }
      for(var entry:claims.entrySet()){
        String key=entry.getKey();
        var rows=entry.getValue();
        for(int i:rows){
          String pid=str(map(pages.get(i)).get("id"));
          if(rows.size()==1 || key.equals(manual.get(pid))) urls[i]=url(canvases.get(key));
          else warnings.add("ambiguous_canvas · "+id+" · "+pid);
        }
      }
    }
    return urls;
  }
}
