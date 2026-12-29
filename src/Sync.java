// SPDX-License-Identifier: Apache-2.0
package varians;

import static varians.Project.*;

import java.nio.file.*;
import java.util.*;
import org.w3c.dom.*;

/** Immutable after construction. Offsets refer to the unmodified UTF-16 source. */
public final class Sync {
  /** Rectangle in layout coordinates. The origin may belong to a cropped grid. */
  public record Box(double x, double y, double width, double height) {
    public Box {
      require(width > 0 && height > 0 && Double.isFinite(x + y + width + height), Lang.t("oxygen.detail.zone"));
    }
  }

  /** TEI surface or explicit zone in effect at a milestone. */
  public record Target(String page, String image, Box box) {}

  /** A key is local to a witness. An empty image or absent box still permits a textual link. */
  public record Line(String witness, String key, Box box, String image) {}

  private final Bindings bindings;
  private final Set<Line> suppressed = new HashSet<>();
  private final Set<String> disabled = new HashSet<>(), limited = new HashSet<>();
  String backup(String url){
    String answer="";
    for(var policy:bindings.policies.values()){
      String candidate=policy.alternatives.get(url);
      if(candidate==null) continue;
      if(candidate.isEmpty() || !answer.isEmpty() && !answer.equals(candidate))return "";
      answer=candidate;
    }
    return answer;
  }
  boolean suppressed(Line line){return suppressed.contains(line);}
  Diagnostics diagnostics = new Diagnostics();
  private boolean tolerant;

  List<String> report() {
    var rows = new ArrayList<>(warnings());
    rows.addAll(diagnostics.rows());
    return rows;
  }

  /** Build an interactive index. Report a broken witness while keeping other witnesses usable. */
  static Sync consult(Path config, String xml) throws Exception {
    return fromBuffer(config, xml, true);
  }

  private static Sync fromBuffer(Path config,String xml,boolean tolerant) throws Exception {
    var p=Project.read(config);
    var assembly=Assembly.open(p.edition());
    var plan=new Segments(config,p,assembly);
    require(!plan.split() || assembly.xml().equals(xml), "Assemblage sans provenance des parties");
    return select(config,xml,assembly,plan,plan.master,tolerant);
  }

  static Sync select(Path config, String xml, Assembly assembly, Segments plan,
                     Path segment, boolean tolerant) throws Exception {
    var bindings = new Bindings(config,tolerant);
    bindings.warnings.addAll(plan.notes);
    return new Sync(plan.projects.get(segment),xml,bindings,tolerant,
        pos -> !plan.split() || plan.owner(assembly.origin(pos).file()).equals(segment));
  }

  private final Map<String, NavigableMap<Integer, Boolean>> gaps = new HashMap<>();
  private final Map<String, NavigableMap<Integer, Target>> folios = new HashMap<>();

  record Gap(int start, Integer end) {}

  /** Find the active lacuna and its next boundary, if the manuscript resumes. */
  Gap gap(String id, int pos) {
    var m = gaps.get(id);
    if (m == null) return null;
    var current = m.floorEntry(pos);
    return current == null || !current.getValue()
        ? null
        : new Gap(current.getKey(), m.higherKey(current.getKey()));
  }

  void eachMark(java.util.function.BiConsumer<String, NavigableMap<Integer, Target>> f) {
    marks.forEach((id, map) -> f.accept(id, Collections.unmodifiableNavigableMap(map)));
  }

  Set<Integer> pivotPositions() {
    return Collections.unmodifiableSet(pivot.navigableKeySet());
  }

  /**
   * Identify the witnesses explicitly absent at this assembled offset. An unlinked JSON row alone
   * does not establish a textual lacuna.
   */
  public Set<String> lacunae(int offset) {
    if (gaps.isEmpty()) return Set.of();
    var result = new TreeSet<String>();
    gaps.forEach(
        (id, map) -> {
          var value = map.floorEntry(offset);
          if (value != null && value.getValue()) result.add(id);
        });
    return result;
  }

  /** Return a snapshot of resource binding warnings. */
  public List<String> warnings() {
    return List.copyOf(bindings.warnings);
  }

  /** Read the saved edition and validate the project in strict mode. */
  public static Sync project(Path config) throws Exception {
    var p = Project.read(config);
    var assembly=Assembly.open(p.edition());
    var plan=new Segments(config,p,assembly);
    return select(config,assembly.xml(),assembly,plan,plan.master,false);
  }

  /** Validate a supplied assembled buffer against the project on disk. */
  public static Sync project(Path config, String assembled) throws Exception {
    return fromBuffer(config,assembled,false);
  }

  private final Map<String, NavigableMap<Integer, Target>> marks = new LinkedHashMap<>();
  private final NavigableMap<Integer, String> pivot = new TreeMap<>();
  private final Map<String, List<Line>> aligned = new HashMap<>();
  private final List<Integer> pivotOffsets = new ArrayList<>();
  private final Map<String, Target> surfaces = new HashMap<>();
  private final Map<String, List<String>> namedZones = new HashMap<>();
  private final Map<String, String> owners = new HashMap<>();
  private static final String TEI = "http://www.tei-c.org/ns/1.0";

  private static String id(Element e) {
    return e.getAttributeNS("http://www.w3.org/XML/1998/namespace", "id");
  }

  private static double d(Element e, String k) {
    return Double.parseDouble(a(e, k));
  }

  /** Assemble the edition from disk with the supplied project options. */
  public static Sync open(Project p) throws Exception {
    return new Sync(p, Assembly.open(p.edition()).xml());
  }

  /** Index a TEI document using its own facsimile references without a Varians project. */
  public static Sync standalone(Path file) throws Exception {
    return open(new Project(file, "", List.of()));
  }

  /** Resolve the last known facsimile target per witness, excluding declared gaps. */
  public Map<String, Target> pages(int offset) {
    var result = new LinkedHashMap<String, Target>();
    marks.forEach(
        (w, map) -> {
          var hit = map.floorEntry(offset);
          if (hit != null) result.put(w, hit.getValue());
        });
    var handled = new HashSet<String>();
    for(var line:lines(offset)){
      String id=line.witness();
      Target previous=result.get(id);
      if(!line.image().isEmpty() && handled.add(id)){
        if(previous==null || !previous.image().equals(line.image()))
          result.put(id,new Target(line.key(),line.image(),null));
      }else if(suppressed(line) && !handled.contains(id))result.put(id,new Target("","",null));
    }
    lacunae(offset).forEach(result::remove);
    return result;
  }

  /**
   * Return the pivot line at or before this XML offset and its correspondences in reading order. A
   * declared lacuna suppresses a witness even if its JSON still contains a link.
   */
  public List<Line> lines(int offset) {
    var pivotEntry = pivot.floorEntry(offset);
    if (pivotEntry == null) return List.of();
    var missingWitnesses = lacunae(offset);
    var pivotKey = pivotEntry.getValue();
    return aligned.get(pivotKey).stream()
        .filter(line -> !missingWitnesses.contains(line.witness))
        .toList();
  }

  private final Map<String, List<Integer>> inverse = new HashMap<>();

  /**
   * Return every XML destination for a local witness key. Several pivot lines may share a single
   * manuscript line.
   */
  public List<Integer> positions(String witness, String key) {
    return inverse.getOrDefault(Bindings.key(witness, key), List.of());
  }

  /** Build click destinations only after every witness has been loaded or rolled back. */
  private void indexInverse() {
    pivot.forEach(
        (offset, key) -> {
          var gapsHere = lacunae(offset);
          for (var line : aligned.get(key)) {
            if (gapsHere.contains(line.witness)) continue;
            var list =
                inverse.computeIfAbsent(
                    Bindings.key(line.witness, line.key), k -> new ArrayList<>());
            if (list.isEmpty() || !list.get(list.size() - 1).equals(offset)) list.add(offset);
          }
        });
    inverse.replaceAll((k, v) -> List.copyOf(v));
  }

  /** Collect configured and TEI-derived witness identifiers in display order. */
  public Set<String> witnesses() {
    var ids = new LinkedHashSet<>(configured);
    ids.addAll(marks.keySet());
    return ids;
  }

  private final Set<String> configured = new LinkedHashSet<>();

  /** Origin and dimensions of the source grid used to convert a box into pixels. */
  public record Scale(double x, double y, double width, double height) {}

  private final Map<String, Scale> scale = new HashMap<>();
  private final Map<Line, Scale> lineScale = new HashMap<>();

  public Scale scale(String page) {
    return scale.get(page);
  }

  public Scale scale(Line line) {
    return lineScale.get(line);
  }

  private final Map<String, NavigableMap<Integer, String>> pageNames = new HashMap<>();

  String folio(String id, int position) {
    var m = pageNames.get(id);
    var e = m == null ? null : m.floorEntry(position);
    return e == null ? "" : e.getValue();
  }

  public Integer lastMark(String id, int position) {
    var m = marks.get(id);
    return m == null ? null : m.floorKey(position);
  }

  /** Return the assembled XML offset of the preceding pivot milestone, or null before the first. */
  public Integer lastPivot(int position) {
    return pivot.floorKey(position);
  }

  /** Collect navigation stops in document order without duplicate offsets. */
  public List<Integer> anchors() {
    var result = new TreeSet<Integer>(pivotOffsets);
    for (var group : marks.values()) result.addAll(group.keySet());
    return List.copyOf(result);
  }

  // Pair DOM elements with lexical positions without reserializing the document.
  static List<Integer> offsets(String s) {
    var result = new ArrayList<Integer>();
    for (int i = s.indexOf('<'); i >= 0; i = s.indexOf('<', i + 1)) {
      if (s.startsWith("<!--", i)) i = s.indexOf("-->", i) + 2;
      else if (s.startsWith("<![CDATA[", i)) i = s.indexOf("]]>", i) + 2;
      else if (s.startsWith("<?", i)) i = s.indexOf("?>", i) + 1;
      else if (s.charAt(i + 1) != '/') result.add(i);
    }
    return result;
  }

  /**
   * Register surfaces before milestones so forward references work. Retain the source grid for
   * later pixel conversion.
   */
  private void indexImages(Project p, Document document) {
    for (var w : p.witnesses())
      if ("files".equals(w.type())) for (int i = 0; i < w.images().size(); i++) {
        var im = w.images().get(i);
        String k = or(im.surface(), w.id() + "-p%04d".formatted(i + 1));
        require(owners.put(k, w.id()) == null, Lang.t("oxygen.detail.surface") + " " + k);
        surfaces.put(k, new Target(k, im.file().toUri().toString(), null));
      }
    var nodes = document.getElementsByTagNameNS(TEI, "surface");
    for (int i = 0; i < nodes.getLength(); i++) {
      var surface = (Element) nodes.item(i);
      String key = id(surface);
      if (key.isEmpty()) continue;
      if (surface.hasAttribute("lrx") && surface.hasAttribute("lry")) {
        double x = surface.hasAttribute("ulx") ? d(surface, "ulx") : 0,
            y = surface.hasAttribute("uly") ? d(surface, "uly") : 0;
        if (d(surface, "lrx") > x && d(surface, "lry") > y)
          scale.put(key, new Scale(x, y, d(surface, "lrx") - x, d(surface, "lry") - y));
      }
      var graphics = surface.getElementsByTagNameNS(TEI, "graphic");
      if (graphics.getLength() == 1) {
        String url = a((Element) graphics.item(0), "url");
        if (!url.isEmpty()) surfaces.putIfAbsent(key, new Target(key, resolve(p, url), null));
      }
      var zones = surface.getElementsByTagNameNS(TEI, "zone");
      for (int j = 0; j < zones.getLength(); j++) {
        var z = (Element) zones.item(j);
        if (id(z).isEmpty()
            || !z.hasAttribute("ulx")
            || !z.hasAttribute("uly")
            || !z.hasAttribute("lrx")
            || !z.hasAttribute("lry")) continue;
        double x = d(z, "ulx"), y = d(z, "uly");
        var t = surfaces.getOrDefault(key, new Target(key, "", null));
        surfaces.put(
            id(z), new Target(key, t.image, new Box(x, y, d(z, "lrx") - x, d(z, "lry") - y)));
        if (z.getParentNode() == surface && !a(z, "n").isBlank())
          namedZones
              .computeIfAbsent(
                  Bindings.key(key, a(z, "n").toLowerCase(Locale.ROOT)), v -> new ArrayList<>())
              .add(id(z));
        if (owners.containsKey(key)) owners.put(id(z), owners.get(key));
      }
    }
  }

  static String resolve(Project p, String url) {
    return p.edition().toUri().resolve(url.replace(" ", "%20")).toString();
  }

  /** Reuse the existing alignment when a verified text edit moves only XML offsets. */
  Sync shifted(Delta d) {
    return d.shift() == 0 ? this : new Sync(this, d);
  }

  private Sync(Sync prior, Delta delta) {
    bindings = prior.bindings;
    suppressed.addAll(prior.suppressed);
    disabled.addAll(prior.disabled);
    limited.addAll(prior.limited);
    tolerant = prior.tolerant;
    diagnostics = prior.diagnostics;
    alerts = prior.alerts;
    configured.addAll(prior.configured);
    scale.putAll(prior.scale);
    lineScale.putAll(prior.lineScale);
    aligned.putAll(prior.aligned);
    prior.pivot.forEach((k, v) -> pivot.put(delta.move(k), v));
    for (int k : prior.pivotOffsets) pivotOffsets.add(delta.move(k));
    for (var entry : prior.marks.entrySet()) {
      var to = new TreeMap<Integer, Target>();
      entry.getValue().forEach((k, v) -> to.put(delta.move(k), v));
      marks.put(entry.getKey(), to);
    }
    prior.pageNames.forEach(
        (id, old) -> {
          var to = new TreeMap<Integer, String>();
          old.forEach((k, v) -> to.put(delta.move(k), v));
          pageNames.put(id, to);
        });
    prior.gaps.forEach(
        (id, old) -> {
          var to = new TreeMap<Integer, Boolean>();
          old.forEach((k, v) -> to.put(k == delta.boundary() ? k : delta.move(k), v));
          gaps.put(id, to);
        });
    prior.inverse.forEach(
        (key, positions) -> inverse.put(key, positions.stream().map(delta::move).toList()));
  }

  /** Build a strict index over an already assembled XML string and the supplied project. */
  public Sync(Project p, String xml) throws Exception {
    this(p, xml, new Bindings());
  }

  private Sync(Project p, String xml, Bindings b) throws Exception {
    this(p, xml, b, false, pos -> true);
  }

  private Sync(Project p, String xml, Bindings b, boolean tolerant, java.util.function.IntPredicate included) throws Exception {
    this.tolerant = tolerant;
    bindings = b;
    surfaces.putAll(b.surfaces);
    owners.putAll(b.owners);
    var document = parse(xml);
    var root = document.getDocumentElement();
    require(
        TEI.equals(root.getNamespaceURI()) && "TEI".equals(root.getLocalName()), "TEI P5 attendue");
    var nodes = document.getElementsByTagName("*");
    var offsets = offsets(xml);
    require(offsets.size() == nodes.getLength(), Lang.t("oxygen.detail.xmlOffset"));
    var ids = new HashSet<String>();
    for (int i = 0; i < nodes.getLength(); i++) {
      String k = id((Element) nodes.item(i));
      require(k.isEmpty() || ids.add(k), Lang.t("oxygen.detail.duplicate") + " " + k);
    }
    for (var w : p.witnesses()) {
      configured.add(w.id());
      var rule=b.policies.get(w.id());
      if("none".equals(w.type()) || rule!=null && rule.blocked) disabled.add(w.id());
      if("files".equals(w.type()) || rule!=null && rule.available) limited.add(w.id());
    }
    indexImages(p, document);
    indexTeiMilestones(p, xml, nodes, offsets, included);
    loadAlignments(p);
    indexInverse();
  }

  /**
   * Track page history independently of pivot ordinals. Non-pivot lb elements may carry facsimile
   * references but must never advance the JSON alignment cursor.
   */
  private void indexTeiMilestones(
      Project project, String xml, NodeList nodes, List<Integer> offsets,
      java.util.function.IntPredicate included) throws Exception {
    var sequences = new HashMap<String,List<String>>();
    var counters = new HashMap<String,Integer>();
    for(var w:project.witnesses()) if(w.type().equals("files") && w.alignment()==null){
      var keys=new ArrayList<String>();
      for(var im:w.images())keys.add(or(im.surface(),w.id()+"-p%04d".formatted(keys.size()+1)));
      sequences.put(w.id(),keys);
    }
    for (int i = 0; i < nodes.getLength(); i++) {
      if (!included.test(offsets.get(i))) continue;
      var element = (Element) nodes.item(i);
      if (TEI.equals(element.getNamespaceURI())
          && Set.of("lacunaStart", "lacunaEnd").contains(element.getLocalName())) {
        String wit = a(element, "wit");
        if (!element.hasAttribute("wit"))
          for (Node parent = element.getParentNode();
              parent instanceof Element ancestor;
              parent = parent.getParentNode()) {
            if (Set.of("rdg", "lem").contains(ancestor.getLocalName())) {
              wit = a(ancestor, "wit");
              break;
            }
          }
        boolean opening = element.getLocalName().equals("lacunaStart");
        int boundary = Assembly.tagEnd(xml, offsets.get(i));
        for (String token : wit.split("\\s+"))
          if (token.startsWith("#") && token.length() > 1) {
            var changes = gaps.computeIfAbsent(token.substring(1), k -> new TreeMap<>());
            boolean active = !changes.isEmpty() && changes.lastEntry().getValue();
            if (active != opening) changes.put(boundary, opening);
          }
        continue;
      }
      boolean isLineBreak = "lb".equals(element.getLocalName());
      if (!TEI.equals(element.getNamespaceURI())
          || (!isLineBreak && !"pb".equals(element.getLocalName()))) continue;
      Node n = element.getParentNode();
      while (n instanceof Element
          && !(TEI.equals(n.getNamespaceURI()) && "text".equals(n.getLocalName())))
        n = n.getParentNode();
      if (!(n instanceof Element)) continue;
      int xmlOffset = offsets.get(i);
      String facsimile = a(element, "facs").strip(), editionRef = a(element, "edRef");
      if (isLineBreak && !project.base().isEmpty() && editionRef.equals("#" + project.base()))
        pivotOffsets.add(xmlOffset);

      String key = facsimile.startsWith("#") ? facsimile.substring(1) : facsimile;
      if (editionRef.isEmpty() && owners.containsKey(key)) editionRef = "#" + owners.get(key);
      if (editionRef.isEmpty() && !project.witnesses().isEmpty()) {
        if (project.witnesses().size() > 1) continue;
        editionRef = "#" + project.base();
      }
      for (String token : editionRef.split("\\s+")) {
        String witnessId = token.replaceFirst("^#", "");
        var history = marks.computeIfAbsent(witnessId, k -> new TreeMap<>());
        if(disabled.contains(witnessId)){
          history.put(xmlOffset,new Target("","",null));
          continue;
        }
        String match = key;
        if (!isLineBreak && facsimile.isEmpty() && !a(element, "n").isEmpty()) {
          var matches =
              project.witnesses().stream()
                  .filter(v -> v.id().equals(witnessId))
                  .flatMap(v -> v.images().stream())
                  .filter(im -> im.label().equalsIgnoreCase(a(element, "n")))
                  .toList();
          if (matches.size() == 1) match = matches.get(0).surface();
        }
        if(!isLineBreak && sequences.containsKey(witnessId)){
          int sequenceIndex=counters.merge(witnessId,1,Integer::sum)-1;
          var keys=sequences.get(witnessId);
          if(!witnessId.equals(owners.get(match))) match=sequenceIndex<keys.size()?keys.get(sequenceIndex):"";
        }
        if(facsimile.indexOf(' ')>=0 || facsimile.indexOf('\t')>=0 ||
            facsimile.indexOf('\n')>=0 || facsimile.indexOf('\r')>=0){
          var candidates=new LinkedHashSet<String>();
          for(String ref:facsimile.strip().split("\\s+"))
            if(ref.startsWith("#") && witnessId.equals(owners.get(ref.substring(1))))
              candidates.add(ref.substring(1));
          if(candidates.size()!=1){
            diagnostics.note(witnessId,"multiple_facs · "+Lang.t("oxygen.msg.multiFacs"),facsimile);
            history.put(xmlOffset,new Target("","",null));
            continue;
          }
          match=candidates.iterator().next();
        }
        if (!owners.getOrDefault(match, witnessId).equals(witnessId)) {
          history.put(xmlOffset, new Target("", "", null));
          continue;
        }
        if (!isLineBreak && !a(element, "n").isBlank()) {
          var zones =
              namedZones.getOrDefault(
                  Bindings.key(match, a(element, "n").toLowerCase(Locale.ROOT)), List.of());
          if (zones.size() == 1) match = zones.get(0);
        }
        var target = surfaces.get(match);
        var folio = folios.computeIfAbsent(witnessId, k -> new TreeMap<>());
        if (isLineBreak && facsimile.isEmpty() && !folio.isEmpty())
          target = folio.lastEntry().getValue();
        if (target == null && !facsimile.isEmpty() && !facsimile.startsWith("#"))
          target = new Target(facsimile, resolve(project, facsimile), null);
        if(target!=null && target.image().startsWith("http://"))
          diagnostics.note(witnessId,"http_blocked · "+Lang.t("oxygen.msg.scheme"),target.page());
        if(limited.contains(witnessId) && target!=null && !witnessId.equals(owners.get(target.page())))
          target=new Target("","",null);
        if (!isLineBreak) {
          String name = a(element, "n");
          pageNames
              .computeIfAbsent(witnessId, z -> new TreeMap<>())
              .put(xmlOffset, name.isEmpty() ? match : name);
          history.putIfAbsent(
              xmlOffset, new Target(name.isEmpty() ? "" : Lang.t("oxygen.msg.folio") + " " + name, "", null));
        }
        if (!isLineBreak)
          folio.put(xmlOffset, target == null ? new Target(match, "", null) : target);
        if (target != null) history.put(xmlOffset, target);
        else if (!match.isEmpty()) history.put(xmlOffset, new Target(match, "", null));
        else if (!history.isEmpty()) {
          var previous = history.lastEntry().getValue();
          history.put(xmlOffset, new Target(previous.page, previous.image, null));
        } else history.put(xmlOffset, new Target("", "", null));
      }
    }
  }

  /**
   * Load the pivot first even if the project lists it last. During interactive reading, roll back a
   * failed witness before building the inverse click index.
   */
  private void loadAlignments(Project project) throws Exception {
    Witness base = project.witnesses().stream()
        .filter(w -> w.id().equals(project.base())).findFirst().orElse(null);
    for (boolean isPivot : new boolean[] {true, false})
      for (var witness : project.witnesses())
        if (witness.alignment() != null && isPivot == witness.id().equals(project.base())) {
          if (!isPivot) diagnostics.secondary.add(witness.id());
          if (!tolerant) {
            loadAlignment(witness, base, isPivot);
            continue;
          }
          try {
            if (!isPivot && pivot.isEmpty())
              throw new IllegalArgumentException(
                  Lang.t("oxygen.detail.pivotMissing"));
            loadAlignment(witness, base, isPivot);
          } catch (Exception failure) {
            if (failure instanceof InterruptedException) throw failure;
            if (isPivot) {
              pivot.clear();
              aligned.clear();
            } else
              for (var group : aligned.values())
                group.removeIf(line -> line.witness.equals(witness.id()));
            lineScale.keySet().removeIf(line -> line.witness.equals(witness.id()));
            alerts.discard(witness.id());
            diagnostics.unavailable.add(witness.id());
            diagnostics.note(
                witness.id(),
                Lang.t("oxygen.msg.suspended"),
                witness.alignment() + " · " + Diagnostics.message(failure));
          }
        }
  }

  // The project selects the file. Metadata can confirm this mapping but never redirect it.
  private boolean mismatch(Witness owner, Witness expected, Object value, String code) {
    String name = Objects.toString(value, "");
    if (name.isEmpty() || name.equals(expected.id()) || name.equals(expected.siglum())) return false;
    diagnostics.uncertain.add(owner.id());
    diagnostics.note(owner.id(), code + " · " + Lang.t("oxygen.msg.identity"),
        name.substring(0, Math.min(80, name.length())) + " ≠ " + expected.id() + " / " + expected.siglum());
    return true;
  }

  Alerts alerts = new Alerts();

  /**
   * Read one alignment in file order. The nth pivot row matches the nth pivot lb. Its local line
   * number only participates in the key.
   */
  private void loadAlignment(Witness witness, Witness base, boolean isPivot) throws Exception {
    var json = (Map<?, ?>) Json.parse(Safety.text(witness.alignment(), Safety.ALIGNMENT_BYTES));
    require(json != null && json.get("meta") instanceof Map, Lang.t("oxygen.detail.meta"));
    var meta = (Map<?, ?>) json.get("meta");
    require(
        "tei-manuscript-alignment".equals(meta.get("format"))
            && "1".equals(String.valueOf(meta.get("format_version"))),
        Lang.t("oxygen.detail.format"));
    if (mismatch(witness, witness, meta.get("witness"), "witness_mismatch") && isPivot)
      diagnostics.uncertainBase = true;
    if (!isPivot) mismatch(witness, base, meta.get("base_witness"), "pivot_mismatch");
    int pivotIndex = 0;
    var seenLineKeys = new HashSet<String>();
    var readingOrder = new HashMap<Line, Integer>();
    require(json.get("pages") instanceof List, Lang.t("oxygen.detail.pages"));
    var pages = (List<?>) json.get("pages");
    int pageNumber = 0;
    var rule=bindings.policies.get(witness.id());
    if(rule==null)rule=new ImagePolicy(witness.alignment().toAbsolutePath().getParent(),witness.id(),bindings.warnings);
    String[] pageImages=rule.resolvePages(witness,pages);
    for(int i=0;i<pageImages.length;i++)
      if(pageImages[i]!=null && pageImages[i].startsWith("http://"))
        diagnostics.note(witness.id(),"http_blocked · "+Lang.t("oxygen.msg.scheme"),Integer.toString(i+1));
    var linkedPivotKeys = new HashSet<String>();
    for (Object obj : (List<?>) json.get("pages")) {
      var page = (Map<?, ?>) obj;
      require(page.get("id") instanceof String s && !s.isBlank(), Lang.t("oxygen.detail.pageId"));
      require(
          !page.containsKey("lines") || page.get("lines") instanceof List,
          Lang.t("oxygen.detail.lines") + " " + page.get("id"));
      for (Object item : page.get("lines") == null ? List.of() : (List<?>) page.get("lines")) {
        var row = (Map<?, ?>) item;
        Object lineId =
            isPivot || row.get("alto_id") == null || row.get("alto_id").equals("")
                ? row.get("line")
                : row.get("alto_id");
        String key = page.get("id") + "::" + lineId;
        require(lineId != null && seenLineKeys.add(key), Lang.t("oxygen.detail.line") + " " + key);
        Box sourceBox = readBox(row, witness, key);
        String pageId = page.get("id").toString();
        var layout =
            bindings.layouts.get(
                Bindings.key(witness.id(), pageId, Resources.str(row.get("alto_id"))));
        boolean useLayout = layout != null && sourceBox == null;
        if (useLayout) sourceBox = layout.box();
        String image=pageImages[pageNumber];
        boolean denied="".equals(image);
        if(image==null){
          String sid=Resources.str(page.get("tei_surface_id"));
          image=surfaces.containsKey(sid) && witness.id().equals(owners.getOrDefault(sid,witness.id()))
              ?surfaces.get(sid).image():"";
        }
        var line = new Line(witness.id(), key, sourceBox, image);
        if(denied)suppressed.add(line);
        double width = page.get("alto_width") instanceof Number n ? n.doubleValue() : 0;
        double height = page.get("alto_height") instanceof Number n ? n.doubleValue() : 0;
        if (useLayout) {
          width = layout.width();
          height = layout.height();
        }
        if (width > 0 && height > 0) lineScale.put(line, new Scale(0, 0, width, height));
        if (sourceBox == null) diagnostics.note(witness.id(), Lang.t("oxygen.msg.box"), key);
        alerts.add(line, row.get("base_keys"));
        if (isPivot) {
          require(pivotIndex < pivotOffsets.size(), Lang.t("oxygen.detail.extraLines"));
          pivot.put(pivotOffsets.get(pivotIndex++), key);
          aligned.put(key, new ArrayList<>(List.of(line)));
        } else {
          linkSecondaryLine(witness, row, line, key, readingOrder, linkedPivotKeys);
        }
      }
      alerts.endPage(++pageNumber == pages.size(), lineScale);
    }

    if (!isPivot)
      for (var entry : pivot.entrySet())
        if (!linkedPivotKeys.contains(entry.getValue())
            && gap(witness.id(), entry.getKey()) == null)
          diagnostics.note(witness.id(), Lang.t("oxygen.msg.orphan"), entry.getValue());
    if (!isPivot)
      for (var group : aligned.values())
        group.sort(
            Comparator.comparingLong(
                line -> readingOrder.containsKey(line) ? readingOrder.get(line) : Long.MIN_VALUE));
    if (isPivot)
      require(
          pivotIndex == pivotOffsets.size(),
          Lang.t("oxygen.detail.lineCount") + " "
              + pivotIndex
              + ", XML "
              + pivotOffsets.size());
  }

  /** Validate a supplied rectangle before considering an external layout useLayout. */
  private Box readBox(Map<?, ?> row, Witness witness, String key) {
    var rawRectangle = row.get("bbox");
    Box sourceBox = null;
    if (rawRectangle != null)
      try {
        var b = (Map<?, ?>) rawRectangle;
        var candidate = new Box(num(b, "hpos"), num(b, "vpos"), num(b, "width"), num(b, "height"));
        require(candidate.x() >= 0 && candidate.y() >= 0, Lang.t("oxygen.detail.negative"));
        sourceBox = candidate;
      } catch (RuntimeException failure) {
        if (!tolerant) throw failure;
        diagnostics.note(witness.id(), Lang.t("oxygen.msg.boxBad"), key);
      }
    return sourceBox;
  }

  static double num(Map<?, ?> b, String key) {
    return ((Number) b.get(key)).doubleValue();
  }

  /**
   * A single physical line can span multiple pivot lines. Keep every link so the inverse index can
   * offer all matching XML positions after an image click.
   */
  private void linkSecondaryLine(
      Witness witness,
      Map<?, ?> row,
      Line line,
      String key,
      Map<Line, Integer> readingOrder,
      Set<String> linkedPivotKeys) {
    int order = 0;
    Object value = row.get("order");
    if (value != null) {
      try {
        order = value instanceof java.math.BigDecimal n
            ? n.intValueExact() : Integer.parseInt(value.toString());
      } catch (NumberFormatException | ArithmeticException invalid) {
        diagnostics.note(witness.id(), "invalid_order · " + Lang.t("oxygen.msg.orderIgnored"), key);
      }
    }
    readingOrder.put(line, order);
    Object pivotKeys = row.get("base_keys");
    if (pivotKeys == null || pivotKeys.equals(List.of())) pivotKeys = row.get("keys816");
    if (pivotKeys == null || pivotKeys.equals(List.of()))
      diagnostics.note(witness.id(), Lang.t("oxygen.msg.pivotMissing"), key);
    if (pivotKeys != null)
      for (Object pivotKey : (List<?>) pivotKeys) {
        require(pivotKey instanceof String, Lang.t("oxygen.detail.keyType") + " " + key);
        if (tolerant && !aligned.containsKey(pivotKey)) {
          diagnostics.note(witness.id(), Lang.t("oxygen.msg.unknown"), key + " → " + pivotKey);
          continue;
        }
        linkedPivotKeys.add((String) pivotKey);
        require(aligned.containsKey(pivotKey), Lang.t("oxygen.msg.unknown") + " " + pivotKey);
        aligned.get(pivotKey).add(line);
      }
  }
}
