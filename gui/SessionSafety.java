// SPDX-License-Identifier: Apache-2.0
package varians;

import java.net.URI;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Event-thread policy for user-triggered display. Never persist a permission across sessions. */
final class SessionSafety {
  enum Event {
    REMOTE_ALLOWED,
    REMOTE_REFUSED,
    FOLDER_ALLOWED,
    FOLDER_REFUSED,
    READ_FAILED,
    IMAGE_FAILED,
    SAVE_MARKER,
    CLEARED
  }

  private final Set<String> hosts = new HashSet<>(), refused = new HashSet<>();
  final Set<Path> folders = new HashSet<>();
  private final Set<Path> blockedFolders = new HashSet<>();
  private final Deque<String> events = new ArrayDeque<>();
  private int generation;

  /** Store only timestamps and fixed event codes, never URLs, filesystem names or TEI content. */
  void record(Event event) {
    if (events.size() == 100) events.removeFirst();
    events.addLast(Instant.now() + " " + event.name());
  }

  String report() {
    return "Varians "
        + Safety.VERSION
        + " · " + Lang.t("oxygen.msg.events") + "\n"
        + String.join("\n", events);
  }

  void retry() {
    refused.clear();
    blockedFolders.clear();
  }

  void reset() {
    generation++;
    hosts.clear();
    folders.clear();
    retry();
    events.clear();
    record(Event.CLEARED);
  }

  boolean remote(URI uri, BooleanSupplier confirm) {
    if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null)
      return false;
    String authority = uri.getAuthority();
    if (refused.contains(authority)) return false;
    if (hosts.contains(authority)) return true;
    int before = generation;
    boolean allow = confirm.getAsBoolean();
    if (before != generation) return false;
    (allow ? hosts : refused).add(authority);
    record(allow ? Event.REMOTE_ALLOWED : Event.REMOTE_REFUSED);
    return allow;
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
