// SPDX-License-Identifier: Apache-2.0
package varians;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.prefs.Preferences;

/** Only explicit HTTPS grants survive a session. Decisions are made on the event thread. */
final class SessionSafety {
  enum Event {
    REMOTE_ALLOWED, REMOTE_REFUSED, REMOTE_REVOKED, STORAGE_FAILED,
    FOLDER_ALLOWED, FOLDER_REFUSED, READ_FAILED, IMAGE_FAILED, SAVE_MARKER, CLEARED
  }

  static final String ROOT="/org/varians/oxygen/https/v1";
  private final Set<String> refused=new HashSet<>(), prompting=new HashSet<>();
  private final Map<String,Object> grants=new ConcurrentHashMap<>();
  final Set<Path> folders = new HashSet<>();
  private final Set<Path> blockedFolders = new HashSet<>();
  private final Deque<String> events = new ArrayDeque<>();
  private int generation;

  // Persist the exact origin only. Never include a path, query, user info or fragment.
  static String origin(URI uri) {
    if (uri==null || !"https".equals(uri.getScheme()) || uri.getHost()==null ||
        uri.getRawUserInfo()!=null || uri.getPort()==0 || uri.getPort()>65535 ||
        uri.getRawAuthority().endsWith(":") || uri.getHost().contains("%")) return null;
    int port=uri.getPort();
    return "https://"+uri.getHost().toLowerCase(Locale.ROOT)+(port==-1||port==443?"":":"+port);
  }

  private static String key(String server) {
    return UUID.nameUUIDFromBytes(server.getBytes(StandardCharsets.UTF_8)).toString();
  }

  private final String storePath;
  SessionSafety() { this(ROOT); }

  SessionSafety(String storePath) {
    this.storePath=storePath;
    try {
      var prefs=Preferences.userRoot().node(storePath);
      for(String k:prefs.keys()) {
        String server=prefs.get(k,"");
        try {
          if (server.equals(origin(URI.create(server))) && k.equals(key(server)))
            grants.put(server,new Object());
        } catch (IllegalArgumentException ignored) { /* Ignore malformed entries. */ }
      }
    } catch (Exception failure) { record(Event.STORAGE_FAILED); }
  }

  List<String> servers() { return grants.keySet().stream().sorted().toList(); }

  private boolean save(String server,boolean allow) {
    try {
      var prefs=Preferences.userRoot().node(storePath);
      if (allow) prefs.put(key(server),server);
      else prefs.remove(key(server));
      prefs.flush();
      return true;
    } catch (Exception failure) {
      record(Event.STORAGE_FAILED);
      return false;
    }
  }

  boolean revoke(String server) {
    if (!grants.containsKey(server)) return false;
    generation++;
    grants.remove(server);
    refused.add(server);
    record(Event.REMOTE_REVOKED);
    return save(server,false);
  }

  // A grant's identity invalidates stale callbacks even after a subsequent reapproval.
  Object token(URI uri) {
    var server=origin(uri);
    return server==null ? null : grants.get(server);
  }

  void checkRequest(URI uri) throws java.io.IOException {
    if (!"file".equals(uri.getScheme()) && token(uri)==null)
      throw new java.io.IOException(Lang.t("oxygen.msg.denied"));
  }

  java.awt.image.BufferedImage read(URI uri) throws Exception {
    checkRequest(uri);
    return Resources.image(uri);
  }

  void record(Event event) {
    if (events.size() == 100) events.removeFirst();
    events.addLast(Instant.now() + " " + event.name());
  }

  String report() {
    return "Varians " + Safety.VERSION + " · " + Lang.t("oxygen.msg.events") + "\n"
        + String.join("\n", events);
  }

  void retry() {
    refused.clear();
    blockedFolders.clear();
  }

  void reset() {
    generation++;
    folders.clear();
    retry();
    events.clear();
    record(Event.CLEARED);
  }

  boolean remote(URI uri, BooleanSupplier confirm, Runnable storageWarning) {
    String server=origin(uri);
    if (server==null || refused.contains(server)) return false;
    if (grants.containsKey(server)) return true;
    if (!prompting.add(server)) return false;
    int before=generation;
    try {
      boolean allow=confirm.getAsBoolean();
      if (before!=generation) return false;
      if (allow) {
        grants.put(server,new Object());
        record(Event.REMOTE_ALLOWED);
        if (!save(server,true)) storageWarning.run();
      } else {
        refused.add(server);
        record(Event.REMOTE_REFUSED);
      }
      return allow && before==generation;
    } finally { prompting.remove(server); }
  }

  boolean local(Path realFile, BooleanSupplier confirm) {
    Path parent = realFile.getParent();
    if (parent == null || blockedFolders.contains(parent)) return false;
    if (folders.stream().anyMatch(realFile::startsWith)) return true;
    int before = generation;
    boolean allow = confirm.getAsBoolean();
    if (before != generation) return false;
    (allow ? folders : blockedFolders).add(parent);
    record(allow ? Event.FOLDER_ALLOWED : Event.FOLDER_REFUSED);
    return allow;
  }
}
