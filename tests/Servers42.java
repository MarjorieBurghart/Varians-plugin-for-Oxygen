// SPDX-License-Identifier: Apache-2.0
package varians;

import java.awt.image.BufferedImage;
import java.net.URI;
import java.nio.file.Path;
import java.util.*;
import java.util.prefs.Preferences;

/** Loopback only. The three phases run in separate Java processes with a unique test node. */
public class Servers42 {
  static int count;
  static void check(boolean ok) {
    if (!ok) throw new AssertionError("HTTPS check "+(count+1));
    count++;
  }
  static boolean unexpected() { throw new AssertionError("Unexpected prompt or storage failure"); }
  static boolean known(SessionSafety p,URI uri) {
    return p.remote(uri,Servers42::unexpected,Servers42::unexpected);
  }
  static com.sun.net.httpserver.HttpsServer server() throws Exception {
    var server=com.sun.net.httpserver.HttpsServer.create(
        new java.net.InetSocketAddress("127.0.0.1",0),0);
    server.setHttpsConfigurator(new com.sun.net.httpserver.HttpsConfigurator(
        javax.net.ssl.SSLContext.getDefault()));
    return server;
  }

  static void network(SessionSafety p,String root) throws Exception {
    var a=server();
    var b=server();
    var hits=new java.util.concurrent.atomic.AtomicInteger();
    byte[] data=java.nio.file.Files.readAllBytes(Path.of("demonstration/A1.png"));
    URI first=URI.create("https://127.0.0.1:"+a.getAddress().getPort()+"/image");
    URI backup=URI.create("https://127.0.0.1:"+b.getAddress().getPort()+"/image");
    for (var site:List.of(a,b)) {
      site.createContext("/image",exchange->{
        hits.incrementAndGet();
        exchange.getResponseHeaders().set("Content-Type","image/png");
        exchange.sendResponseHeaders(200,data.length);
        try(var stream=exchange.getResponseBody()){stream.write(data);}
      });
    }
    a.createContext("/redirect",exchange->{
      exchange.getResponseHeaders().set("Location",backup.toString());
      exchange.sendResponseHeaders(302,-1);
      exchange.close();
    });
    try {
      a.start();b.start();
      check(p.remote(first,()->true,Servers42::unexpected));
      check(p.read(first).getWidth()>0 && hits.get()==1);
      try {p.read(first.resolve("/redirect"));throw new AssertionError();}
      catch(Resources.HttpFailure e){check(e.status==302 && hits.get()==1);}
      try {p.read(backup);throw new AssertionError();}
      catch(java.io.IOException denied){check(hits.get()==1);}
      check(p.remote(backup,()->true,Servers42::unexpected));
      URI full=first.resolve("/image/full/max/0/default.jpg");
      int[] attempts={0};
      try {
        Resources.optimized(full,960,uri->{
          if (++attempts[0]==1) {
            check(!uri.equals(full) && uri.getPath().contains("/960,/"));
            check(p.revoke(SessionSafety.origin(first)));
            throw new java.io.IOException("Simulated preview failure");
          }
          check(uri.equals(full));
          return p.read(uri);
        });
        throw new AssertionError("Revoked full-size fallback");
      } catch(java.io.IOException denied) { check(attempts[0]==2 && hits.get()==1); }
      try {p.read(first);throw new AssertionError();}
      catch(java.io.IOException denied){check(hits.get()==1);}
      check(p.read(backup).getHeight()>0 && hits.get()==2);
      check(p.revoke(SessionSafety.origin(backup)));
    } finally {a.stop(0);b.stop(0);}
  }

  public static void main(String[] args) throws Exception {
    if (!args[0].matches("/org/varians/checks/[a-f0-9]{32}")) throw new AssertionError();
    String root=args[0];
    String host="https://images.example.invalid";
    URI first=URI.create("https://IMAGES.example.invalid:443/iiif/one?token=private#item");
    URI other=URI.create(host+"/iiif/two");
    URI port=URI.create(host+":8443/a");
    var p=new SessionSafety(root);
    switch(args[1]) {
      case "save" -> {
        check(p.servers().isEmpty());
        for(String invalid:List.of("http://x.invalid","https://u@x.invalid","https://x.invalid:0/x",
            "https://x.invalid:70000","https:/nohost","https://x.invalid:/a","file:///tmp/test"))
          check(!known(p,URI.create(invalid)));
        check(!p.remote(first,()->false,Servers42::unexpected));
        check(!known(p,other));
        check(p.servers().isEmpty());
        p.retry();
        check(!p.remote(first,()->{p.reset();return true;},Servers42::unexpected));
        check(p.remote(first,()->true,Servers42::unexpected));
        check(known(p,other));
        p.reset();
        check(known(p,other));
        check(p.servers().equals(List.of(host)));
        check(!p.report().contains("images.example"));
        var prefs=Preferences.userRoot().node(root);
        check(prefs.keys().length==1 && host.equals(prefs.get(prefs.keys()[0],"")));
        check(p.remote(port,()->true,Servers42::unexpected));
        check(p.local(Path.of("tmp","example.png"),()->true));
      }
      case "revoke" -> {
        check(known(p,other) && known(p,port));
        check(p.folders.isEmpty());
        for(String alt:List.of("https://alt.images.example.invalid/a","https://images.example.invalid.other.invalid/",
              "https://backup.example.invalid/a","https://images.example.invalid:9443/a"))
          check(!p.remote(URI.create(alt),()->false,Servers42::unexpected));
        URI api=Gallica.resolve(URI.create("https://gallica.bnf.fr/iiif/ark:/12148/btv1/f1/full/full/0/default.jpg"),1024);
        check("https://openapi.bnf.fr".equals(SessionSafety.origin(api)));
        check(!p.remote(api,()->false,Servers42::unexpected));
        var tasks=new ArrayList<Runnable>();
        var tiles=new TileStore(10000,tasks::add,u->new BufferedImage(4,4,BufferedImage.TYPE_INT_RGB));
        tiles.image(first);tiles.image(port);
        tasks.remove(0).run();tasks.remove(0).run();
        var pending=tiles.image(other);
        var token=p.token(first);
        check(token!=null && p.revoke(host));
        tiles.forget(host);
        tasks.remove(0).run();
        check(pending.isCancelled() && tiles.cache.keySet().equals(Set.of(port)));
        check(p.token(first)==null && !known(p,other));
        try {p.checkRequest(other);throw new AssertionError();}catch(java.io.IOException expected){count++;}
        p.checkRequest(port);
        p.retry();
        check(p.remote(other,()->true,Servers42::unexpected) && p.token(first)!=token);
        check(p.revoke(host));
      }
      case "loopback" -> network(p,root);
      case "restart" -> {
        check(p.servers().equals(List.of(host+":8443")));
        check(!p.remote(first,()->false,Servers42::unexpected));
        check(known(p,port));
        check(p.revoke(host+":8443") && new SessionSafety(root).servers().isEmpty());
        var node=Preferences.userRoot().node(root);
        var parent=node.parent();
        node.removeNode();
        parent.flush();
      }
      default -> throw new AssertionError();
    }
    System.out.println("OK HTTPS "+args[1]+" "+count);
  }
}
