// SPDX-License-Identifier: Apache-2.0
package varians;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.prefs.Preferences;

/** Local to the Java user. No TEI text, images, credentials or grants are stored. */
final class ProjectLinks {
  record Link(Path config, Set<String> members, boolean paused) {}
  private final Map<Path,Link> entries = new LinkedHashMap<>();
  private Preferences root;

  ProjectLinks() {
    try {
      root=Preferences.userRoot().node("/org/varians/oxygen/projects/v1");
      for (String id:root.childrenNames()) {
        try {
          var p=root.node(id);
          Path config=Path.of(p.get("config",""));
          if (!config.isAbsolute() || !key(config).equals(id)) continue;
          var members=new HashSet<String>();
          for (String name:p.keys()) if (name.startsWith("xml-")) members.add(name.substring(4));
          entries.put(config,new Link(config,Set.copyOf(members),p.getBoolean("paused",true)));
        } catch (Exception ignored) { /* An unreadable record must not prevent startup. */ }
      }
    } catch (Exception ignored) { root=null; }
  }

  private static String key(Path path) {
    String name=path.normalize().toString();
    if (java.io.File.separatorChar=='\\') name=name.toLowerCase(Locale.ROOT);
    return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)).toString();
  }

  boolean empty() { return entries.isEmpty(); }

  List<Path> choices(Path file) {
    if (file==null) return List.of();
    String id=key(file);
    return entries.values().stream().filter(e->e.members.contains(id)).map(Link::config).toList();
  }

  Path automatic(Path file) {
    var options=choices(file);
    if (options.size()!=1) return null;
    var link=entries.get(options.get(0));
    return link.paused ? null : link.config;
  }

  boolean remember(Path config,Set<Path> files) {
    var ids=new HashSet<String>();
    for (Path member:files) ids.add(key(member));
    var old=entries.put(config,new Link(config,Set.copyOf(ids),false));
    try {
      var p=root.node(key(config));
      if (old==null || !old.members.equals(ids)) {
        p.clear();
        p.put("config",config.toString());
        for (String id:ids) p.putBoolean("xml-"+id,true);
      }
      p.putBoolean("paused",false);
      p.flush();
      return true;
    } catch (Exception failure) { return false; }
  }

  boolean pause(Path config) {
    var link=entries.get(config);
    if (link==null || link.paused) return true;
    entries.put(config,new Link(config,link.members,true));
    try {
      var p=root.node(key(config));
      p.putBoolean("paused",true);
      p.flush();
      return true;
    } catch (Exception failure) { return false; }
  }

  boolean forget(Path config) {
    entries.remove(config);
    try {
      root.node(key(config)).removeNode();
      root.flush();
      return true;
    } catch (Exception failure) { return false; }
  }

  static Set<Path> validate(Path config,Path file) throws Exception {
    if (!config.toRealPath().equals(config)) return Set.of();
    var members=Assembly.open(Project.read(config).edition()).files();
    return members.contains(file) ? members : Set.of();
  }
}
