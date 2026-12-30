// SPDX-License-Identifier: Apache-2.0
package varians;

import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.URI;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.function.*;
import javax.swing.*;
import javax.swing.event.*;
import ro.sync.ecss.extensions.api.*;
import ro.sync.ecss.extensions.api.node.*;
import ro.sync.exml.plugin.workspace.WorkspaceAccessPluginExtension;
import ro.sync.exml.workspace.api.PluginWorkspace;
import ro.sync.exml.workspace.api.editor.WSEditor;
import ro.sync.exml.workspace.api.editor.page.WSTextBasedEditorPage;
import ro.sync.exml.workspace.api.editor.page.author.WSAuthorEditorPage;
import ro.sync.exml.workspace.api.editor.page.text.WSTextEditorPage;
import ro.sync.exml.workspace.api.standalone.*;

/**
 * Oxygen workspace entry point. Tracks active documents on the Swing event thread and delegates
 * parsing and image decoding to workers. Start at poll() to follow a caret change.
 */
public class OxygenExtension implements WorkspaceAccessPluginExtension {
  static final int COUNT = 32;
  final Layouts layouts = new Layouts(this);
  static final String PREFIX = "VariansWitness";
  final Map<String, WitnessPanel> views = new LinkedHashMap<>();
  final Map<JDialog, WitnessPanel> windows = new LinkedHashMap<>();
  final Map<Path, Path> sessions = new HashMap<>();
  final SessionSafety policy = new SessionSafety();
  final Set<Path> folders = policy.folders;
  final ExecutorService worker = Executors.newSingleThreadExecutor(r -> daemon(r, "Varians XML"));
  final ExecutorService images =
      new ThreadPoolExecutor(
          2,
          2,
          0L,
          TimeUnit.MILLISECONDS,
          new ArrayBlockingQueue<>(Safety.IMAGE_QUEUE),
          r -> daemon(r, "Varians images"),
          new ThreadPoolExecutor.AbortPolicy());

  static Thread daemon(Runnable r, String name) {
    var t = new Thread(r, name);
    t.setDaemon(true);
    return t;
  }

  volatile int width = 2048;
  final TileStore store =
      new TileStore(
          Safety.IMAGE_CACHE,
          images,
          uri -> {
            policy.checkRequest(uri);
            int w = width;
            return Gallica.api(uri)
                ? Gallica.load(uri, this::authorizedRead)
                : w == 0 ? authorizedRead(uri) : Resources.optimized(uri, w, this::authorizedRead);
          });
  volatile boolean economical = true;
  final TileStore thumbnails =
      new TileStore(Safety.TILE_CACHE, images, uri -> Resources.sampled(uri, 520));
  final TileStore originals = new TileStore(0, images, this::authorizedRead);
  final javax.swing.Timer timer = new javax.swing.Timer(130, e -> poll());
  StandalonePluginWorkspace workspace;
  final Map<String, DockSlot> slots = new LinkedHashMap<>();
  boolean busy() { return false; }
  void extraActions(JMenu menu,JMenuBar bar) {}
  void afterMenu(JMenuBar bar) {}
  WSTextBasedEditorPage page;
  Path file;
  Reading reading, baseline;
  int authorChars;
  long authorMillis, peakAuthorMillis, authorSamples;
  static int quietMillis(int chars,long duration){
    int size=chars>=8_000_000?1200:chars>=4_000_000?800:chars>=1_000_000?450:260;
    return duration<=100?size:(int)Math.max(size,Math.min(2000,4*duration));
  }
  Runnable detach = () -> {};
  int ticket, last = -2;
  long due;
  private long retryDelay = 1000;
  private String lastFailure;
  boolean closed;

  Future<?> pending;

  public void applicationStarted(StandalonePluginWorkspace ws) {
    workspace = ws;
    try {
      int value =
          java.util.prefs.Preferences.userRoot().node(DisplayPrefs.ROOT).getInt("width", 2048);
      if (Set.of(0, 1024, 2048, 4096).contains(value)) width = value;
    } catch (RuntimeException ignored) {
    }
    ws.addViewComponentCustomizer(
        info -> {
          String id = info.getViewID();
          if (Layouts.ID.equals(id)) {
            info.setTitle(Lang.t("oxygen.mosaic"));
            info.setComponent(layouts.dock);
            return;
          }
          if (id == null || !id.matches(PREFIX + "[1-9][0-9]?")) return;
          int n = Integer.parseInt(id.substring(PREFIX.length()));
          if (n > COUNT) return;
          var panel = views.computeIfAbsent(id, k -> make(n - 1));
          info.setTitle("Varians · " + n);
          info.setComponent(slots.computeIfAbsent(id, key -> new DockSlot(panel, n)));
        });
    ws.addMenuBarCustomizer(
        bar -> {
          for (int i = 0; i < bar.getMenuCount(); i++)
            if (bar.getMenu(i) != null && "varians.menu".equals(bar.getMenu(i).getName())) return;
          var menu = new JMenu("Varians");
          menu.setName("varians.menu");
          action(menu, Lang.t("oxygen.active"), () -> activate(null));
          action(
              menu,
              Lang.t("oxygen.link"),
              () -> {
                var picker = new JFileChooser();
                picker.setDialogTitle(Lang.t("oxygen.project"));
                if (picker.showOpenDialog(bar) == JFileChooser.APPROVE_OPTION)
                  activate(picker.getSelectedFile().toPath());
              });
          action(menu,Lang.t("oxygen.resume"),()->savedProject(false));
          action(menu,Lang.t("oxygen.forget"),()->savedProject(true));
          var stop = new JMenuItem(Lang.t("oxygen.closeAll"));
          stop.addActionListener(event -> stopFollowing());
          menu.add(stop);
          menu.addMenuListener(new javax.swing.event.MenuListener() {
            public void menuSelected(javax.swing.event.MenuEvent event) { stop.setEnabled(!busy()); }
            public void menuDeselected(javax.swing.event.MenuEvent event) {}
            public void menuCanceled(javax.swing.event.MenuEvent event) {}
          });
          action(menu, Lang.t("oxygen.diagnose"), () -> diagnose(bar));
          action(
              menu,
              Lang.t("oxygen.status"),
              () -> {
                var current = reading;
                if (current == null) {
                  displayReport(
                      bar,
                      Lang.t("oxygen.msg.inactive"));
                  return;
                }
                var rows = current.sync.report();
                displayReport(
                    bar,
                    (current.incremental ? Lang.t("oxygen.msg.partial") : Lang.t("oxygen.msg.complete"))
                        + " · "
                        + Lang.t("oxygen.msg.count") + " · " + current.displayed.size()
                        + "\n"
                        + (rows.isEmpty()
                            ? Lang.t("oxygen.msg.clear")
                            : String.join("\n", rows)));
              });
          action(menu,Lang.t("oxygen.servers"),()->manageServers(bar));
          action(
              menu, Lang.t("oxygen.log"), () -> displayReport(bar, policy.report()));
          action(
              menu,
              Lang.t("oxygen.refresh"),
              () -> {
                store.clear();
                originals.clear();
                thumbnails.clear();
                policy.retry();
                if (file != null) {
                  dirty();
                  baseline = null;
                }
              });
          var sizes = new JMenu(Lang.t("oxygen.width"));
          var group = new ButtonGroup();
          for (int w : new int[] {1024, 2048, 4096, 0}) {
            var item = new JRadioButtonMenuItem(w == 0 ? Lang.t("oxygen.original") : w + " px", width == w);
            item.addActionListener(
                e -> {
                  width = w;
                  store.clear();
                  originals.clear();
                  thumbnails.clear();
                  try {
                    java.util.prefs.Preferences.userRoot()
                        .node(DisplayPrefs.ROOT)
                        .putInt("width", w);
                  } catch (RuntimeException ignored) {
                  }
                  if (file != null) dirty();
                });
            group.add(item);
            sizes.add(item);
          }
          menu.add(sizes);
          var low = new JCheckBoxMenuItem(Lang.t("oxygen.thumb"), economical);
          low.addActionListener(
              e -> {
                economical = low.isSelected();
                thumbnails.clear();
                if (file != null) {
                  dirty();
                  baseline = null;
                }
              });
          menu.add(low);
          action(
              menu,
              Lang.t("oxygen.fit"),
              () -> panels().forEach(p -> p.picture.focusLines()));
          action(
              menu,
              Lang.t("workspace.attach_all"),
              () -> {
                if (busy()) return;
                reattach(List.copyOf(slots.values()));
              });
          action(
              menu, Lang.t("oxygen.reset"), () -> panels().forEach(WitnessPanel::defaults));
          menu.addSeparator();
          layouts.menu(menu);
          action(menu, Lang.t("oxygen.window"), this::floating);
          extraActions(menu,bar);
          menu.addSeparator();
          action(
              menu,
              Lang.t("oxygen.stop"),
              () -> {
                if (busy()) return;
                store.clear();
                originals.clear();
                thumbnails.clear();
                pauseLinks();
                sessions.clear();
                policy.reset();
                reset(Lang.t("oxygen.msg.stopped"));
              });
          Lang.menu(menu);
          action(menu, Lang.t("menu.help"), () -> Lang.help(bar).setVisible(true));
          bar.add(menu);
          if (!startupScheduled) {
            startupScheduled = true;
            SwingUtilities.invokeLater(() -> {
              if (!closed && !busy() && sessions.isEmpty()) hideAllViews();
            });
          }
          afterMenu(bar);
        });
    timer.start();
  }

  void displayReport(JMenuBar bar, String report) {
    if (closed) return;
    var text = new JTextArea(report, 18, 62);
    text.setEditable(false);
    text.setLineWrap(true);
    text.setWrapStyleWord(true);
    text.setCaretPosition(0);
    Object[] options = {Lang.t("common.save")+"…", Lang.t("common.close")};
    if (JOptionPane.showOptionDialog(
            bar,
            new JScrollPane(text),
            Lang.t("oxygen.msg.diag"),
            JOptionPane.DEFAULT_OPTION,
            JOptionPane.INFORMATION_MESSAGE,
            null,
            options,
            options[1])
        != 0) return;
    var save = new JFileChooser();
    save.setSelectedFile(new File("Diagnostic-Varians-" + System.currentTimeMillis() + ".txt"));
    if (save.showSaveDialog(bar) == JFileChooser.APPROVE_OPTION)
      try {
        Files.writeString(save.getSelectedFile().toPath(), report, StandardOpenOption.CREATE_NEW);
      } catch (IOException failure) {
        JOptionPane.showMessageDialog(
            bar, Lang.t("oxygen.msg.saveError"));
      }
  }

  void diagnose(JMenuBar bar) {
    var picker = new JFileChooser();
    picker.setDialogTitle(Lang.t("oxygen.check"));
    if (file != null && sessions.get(file) != null)
      picker.setSelectedFile(sessions.get(file).toFile());
    if (picker.showOpenDialog(bar) != JFileChooser.APPROVE_OPTION) return;
    var path = picker.getSelectedFile().toPath();
    worker.submit(
        () -> {
          String report = Diagnostics.inspect(path);
          SwingUtilities.invokeLater(() -> displayReport(bar, report));
        });
  }

  static void action(JMenu menu, String label, Runnable task) {
    var item = new JMenuItem(label);
    item.addActionListener(e -> task.run());
    menu.add(item);
  }

  WitnessPanel make(int index) {
    var p = new WitnessPanel(index, this::load, this::navigate);
    if (!java.awt.GraphicsEnvironment.isHeadless()) p.defer();
    if (reading != null) p.update(reading, last);
    return p;
  }

  final ProjectLinks links=new ProjectLinks();
  long lookup;
  private WSEditor observed;
  private String observedUrl;
  private boolean hadViews;
  private long noViewsSince;

  void persisted(boolean saved) {
    if (!saved && !java.awt.GraphicsEnvironment.isHeadless())
      JOptionPane.showMessageDialog(null,Lang.t("oxygen.storage"));
  }

  void pauseLinks() {
    lookup++;
    hadViews=false;
    noViewsSince=0;
    for (Path config:new HashSet<>(sessions.values()))
      if (config!=null) persisted(links.pause(config));
  }

  void savedProject(boolean forget) {
    if (busy() || closed) return;
    try {
      Path current=location(active());
      var options=links.choices(current);
      if (options.isEmpty()) {
        JOptionPane.showMessageDialog(null,Lang.t("oxygen.noLink"));
        return;
      }
      Path config=options.size()==1 ? options.get(0) :
          (Path)JOptionPane.showInputDialog(null,Lang.t("oxygen.project"),"Varians",
          JOptionPane.QUESTION_MESSAGE,null,options.toArray(),options.get(0));
      if (config==null) return;
      if (!forget) { activate(config); return; }
      if (JOptionPane.showConfirmDialog(null,Lang.t("oxygen.forget")+"\n"+config,
            "Varians",JOptionPane.OK_CANCEL_OPTION)!=JOptionPane.OK_OPTION) return;
      lookup++;
      if (sessions.containsValue(config)) stopFollowing();
      persisted(links.forget(config));
    } catch (Exception ex) { JOptionPane.showMessageDialog(null,Lang.t("oxygen.noLink")); }
  }

  // Check only on an editor or URL change. Read saved project files off the Swing thread.
  void observe(WSEditor editor,Object next) throws Exception {
    if (busy() || links.empty()) return;
    var url=editor==null ? null : editor.getEditorLocation();
    var address=url==null ? null : url.toExternalForm();
    if (!(next instanceof WSTextEditorPage || next instanceof WSAuthorEditorPage)) {
      if (observed!=null) lookup++;
      observed=null;
      observedUrl=null;
      return;
    }
    if (editor==observed && Objects.equals(address,observedUrl)) return;
    observed=editor;
    observedUrl=address;
    long request=++lookup;
    if (url==null || !"file".equals(url.getProtocol())) return;
    Path path=Path.of(url.toURI()).toAbsolutePath().normalize();
    if (sessions.containsKey(path)) return;
    Path config=links.automatic(path);
    if (config==null) return;
    worker.submit(()->{
      try {
        if (!path.equals(path.toRealPath()) || !SaveGuard.status(config).isEmpty()) return;
        var members=ProjectLinks.validate(config,path);
        if (members.isEmpty()) return;
        SwingUtilities.invokeLater(()->{
          if (closed || busy() || request!=lookup || active()!=editor ||
              !config.equals(links.automatic(path)) || editor.getEditorLocation()==null ||
              !address.equals(editor.getEditorLocation().toExternalForm())) return;
          follow(path,config,members);
        });
      } catch (Exception ignored) {
        // A missing or moved project must not interrupt editing. Manual resume reports details.
      }
    });
  }

  boolean openDefaults, startupScheduled;

  // Oxygen may restore a previous perspective even for views declared initially hidden.
  void hideAllViews() {
    layouts.closeScreens();
    layouts.dock.empty();
    layouts.edition = null;
    layouts.assigned.clear();
    slots.values().forEach(DockSlot::attach);
    for (var dialog : List.copyOf(windows.keySet())) {
      windows.remove(dialog).visibility(false);
      dialog.dispose();
    }
    for (int i = 1; i <= COUNT; i++) workspace.hideView(PREFIX + i);
    workspace.hideView(Layouts.ID);
  }

  /** End tracking without closing documents or shutting down the reusable plugin. */
  void stopFollowing() {
    if (busy() || closed) return;
    pauseLinks();
    navigationSequence++;
    policy.reset();
    sessions.clear();
    openDefaults = false;
    reset("");
    hideAllViews();
    store.clear();
    originals.clear();
    thumbnails.clear();
  }

  /**
   * Return plugin-owned children to their original slots and ask Oxygen to reveal the corresponding
   * views.
   */
  void reattach(List<DockSlot> targets) {
    for (var slot : targets)
      if (!slot.attached()) {
        slot.attach();
        workspace.showView(PREFIX + slot.number, true);
      }
  }

  void floating() {
    if (reading == null || layouts.live().size() >= reading.displayed.size()) {
      JOptionPane.showMessageDialog(
          null, Lang.t("oxygen.msg.extra"));
      return;
    }
    floatingRaw();
  }

  void floatingRaw() {
    JDialog dialog = new JDialog((java.awt.Frame) null, "Varians · " + Lang.t("diagnostics.column.witness"), false);
    int slot = COUNT;
    var used = new HashSet<Integer>();
    for (var other : windows.values()) used.add(other.slot);
    while (used.contains(slot)) slot++;
    var p = make(slot);
    windows.put(dialog, p);
    dialog.setContentPane(p);
    dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
    dialog.addWindowListener(
        new WindowAdapter() {
          public void windowClosed(WindowEvent e) {
            windows.remove(dialog);
            p.clear("");
          }
        });
    dialog.setSize(520, 700);
    dialog.setLocationByPlatform(true);
    dialog.setVisible(true);
  }

  List<WitnessPanel> panels() {
    var list = new ArrayList<>(views.values());
    list.addAll(windows.values());
    layouts.collect(list);
    return list;
  }

  WSEditor active() {
    return workspace.getCurrentEditorAccess(PluginWorkspace.MAIN_EDITING_AREA);
  }

  static Path location(WSEditor editor) throws Exception {
    if (editor == null
        || editor.getEditorLocation() == null
        || !"file".equals(editor.getEditorLocation().getProtocol())) return null;
    return Path.of(editor.getEditorLocation().toURI()).toRealPath();
  }

  /** Begin following the current edition with the requested project configuration. */
  void activate(Path config) {
    try {
      var editor = active();
      var path = location(editor);
      if (path == null || !(editor.getCurrentPage() instanceof WSTextBasedEditorPage))
        throw new IOException(Lang.t("oxygen.msg.openLocal"));
      lookup++;
      Set<Path> members=Set.of(path);
      if (config != null) {
        config = config.toRealPath();
        String status = SaveGuard.status(config);
        if (!status.isEmpty()) {
          policy.record(SessionSafety.Event.SAVE_MARKER);
          if (!java.awt.GraphicsEnvironment.isHeadless())
            JOptionPane.showMessageDialog(null, status, "Varians", JOptionPane.WARNING_MESSAGE);
        }
        members=Assembly.open(Project.read(config).edition()).files();
        if (!members.contains(path)) throw new IOException(Lang.t("oxygen.msg.outside"));
        if (!busy()) persisted(links.remember(config,members));
      }
      follow(path,config,members);
    } catch (Exception failure) {
      JOptionPane.showMessageDialog(
          null, failure.getMessage(), "Varians", JOptionPane.WARNING_MESSAGE);
    }
  }

  void follow(Path path,Path config,Set<Path> members) {
    if (config!=null) {
      sessions.values().removeIf(config::equals);
      for (Path member:members) sessions.put(member,config);
      folders.add(config.getParent());
    }
    sessions.put(path,config);
    folders.add(path.getParent());
    openDefaults=true;
    hadViews=false;
    noViewsSince=0;
    reset(Lang.t("oxygen.msg.index"));
    poll();
  }

  void reset(String message) {
    lastFailure = null;
    retryDelay = 1000;
    detach.run();
    detach = () -> {};
    page = null;
    file = null;
    authorChars=0;
    authorMillis=0;
    reading = null;
    baseline = null;
    ticket++;
    last = -2;
    due = 0;
    if (pending != null) pending.cancel(true);
    for (var p : panels()) {
      p.update(null, -1);
      p.clear(message);
    }
  }

  /** Invalidate obsolete work and defer rebuilding while the user is typing. */
  void dirty() {
    if (!SwingUtilities.isEventDispatchThread()) {
      SwingUtilities.invokeLater(this::dirty);
      return;
    }
    if (closed || page == null) return;
    retryDelay = 1000;
    if (reading != null) baseline = reading;
    ticket++;
    due = System.currentTimeMillis() + (page instanceof WSAuthorEditorPage?quietMillis(authorChars,authorMillis):260);
    reading = null;
    last = -2;
    if (pending != null) pending.cancel(true);
  }

  /** Subscribe to edits using the event API appropriate to the active editor mode. */
  void watch(WSTextBasedEditorPage p) {
    if (p instanceof WSTextEditorPage t) {
      var document = t.getDocument();
      var listener =
          new DocumentListener() {
            public void insertUpdate(DocumentEvent e) {
              dirty();
            }

            public void removeUpdate(DocumentEvent e) {
              dirty();
            }

            public void changedUpdate(DocumentEvent e) {}
          };
      document.addDocumentListener(listener);
      detach = () -> document.removeDocumentListener(listener);
    } else if (p instanceof WSAuthorEditorPage a) {
      var doc = a.getDocumentController();
      var listener =
          new AuthorListenerAdapter() {
            public void attributeChanged(AttributeChangedEvent e) {
              dirty();
            }

            public void authorNodeNameChanged(AuthorNode n) {
              dirty();
            }

            public void authorNodeStructureChanged(AuthorNode n) {
              dirty();
            }

            public void documentChanged(AuthorDocument a, AuthorDocument b) {
              dirty();
            }

            public void contentDeleted(DocumentContentDeletedEvent e) {
              dirty();
            }

            public void contentInserted(DocumentContentInsertedEvent e) {
              dirty();
            }
          };
      doc.addAuthorListener(listener);
      detach = () -> doc.removeAuthorListener(listener);
    }
  }

  static String attr(AuthorElement el, String key) {
    var v = el.getAttribute(key);
    return v == null ? "" : v.getValue();
  }

  static List<Reading.Anchor> author(WSAuthorEditorPage p) throws Exception {
    var out = new ArrayList<Reading.Anchor>();
    var nodes =
        p.getDocumentController()
            .findNodesByXPath(
                "//*[namespace-uri()='http://www.tei-c.org/ns/1.0' and (local-name()='lb' or local-name()='pb' or local-name()='lacunaStart' or local-name()='lacunaEnd')]",
                true,
                true,
                true);
    for (var node : nodes) {
      var el = (AuthorElement) node;
      out.add(
          new Reading.Anchor(
              new Reading.Mark(
                  el.getLocalName(),
                  attr(el, "edRef"),
                  attr(el, "facs"),
                  attr(el, "n"),
                  attr(el, "wit")),
              el.getStartOffset(),
              el.getEndOffset() + 1));
    }
    return out;
  }

  static String content(WSEditor editor, WSTextBasedEditorPage p) throws Exception {
    if (p instanceof WSTextEditorPage t)
      return t.getDocument().getText(0, t.getDocument().getLength());
    try (var reader = editor.createContentReader();
        var writer = new StringWriter()) {
      reader.transferTo(writer);
      return writer.toString();
    }
  }

  /**
   * React to document changes, pending indexing work and cursor motion on the Swing event thread.
   */
  void poll() {
    if (closed || (sessions.isEmpty() && links.empty())) return;
    WSEditor ed;
    try {
      ed = active();
      var next = ed == null ? null : ed.getCurrentPage();
      observe(ed,next);
      if (sessions.isEmpty()) return;
      if (next != page || page == null || !file.toUri().equals(ed.getEditorLocation().toURI())) {
        var path = location(ed);
        if (path == null || !sessions.containsKey(path)
            || !(next instanceof WSTextEditorPage || next instanceof WSAuthorEditorPage)) {
          if (page != null) reset(Lang.t("oxygen.msg.chooseTEI"));
          return;
        }
        if (page != next || !path.equals(file)) {
          reset(Lang.t("oxygen.msg.index"));
          page = (WSTextBasedEditorPage) next;
          file = path;
          watch(page);
          due = 1;
        }
      }
    } catch (Exception failure) {
      // Detach the old editor and invalidate queued callbacks before returning to it.
      String message = Diagnostics.message(failure);
      if (page != null || !message.equals(lastFailure)) {
        reset(Lang.t("oxygen.msg.paused") + " · " + message);
        recordFailure(message);
      }
      return;
    }
    try {
      if (due != 0 && System.currentTimeMillis() >= due) {
        scheduleIndex(ed);
      }
      if (reading != null) {
        int position = reading.toXml(page.getCaretOffset());
        // A master in Author mode can expose milestones of several included documents.
        if (reading.needsSegment(position)) {
          for (var panel : panels()) panel.update(null,-1);
          reading=null;
          baseline=null;
          last=-2;
          ticket++;
          scheduleIndex(ed);
          return;
        }
        layouts.edition(reading);
        if (position != last) {
          last = position;
          for (var p : panels()) p.update(reading, position);
        }
        if (!busy()) {
          if (openDefaults) {
            openDefaults = false;
            layouts.initial();
          }
          layouts.reconcile();
          // Ignore brief transitions when Oxygen moves a view between docks.
          if (!layouts.live().isEmpty()) {
            hadViews=true;
            noViewsSince=0;
          } else if (hadViews && sessions.get(file)!=null) {
            if (noViewsSince==0) noViewsSince=System.nanoTime();
            else if (System.nanoTime()-noViewsSince>1_500_000_000L) stopFollowing();
          }
        } else openDefaults = false;
      }
    } catch (Exception failure) {
      problem(failure);
    }
  }

  private void recordFailure(String message) {
    if (!message.equals(lastFailure)) policy.record(SessionSafety.Event.READ_FAILED);
    lastFailure = message;
  }

  void problem(Exception failure) {
    if (closed || page == null) return;
    String message = Diagnostics.message(failure);
    recordFailure(message);
    ticket++;
    if (pending != null) pending.cancel(true);
    reading = null;
    baseline = null;
    due = System.currentTimeMillis() + retryDelay;
    retryDelay = Math.min(30000, retryDelay * 2);
    last = -2;
    for (var p : panels()) {
      p.update(null, -1);
      p.clear(Lang.t("oxygen.msg.paused") + " · " + message);
    }
  }

  // A delayed cross-document request must never override a newer navigation.
  private long navigationSequence;

  /** Move the caret using the current reading and its editor coordinate mapping. */
  void navigate(int position) {
    long request = ++navigationSequence;
    try {
      if (reading == null || page == null || active() == null || page != active().getCurrentPage())
        return;
      int offset = reading.toEditor(position);
      if (offset < 0) {
        var origin = reading.assembly.origin(position);
        if (origin.file().equals(file)) return;
        sessions.put(origin.file(), sessions.get(file));
        if (!workspace.open(origin.file().toUri().toURL())) return;
        poll();
        int[] remaining = {40};
        var retry = new javax.swing.Timer(125, null);
        retry.addActionListener(
            e -> {
              if (closed || request != navigationSequence || --remaining[0] == 0 || !origin.file().equals(file)) {
                retry.stop();
                return;
              }
              if (reading != null) {
                retry.stop();
                var matches = reading.assembly.assembled(origin);
                if (matches.size() == 1 && reading.toEditor(matches.get(0)) >= 0)
                  navigate(matches.get(0));
              }
            });
        retry.start();
        return;
      }
      page.requestFocus();
      page.setCaretPosition(offset);
      page.scrollCaretToVisible();
    } catch (Exception failure) {
      problem(failure);
    }
  }

  void load(String url, BiConsumer<BufferedImage, String> reply) {
    load(url, reply, false);
  }

  void loadCell(String url, BiConsumer<BufferedImage, String> reply) {
    load(url, reply, true);
  }

  BufferedImage authorizedRead(URI uri) throws Exception {
    return policy.read(uri);
  }

  private boolean askingServer;
  private final List<Runnable> waitingImages=new ArrayList<>();

  boolean authorizeServer(URI uri) {
    askingServer=true;
    try {
      return confirmServer(uri);
    } finally {
      askingServer=false;
      waitingImages.forEach(SwingUtilities::invokeLater);
      waitingImages.clear();
    }
  }

  private boolean confirmServer(URI uri) {
    return policy.remote(uri, () -> {
      if (java.awt.GraphicsEnvironment.isHeadless()) return false;
      String[] choices={Lang.t("oxygen.allow"),Lang.t("oxygen.deny")};
      return JOptionPane.showOptionDialog(null,
          Lang.t("oxygen.trust").replace("{source}",SessionSafety.origin(uri)),
          "Varians",JOptionPane.DEFAULT_OPTION,JOptionPane.QUESTION_MESSAGE,
          null,choices,choices[1])==0;
    },()->persisted(false));
  }

  void revokeServer(String server) {
    boolean saved=policy.revoke(server);
    store.forget(server);
    originals.forget(server);
    thumbnails.forget(server);
    persisted(saved);
  }

  void manageServers(JMenuBar bar) {
    var servers=policy.servers();
    if (servers.isEmpty()) {
      JOptionPane.showMessageDialog(bar,Lang.t("oxygen.noServers"));
      return;
    }
    var list=new JList<>(servers.toArray(String[]::new));
    list.setVisibleRowCount(Math.min(8,servers.size()));
    list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    list.setSelectedIndex(0);
    var scroll=new JScrollPane(list);
    scroll.setPreferredSize(new java.awt.Dimension(480,Math.min(260,50+servers.size()*24)));
    String[] choices={Lang.t("oxygen.revoke"),Lang.t("common.close")};
    if (JOptionPane.showOptionDialog(bar,scroll,Lang.t("oxygen.servers"),
        JOptionPane.DEFAULT_OPTION,JOptionPane.PLAIN_MESSAGE,null,choices,choices[1])==0 &&
        list.getSelectedValue()!=null) revokeServer(list.getSelectedValue());
  }

  boolean confirmImages(String source) {
    return !java.awt.GraphicsEnvironment.isHeadless()
        && JOptionPane.showConfirmDialog(
                null,
                Lang.t("oxygen.msg.permission").replace("{source}",source),
                "Varians",
                JOptionPane.YES_NO_OPTION)
            == JOptionPane.YES_OPTION;
  }

  void load(String url, BiConsumer<BufferedImage, String> reply, boolean cell) {
    loadSource(url,reply,cell,reading,true);
  }

  private void loadSource(String url,BiConsumer<BufferedImage,String> reply,boolean cell,
                          Reading owner,boolean allowBackup) {
    try {
      var original = URI.create(url);
      var uri = Gallica.resolve(original, width);
      boolean unscaled = !allowBackup ||
          reading != null
              && reading.hits.values().stream()
                  .flatMap(m -> m.getOrDefault(url, List.of()).stream())
                  .anyMatch(region -> region.scale() == null);
      if (unscaled && !uri.equals(original))
        throw new IOException(Lang.t("oxygen.msg.sourceSize"));
      if ("https".equals(uri.getScheme()) && uri.getHost() != null) {
        // A modal Swing prompt can dispatch more requests from other panels.
        if (askingServer) {
          waitingImages.add(()->{
            if (!closed && owner==reading) loadSource(url,reply,cell,owner,allowBackup);
          });
          return;
        }
        if (!authorizeServer(uri)) {
          reply.accept(null, Lang.t("oxygen.msg.denied"));
          return;
        }
      } else if ("file".equals(uri.getScheme()) && uri.getAuthority() == null) {
        var local = Path.of(uri).toRealPath();
        if (!policy.local(local, () -> confirmImages(local.getParent().toString()))) {
          reply.accept(null, Lang.t("oxygen.msg.denied"));
          return;
        }
        // Decode the canonical path that the operator actually authorized.
        uri = local.toUri();
      } else throw new IOException(Lang.t("oxygen.msg.scheme"));
      boolean reduce =
          cell
              && economical
              && reading != null
              && !unscaled
              && "file".equals(uri.getScheme())
              && reading.hits.values().stream()
                  .anyMatch(m -> !m.getOrDefault(url, List.of()).isEmpty());
      URI requestUri=uri;
      Object grant=policy.token(requestUri);
      (unscaled ? originals : reduce ? thumbnails : store)
          .image(uri)
          .whenComplete(
              (image, error) ->
                  SwingUtilities.invokeLater(
                      () -> {
                        if (!closed) {
                          if (grant!=null && grant!=policy.token(requestUri)) {
                            reply.accept(null,Lang.t("oxygen.msg.denied"));
                            return;
                          }
                          if (error != null && allowBackup && owner!=null && reading==owner) {
                            String alternate=owner.sync.backup(url);
                            if(!alternate.isEmpty()){
                              // Apply the same permission gate to a second host. Never retry a denial.
                              loadSource(alternate,reply,false,owner,false);
                              return;
                            }
                          }
                          if (error != null) policy.record(SessionSafety.Event.IMAGE_FAILED);
                          reply.accept(image, error == null ? "" : error instanceof OutOfMemoryError ? Lang.t("oxygen.detail.memory") : error.getMessage());
                        }
                      }));
    } catch (Exception failure) {
      policy.record(SessionSafety.Event.IMAGE_FAILED);
      reply.accept(null, failure.getMessage());
    }
  }

  /** Release the editor session and its background resources on shutdown. */
  public boolean applicationClosing() {
    slots.values().forEach(DockSlot::attach);
    layouts.closeScreens();
    closed = true;
    timer.stop();
    store.clear();
    originals.clear();
    thumbnails.clear();
    reset("");
    worker.shutdownNow();
    images.shutdownNow();
    for (var dialog : List.copyOf(windows.keySet())) dialog.dispose();
    return true;
  }

  /**
   * Snapshot Oxygen state on the event thread. Only the current ticket may publish a result or
   * report an error after the worker finishes.
   */
  private void scheduleIndex(WSEditor ed) throws Exception {
    due = 0;
    long started=System.nanoTime();
    var xml = content(ed, page);
    var markers = page instanceof WSAuthorEditorPage a ? author(a) : null;
    if(markers!=null){
      authorChars=xml.length();
      authorMillis=(System.nanoTime()-started)/1_000_000;
      peakAuthorMillis=Math.max(peakAuthorMillis,authorMillis);
      authorSamples++;
    }
    int caret=page.getCaretOffset();
    int id = ticket;
    Path path = file, config = sessions.get(path);
    Reading previous = baseline;
    pending =
        worker.submit(
            () -> {
              try {
                var result = new Reading(path, config, xml, markers, previous, caret);
                SwingUtilities.invokeLater(
                    () -> {
                      if (ticket == id && !closed) {
                        retryDelay = 1000;
                        lastFailure = null;
                        reading = result;
                        baseline = null;
                        last = -2;
                        poll();
                      }
                    });
              } catch (Exception failure) {
                SwingUtilities.invokeLater(
                    () -> {
                      if (ticket == id) problem(failure);
                    });
              }
            });
  }
}
