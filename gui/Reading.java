// SPDX-License-Identifier: Apache-2.0
package varians;

import static varians.Project.require;

import java.nio.file.*;
import java.util.*;
import org.w3c.dom.Element;

/** Relate Oxygen page coordinates to an immutable assembled reading. */
final class Reading {
  static final String NS = "http://www.tei-c.org/ns/1.0";
  static final Set<String> TAGS = Set.of("lb", "pb", "lacunaStart", "lacunaEnd");

  record Mark(String name, String ed, String facs, String n, String wit) {}

  record Anchor(Mark tag, int start, int after) {}

  /** A source rectangle with its own grid and the assembled XML destination used for clicks. */
  record Region(Sync.Box box, Sync.Scale scale, int position, String key) {}

  /** Everything a panel needs to present one witness at one position on one image. */
  record Frame(String url, String label, List<Region> regions, boolean gap, String notice) {
    Frame(String url, String label, List<Region> regions, boolean gap) {
      this(url, label, regions, gap, "");
    }

    String caption() {
      return notice.isEmpty() ? label : notice + " · " + label;
    }
  }

  final Sync sync;
  final Assembly assembly;
  final List<String> ids;
  final List<String> displayed;
  final NavigableMap<Integer, Integer> forward = new TreeMap<>(), reverse = new TreeMap<>();
  final Map<String, Map<String, List<Region>>> hits = new HashMap<>();
  final Map<String, NavigableSet<Integer>> stops = new HashMap<>();
  final String assembledText;

  /** Build the excerpt shown when a manuscript line has multiple possible XML destinations. */
  String describe(int pos) {
    var origin = assembly.origin(pos);
    int start = Assembly.tagEnd(assembledText, pos);
    String excerpt =
        assembledText
            .substring(start, Math.min(start + 180, assembledText.length()))
            .replaceAll("<[^>]*>", " ")
            .replaceAll("\\s+", " ")
            .strip();
    return origin.file().getFileName()
        + " · "
        + origin.offset()
        + " · "
        + excerpt.substring(0, Math.min(65, excerpt.length()));
  }

  final Path file, edition;
  final Delta delta;
  final java.lang.ref.WeakReference<Reading> predecessor;
  final boolean author;
  final String source;
  final Map<Path, Delta.Input> dependencies;
  final boolean incremental;
  final Segments segments;
  final Path segment;
  final Set<String> absentHere = new HashSet<>();

  boolean needsSegment(int position) {
    return author && segments.split() && position>=0 && position<assembledText.length()
        && !segments.owner(assembly.origin(position).file()).equals(segment);
  }

  Reading(Path file, Path config, String live, List<Anchor> authorNodes) throws Exception {
    this(file, config, live, authorNodes, null);
  }

  Reading(Path file, Path config, String live, List<Anchor> authorNodes, Reading previous)
      throws Exception {
    this(file,config,live,authorNodes,previous,-1);
  }

  Reading(Path file, Path config, String live, List<Anchor> authorNodes, Reading previous, int caret)
      throws Exception {
    this.file = file;
    source = live;
    author = authorNodes != null;
    Project project=config==null ? new Project(file,"",List.of()) : Project.read(config);
    Path master=project.edition();
    edition = master;
    assembly = Assembly.open(master, Map.of(file, live));
    require(assembly.files().contains(file), Lang.t("oxygen.multi.outside"));
    String xml = assembly.xml();
    assembledText = xml;
    segments = new Segments(config,project,assembly);
    if (author) mapAuthorMilestones(xml, live, master, authorNodes);
    int pos=author && caret>=0 ? toXml(caret) : -1;
    segment=segments.owner(pos>=0 && pos<xml.length() ? assembly.origin(pos).file() : file);
    dependencies = segments.split() ? Map.of() : Delta.dependencies(config,previous==null?Map.of():previous.dependencies);
    predecessor = new java.lang.ref.WeakReference<>(previous);
    delta =
        previous != null && !segments.split() && !previous.segments.split()
                && previous.file.equals(file)
                && previous.edition.equals(master)
                && previous.dependencies.equals(dependencies)
                && previous.author == author
            ? Delta.between(previous.assembledText, xml)
            : null;
    incremental = delta != null;
    sync =
        incremental
            ? previous.sync.shifted(delta)
            : config == null
                ? new Sync(new Project(file, "", List.of()), xml)
                : Sync.select(config,xml,assembly,segments,segment,true);
    ids = List.copyOf(sync.witnesses());
    if (incremental) {
      reuseNavigation(previous);
      displayed = previous.displayed;
    } else {
      indexNavigation();
      if (!segment.equals(segments.master)) {
        for (var w:segments.projects.get(segment).witnesses())
          if (w.alignment()==null && routes.get(w.id()).isEmpty()) absentHere.add(w.id());
      }
      displayed = segments.split() ? ids : ids.stream().filter(id -> !routes.get(id).isEmpty()).toList();
    }
  }

  /**
   * Match by structural markers rather than assuming that a visual caret is an XML offset. Repeated
   * or excluded inclusions make the mapping ambiguous and must fail closed.
   */
  private void mapAuthorMilestones(String xml, String live, Path master, List<Anchor> authorNodes)
      throws Exception {
    var marks = anchors(xml);
    if (marks.size() != authorNodes.size() || !file.equals(master.toRealPath())) {
      marks = anchors(live);
      for (int i = 0; i < marks.size(); i++) {
        Anchor xmlAnchor = marks.get(i);
        List<Integer> positions = assembly.assembled(new Assembly.Position(file, xmlAnchor.start));
        require(positions.size() == 1, Lang.t("oxygen.multi.anchor"));
        int start = positions.get(0);
        marks.set(i, new Anchor(xmlAnchor.tag, start, start + xmlAnchor.after - xmlAnchor.start));
      }
    }
    require(marks.size() == authorNodes.size(), Lang.t("oxygen.detail.anchors"));
    for (int i = 0; i < marks.size(); i++) {
      var xmlAnchor = marks.get(i);
      var authorAnchor = authorNodes.get(i);
      require(xmlAnchor.tag.equals(authorAnchor.tag), Lang.t("oxygen.detail.anchor") + " " + (i + 1));
      forward.put(authorAnchor.start, xmlAnchor.start);
      forward.put(authorAnchor.after, xmlAnchor.after);
      reverse.put(xmlAnchor.start, authorAnchor.after);
    }
  }

  /**
   * A safe text replacement cannot change witness membership. Translate navigation stops and hit
   * targets together so a click remains the inverse of the updated caret lookup.
   */
  private void reuseNavigation(Reading previous) {
    if (delta.shift() == 0) {
      stops.putAll(previous.stops);
      routes.putAll(previous.routes);
      hits.putAll(previous.hits);
    } else {
      previous.routes.forEach(
          (id, list) -> {
            var moved = list.stream().map(delta::move).toList();
            routes.put(id, moved);
            stops.put(id, new TreeSet<>(moved));
          });
      previous.hits.forEach(
          (id, pages) ->
              pages.forEach(
                  (url, regions) -> {
                    for (var r : regions)
                      add(
                          id,
                          url,
                          r.position() < delta.boundary()
                              ? r
                              : new Region(r.box(), r.scale(), delta.move(r.position()), r.key()));
                  }));
    }
  }

  /**
   * Combine explicit TEI zones with JSON links. A pivot rectangle takes precedence over a
   * coincident TEI rectangle for the same witness.
   */
  private void indexNavigation() throws Exception {
    for (String id : ids) stops.put(id, new TreeSet<>());
    // Visit only marks that belong to this witness, then its pivot links.
    sync.eachMark(
        (id, marks) -> {
          for (var entry : marks.entrySet()) {
            int pos = entry.getKey();
            if ((pos & 255) == 0 && Thread.currentThread().isInterrupted())
              throw new java.util.concurrent.CancellationException();
            if (sync.gap(id, pos) != null) continue;
            stops.get(id).add(pos);
            var t = entry.getValue();
            if (t.box() == null || t.image().isEmpty()) continue;
            if (sync.lines(pos).stream().anyMatch(l -> id.equals(l.witness()) &&
                (sync.suppressed(l) || !l.image().isEmpty() && !t.image().equals(l.image())))) continue;
            if (Objects.equals(sync.lastPivot(pos), pos)
                && sync.lines(pos).stream()
                    .anyMatch(l -> id.equals(l.witness()) && l.box() != null)) continue;
            add(id, t.image(), new Region(t.box(), sync.scale(t.page()), pos, t.page()));
          }
        });
    for (int pos : sync.pivotPositions()) {
      if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
      for (var line : sync.lines(pos)) {
        stops.get(line.witness()).add(pos);
        if (line.box() == null || sync.suppressed(line)) continue;
        String url = line.image();
        if (url.isEmpty()) {
          var target = sync.pages(pos).get(line.witness());
          if (target != null) url = target.image();
        }
        if (!url.isEmpty())
          add(line.witness(), url, new Region(line.box(), sync.scale(line), pos, line.key()));
      }
    }
    stops.forEach((id, values) -> routes.put(id, List.copyOf(values)));
  }

  final Map<String, List<Integer>> routes = new HashMap<>();

  private void add(String id, String url, Region region) {
    hits.computeIfAbsent(id, k -> new HashMap<>())
        .computeIfAbsent(url, k -> new ArrayList<>())
        .add(region);
  }

  /** Extract comparable TEI milestones for mapping between Text and Author. */
  static List<Anchor> anchors(String xml) throws Exception {
    var nodes = Project.parse(xml).getElementsByTagName("*");
    var starts = Sync.offsets(xml);
    var out = new ArrayList<Anchor>();
    for (int i = 0; i < nodes.getLength(); i++) {
      var element = (Element) nodes.item(i);
      if (!NS.equals(element.getNamespaceURI()) || !TAGS.contains(element.getLocalName())) continue;
      var tag =
          new Mark(
              element.getLocalName(),
              element.getAttribute("edRef"),
              element.getAttribute("facs"),
              element.getAttribute("n"),
              element.getAttribute("wit"));
      out.add(new Anchor(tag, starts.get(i), Assembly.tagEnd(xml, starts.get(i))));
    }
    return out;
  }

  /**
   * Map an editor caret to the assembled source. Author positions are anchored to matching TEI
   * milestones.
   */
  int toXml(int caret) {
    if (author) {
      var hit = forward.floorEntry(caret);
      return hit == null ? -1 : hit.getValue();
    }
    if (caret == source.length() && caret > 0) caret--;
    var p = assembly.assembled(new Assembly.Position(file, caret));
    return p.size() == 1 ? p.get(0) : -1;
  }

  /**
   * Resolve an assembled offset in the current editor. Check for an unavailable destination before
   * moving the caret.
   */
  int toEditor(int pos) {
    if (author) return reverse.getOrDefault(pos, -1);
    var origin = assembly.origin(pos);
    return origin.file().equals(file) ? origin.offset() : -1;
  }

  /** List distinct page images for a selection, including passages spanning page boundaries. */
  List<String> urls(String id, int pos) {
    return sync.lines(pos).stream()
        .filter(l -> id.equals(l.witness()) && !l.image().isEmpty())
        .map(Sync.Line::image)
        .distinct()
        .toList();
  }

  Frame frame(String id, int pos) {
    return frame(id, pos, 0);
  }

  /**
   * Pick one page from a multi-image alignment. Keep a declared lacuna distinct from a missing
   * link, a missing rectangle or a suspended alignment.
   */
  Frame frame(String id, int xmlOffset, int pageIndex) {
    if (absentHere.contains(id))
      return new Frame("", Lang.t("oxygen.msg.absentText"), List.of(), false);
    var gap = sync.gap(id, xmlOffset);
    if (gap != null)
      return new Frame(
          "",
          gap.end() == null
              ? Lang.t("oxygen.msg.gapOpen")
              : stops.get(id).ceiling(gap.end()) == null
                  ? Lang.t("oxygen.msg.gapEnd")
                  : Lang.t("oxygen.msg.gapNext"),
          List.of(),
          true);
    var pageTarget = sync.pages(xmlOffset).get(id);
    var lines = sync.lines(xmlOffset).stream().filter(line -> id.equals(line.witness())).toList();
    var options = urls(id, xmlOffset);
    String url =
        options.isEmpty()
            ? (pageTarget == null ? "" : pageTarget.image())
            : options.get(Math.floorMod(pageIndex, options.size()));
    var regions = new ArrayList<Region>();
    for (var line : lines)
      if (!sync.suppressed(line) && line.box() != null && (line.image().isEmpty() || line.image().equals(url)))
        regions.add(
            new Region(line.box(), sync.scale(line), sync.lastPivot(xmlOffset), line.key()));
    boolean absent =
        sync.diagnostics.unavailable.contains(id)
            || (lines.isEmpty()
                && sync.diagnostics.secondary.contains(id)
                && sync.lastPivot(xmlOffset) != null);
    boolean explicit =
        pageTarget != null
            && pageTarget.box() != null
            && pageTarget.image().equals(url)
            && ((!absent && lines.isEmpty())
                || sync.lastPivot(xmlOffset) == null
                || sync.lastMark(id, xmlOffset) >= sync.lastPivot(xmlOffset));
    if (regions.isEmpty() && explicit)
      regions.add(
          new Region(
              pageTarget.box(),
              sync.scale(pageTarget.page()),
              sync.lastMark(id, xmlOffset),
              pageTarget.page()));
    String label =
        lines.isEmpty()
            ? (pageTarget == null ? Lang.t("oxygen.msg.noMark") : pageTarget.page())
            : String.join(
                " · ",
                lines.stream()
                    .filter(line -> line.image().isEmpty() || line.image().equals(url))
                    .map(Sync.Line::key)
                    .toList());
    String folio = sync.folio(id, xmlOffset);
    if (lines.isEmpty()
        && label.isEmpty()
        && url.isEmpty()
        && !folio.isEmpty()
        && (pageTarget == null || pageTarget.page().isEmpty() || pageTarget.page().equals(folio)))
      label = Lang.t("oxygen.msg.folio") + " " + folio;
    String notice = "";
    if (absent && !explicit)
      notice =
          sync.diagnostics.unavailable.contains(id)
              ? Lang.t("oxygen.msg.suspended")
              : Lang.t("oxygen.msg.unlinked");
    else if (!lines.isEmpty() && regions.isEmpty()) notice = Lang.t("oxygen.msg.noBox");
    if (sync.diagnostics.uncertainBase || sync.diagnostics.uncertain.contains(id))
      notice = Lang.t("oxygen.msg.identity") + (notice.isEmpty() ? "" : " · " + notice);
    return new Frame(url, label, List.copyOf(regions), false, notice);
  }
}
