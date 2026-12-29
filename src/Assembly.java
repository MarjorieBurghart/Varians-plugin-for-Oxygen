// SPDX-License-Identifier: Apache-2.0
package varians;

import static varians.Project.*;

import java.nio.file.*;
import java.util.*;
import org.w3c.dom.*;

/** Local XInclude, retaining offsets in the original UTF-16 strings. */
public final class Assembly {
  /** Offset in one original file before assembly. */
  public record Position(Path file, int offset) {}

  private record Piece(int start, int end, Position source) {}

  private final StringBuilder text = new StringBuilder();
  private final List<Piece> pieces = new ArrayList<>();
  private final Map<Path, List<Piece>> byFile = new HashMap<>();
  private final Set<Path> stack = new HashSet<>();
  private final Path root;
  private final Map<Path,Path> parents = new LinkedHashMap<>();
  Map<Path,Path> parents() { return Collections.unmodifiableMap(parents); }
  private Map<Path, String> live = Map.of();
  private static final String XI = "http://www.w3.org/2001/XInclude";

  private Assembly(Path root) {
    this.root = root;
  }

  /** Return the paths contributing to this assembly. */
  public Set<Path> files() {
    var paths = new LinkedHashSet<Path>();
    for (var piece : pieces) paths.add(piece.source.file());
    return Set.copyOf(paths);
  }

  /** Return the assembled XML without normalizing its whitespace. */
  public String xml() {
    return text.toString();
  }

  /** Assemble the master using the saved contents of its dependencies. */
  public static Assembly open(Path master) throws Exception {
    return open(master, Map.of());
  }

  /** Overlay unsaved buffers on the file-backed edition before expanding includes. */
  public static Assembly open(Path master, Map<Path, String> buffers) throws Exception {
    var path = master.toRealPath();
    var result = new Assembly(path.getParent());
    result.live = Map.copyOf(buffers);
    result.expand(path, "");
    return result;
  }

  /** Map an assembled character offset back to its source file and local UTF-16 position. */
  public Position origin(int offset) {
    int left = 0, right = pieces.size() - 1;
    while (left <= right) {
      int mid = (left + right) >>> 1;
      var piece = pieces.get(mid);
      if (offset < piece.start) right = mid - 1;
      else if (offset >= piece.end) left = mid + 1;
      else return new Position(piece.source.file, piece.source.offset + offset - piece.start);
    }
    throw new IllegalArgumentException(Lang.t("oxygen.detail.outside"));
  }

  /** Return all uses of a source position. The same file can occur more than once in an edition. */
  public List<Integer> assembled(Position pos) {
    var indices = new ArrayList<Integer>();
    for (var piece : byFile.getOrDefault(pos.file, List.of())) {
      int delta = pos.offset - piece.source.offset;
      if (delta >= 0 && delta < piece.end - piece.start) indices.add(piece.start + delta);
    }
    return indices;
  }

  /** Find the position after a tag while allowing greater-than signs inside quoted attributes. */
  static int tagEnd(String s, int start) {
    char quote = 0;
    for (int i = start; i < s.length(); i++) {
      char c = s.charAt(i);
      if (quote != 0) {
        if (c == quote) quote = 0;
      } else if (c == 39 || c == 34) quote = c;
      else if (c == '>') return i + 1;
    }
    throw new IllegalArgumentException(Lang.t("oxygen.detail.xmlTag"));
  }

  private static Element select(Document document, String pointer) {
    if (pointer.isBlank()) return document.getDocumentElement();
    String path =
        pointer.startsWith("element(") && pointer.endsWith(")")
            ? pointer.substring(8, pointer.length() - 1)
            : pointer;
    String[] parts = path.split("/");
    Node current = document;
    if (!parts[0].isEmpty()) {
      var all = document.getElementsByTagName("*");
      for (int i = 0; i < all.getLength(); i++) {
        var elem = (Element) all.item(i);
        if (parts[0].equals(elem.getAttribute("xml:id"))) {
          require(current == document, Lang.t("oxygen.detail.ambiguous"));
          current = elem;
        }
      }
      require(current != document, Lang.t("oxygen.detail.pointer") + " " + path);
    }
    for (int i = 1; i < parts.length; i++) {
      int index = Integer.parseInt(parts[i]);
      Node next = current.getFirstChild();
      while (next != null) {
        if (next instanceof Element && --index == 0) break;
        next = next.getNextSibling();
      }
      require(next != null, Lang.t("oxygen.detail.badPointer"));
      current = next;
    }
    return (Element) current;
  }

  private void append(Path file, String s, int from, int to) {
    require((long) text.length() + to - from <= Safety.XML_CHARS, Lang.t("oxygen.detail.assembled"));
    var piece = new Piece(text.length(), text.length() + to - from, new Position(file, from));
    pieces.add(piece);
    byFile.computeIfAbsent(file, k -> new ArrayList<>()).add(piece);
    text.append(s, from, to);
  }

  private int count;
  private long bytes;

  /** Expand includes in reading order and preserve the original source intervals. */
  private void expand(Path file, String pointer) throws Exception {
    require(
        file.startsWith(root)
            && stack.size() < Safety.MAX_DEPTH
            && stack.add(file)
            && ++count <= Safety.MAX_INCLUDES,
        Lang.t("oxygen.multi.cycle"));
    require((bytes += Files.size(file)) <= Safety.XML_BYTES, Lang.t("oxygen.detail.partLarge"));
    String s = live.containsKey(file) ? live.get(file) : Safety.text(file, Safety.XML_BYTES);
    if (stack.size() == 1 && !s.contains(XI) && !s.contains("&#")) {
      append(file, s, 0, s.length());
      stack.remove(file);
      return;
    }
    var document = parse(s);
    var selected = select(document, pointer);
    var all = document.getElementsByTagName("*");
    var starts = Sync.offsets(s);
    var ranges = new IdentityHashMap<Element, int[]>();
    int j = 0;
    for (int i = s.indexOf('<'); i >= 0; i = s.indexOf('<', i + 1)) {
      if (s.startsWith("<!--", i)) i = s.indexOf("-->", i) + 2;
      else if (s.startsWith("<![CDATA[", i)) i = s.indexOf("]]>", i) + 2;
      else if (s.startsWith("<?", i)) i = s.indexOf("?>", i) + 1;
      else if (s.startsWith("</", i)) {
        var element = open.pop();
        ranges.get(element)[1] = tagEnd(s, i);
      } else {
        var element = (Element) all.item(j);
        require(starts.get(j++) == i, Lang.t("oxygen.detail.xmlPos"));
        int end = tagEnd(s, i);
        ranges.put(element, new int[] {i, end});
        if (s.charAt(end - 2) != '/') open.push(element);
      }
    }
    int from = stack.size() == 1 ? 0 : ranges.get(selected)[0],
        to = stack.size() == 1 ? s.length() : ranges.get(selected)[1];
    var includes = document.getElementsByTagNameNS(XI, "include");
    for (int k = 0; k < includes.getLength(); k++) {
      var element = (Element) includes.item(k);
      int[] range = ranges.get(element);
      if (range[0] < from || range[0] >= to) continue;
      require(
          or(a(element, "parse"), "xml").equals("xml") && !a(element, "href").isEmpty(),
          Lang.t("oxygen.multi.local"));
      append(file, s, from, range[0]);
      Path child =
          Path.of(file.toUri().resolve(a(element, "href").replace(" ", "%20"))).toRealPath();
      parents.putIfAbsent(child,file);
      expand(child, a(element, "xpointer"));
      from = range[1];
    }
    append(file, s, from, to);
    stack.remove(file);
  }

  private final Deque<Element> open = new ArrayDeque<>();
}
