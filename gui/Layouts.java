// SPDX-License-Identifier: Apache-2.0
package varians;

import static varians.OxygenExtension.*;

import java.awt.*;
import java.awt.event.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import javax.swing.*;

/**
 * Coordinates individual views, floating windows and mosaic boards. Persist only plugin state.
 * Oxygen owns the location of its native tabs.
 */
final class Layouts {
  static final String ID = "VariansMosaic";
  final OxygenExtension host;
  final Board dock;
  final Map<JDialog, Board> screens = new LinkedHashMap<>();
  Path edition;
  int serial = 100000;

  Layouts(OxygenExtension host) {
    this.host = host;
    dock = new Board();
  }

  void collect(List<WitnessPanel> all) {
    all.addAll(dock.cells);
    for (var b : screens.values()) all.addAll(b.cells);
  }

  void edition(Reading reading) {
    if (!reading.edition.equals(edition)) {
      if (edition != null) {
        dock.empty();
        closeScreens();
      }
      edition = reading.edition;
    }
  }

  void closeScreens() {
    for (var dialog : List.copyOf(screens.keySet())) {
      screens.remove(dialog).empty();
      dialog.dispose();
    }
  }

  boolean ready() {
    if (host.reading != null && !host.reading.displayed.isEmpty()) return true;
    JOptionPane.showMessageDialog(null, "Activer le suivi d’une TEI avec témoins.");
    return false;
  }

  void hide(int n) {
    String key = PREFIX + n;
    var slot = host.slots.get(key);
    if (slot != null && !slot.attached()) slot.attach();
    if (host.workspace.isViewShowing(key)) host.workspace.hideView(key);
  }

  void hideIndividual() {
    for (int i = 1; i <= COUNT; i++) hide(i);
    for (var dialog : List.copyOf(host.windows.keySet())) {
      host.windows.remove(dialog).visibility(false);
      dialog.dispose();
    }
  }

  /** Choose the initial panel arrangement from the witnesses in the current reading. */
  void initial() {
    if (!dock.cells.isEmpty() && host.workspace.isViewShowing(ID)) {
      mosaic();
      return;
    }
    if (!screens.isEmpty()) {
      spread();
      return;
    }
    if (host.workspace.isViewShowing(ID)) host.workspace.hideView(ID);
    if (!host.windows.isEmpty()) return;
    int n = Math.min(4, host.reading.displayed.size());
    for (int i = n; i >= 1; i--) host.workspace.showView(PREFIX + i, true);
  }

  List<WitnessPanel> live() {
    var panels = new ArrayList<WitnessPanel>();
    for (var b : screens.values()) panels.addAll(b.cells);
    if (host.workspace != null && host.workspace.isViewShowing(ID)) panels.addAll(dock.cells);
    panels.addAll(host.windows.values());
    for (int i = 1; i <= COUNT; i++) {
      var slot = host.slots.get(PREFIX + i);
      if (slot != null && (!slot.attached() || host.workspace.isViewShowing(PREFIX + i)))
        panels.add(slot.panel);
    }
    return panels;
  }

  final Map<WitnessPanel, String> assigned = new WeakHashMap<>();

  /** Resolve duplicate witness assignments while respecting a deliberate user choice. */
  void reconcile() {
    if (host.reading == null || host.test != null) return;
    var ids = host.reading.displayed;
    var active = live();
    if (active.size() > ids.size()) {
      var excess = new HashSet<>(active.subList(ids.size(), active.size()));
      for (int i = 1; i <= COUNT; i++) if (excess.contains(host.views.get(PREFIX + i))) hide(i);
      for (var dialog : List.copyOf(host.windows.keySet()))
        if (excess.contains(host.windows.get(dialog))) {
          host.windows.remove(dialog).visibility(false);
          dialog.dispose();
        }
      for (var b : screens.values()) b.trim(excess);
      dock.trim(excess);
      active = live();
    }
    var free = new LinkedHashSet<>(ids);
    var pending = new ArrayList<WitnessPanel>();
    // A deliberate selection wins over a stale saved choice in another view.
    active.sort(
        Comparator.comparingInt(
            panel ->
                assigned.containsKey(panel)
                        && !Objects.equals(assigned.get(panel), panel.witness.getSelectedItem())
                    ? 0
                    : 1));
    for (var panel : active) if (!free.remove(panel.witness.getSelectedItem())) pending.add(panel);
    var choices = free.iterator();
    for (var panel : pending) if (choices.hasNext()) panel.witness.setSelectedItem(choices.next());
    for (var panel : active) assigned.put(panel, (String) panel.witness.getSelectedItem());
  }

  void mosaic() {
    hideIndividual();
    closeScreens();
    dock.fill(host.reading.displayed);
    host.workspace.showView(ID, true);
  }

  void individual(int n) {
    if (!ready() || host.test != null) return;
    if (!screens.isEmpty() || host.workspace.isViewShowing(ID)) {
      closeScreens();
      host.workspace.hideView(ID);
    }
    if (host.workspace.isViewShowing(PREFIX + n) || live().size() < host.reading.displayed.size())
      host.workspace.showView(PREFIX + n, true);
    else JOptionPane.showMessageDialog(null, "Tous les témoins synchronisés sont déjà affichés.");
  }

  void menu(JMenu menu) {
    action(
        menu,
        Lang.t("oxygen.add"),
        () -> {
          for (int i = 1; i <= COUNT; i++)
            if (!host.workspace.isViewShowing(PREFIX + i)) {
              individual(i);
              return;
            }
          if (ready() && host.reading.displayed.size() > COUNT) mosaic();
        });
    var views = new JMenu(Lang.t("oxygen.views"));
    for (int i = 1; i <= COUNT; i += 8) {
      var group = new JMenu(i + " – " + (i + 7));
      for (int j = i; j < i + 8; j++) {
        int n = j;
        action(group, Lang.t("oxygen.panel") + " " + n, () -> individual(n));
      }
      views.add(group);
    }
    menu.add(views);
    action(
        menu,
        Lang.t("oxygen.tile"),
        () -> {
          if (ready()) mosaic();
        });
    action(
        menu,
        Lang.t("oxygen.show"),
        () -> {
          if (!ready()) return;
          if (dock.cells.isEmpty()) mosaic();
          else {
            hideIndividual();
            closeScreens();
            host.workspace.showView(ID, true);
          }
        });
    action(
        menu,
        Lang.t("oxygen.screens"),
        () -> {
          if (ready()) spread();
        });
    action(menu, Lang.t("oxygen.close"), this::closeScreens);
    action(menu, Lang.t("oxygen.save"), () -> profile(false));
    action(menu, Lang.t("oxygen.restore"), () -> profile(true));
  }

  static int columns(int mode, int count, int width, int height) {
    if (mode == 1) return Math.max(1, count);
    if (mode == 2) return 1;
    return Math.max(
        1,
        Math.min(
            Math.max(1, width / 385),
            (int) Math.ceil(Math.sqrt((double) count * width / Math.max(1, height)))));
  }

  final class Board extends JPanel {
    static final int MIN = 190;
    final Map<Integer, Integer> widths = new TreeMap<>();
    int cols = 1, rows = 1;

    int width(int col) {
      int available = scroll.getViewport().getExtentSize().width;
      return widths.getOrDefault(col, Math.max(MIN, (available - 4 * (cols - 1)) / cols));
    }

    final JPanel grid =
        new JPanel(null) {
          @Override
          public void doLayout() {
            int height = Math.max(316, (getHeight() - 4 * (rows - 1)) / rows);
            int x = 0;
            for (int i = 0; i < getComponentCount(); i++) {
              int col = i % cols, w = width(col);
              if (col == 0) x = 0;
              getComponent(i).setBounds(x, (i / cols) * (height + 4), w, height);
              x += w + 4;
            }
          }
        };
    final JScrollPane scroll = new JScrollPane(grid);
    final ArrayList<WitnessPanel> cells = new ArrayList<>();
    final JComboBox<String> mode =
        new JComboBox<>(new String[] {Lang.t("oxygen.grid"), Lang.t("workspace.horizontal"), Lang.t("workspace.vertical")});
    final JLabel count = new JLabel("0");

    Board() {
      super(new BorderLayout());
      var bar = new JPanel(new FlowLayout(FlowLayout.LEADING, 3, 2));
      bar.add(mode);
      bar.add(count);
      WitnessPanel.button(
          bar,
          "+",
          "Ajouter un témoin",
          () -> {
            if (ready()) append(null);
          });
      WitnessPanel.button(
          bar,
          Lang.t("oxygen.all"),
          "Recréer les panneaux de tous les témoins",
          () -> {
            if (ready()) fill(host.reading.displayed);
          });
      WitnessPanel.button(
          bar,
          Lang.t("oxygen.auto"),
          "Réinitialiser les largeurs de colonnes",
          () -> {
            widths.clear();
            arrange();
          });
      mode.addActionListener(e -> arrange());
      add(bar, BorderLayout.NORTH);
      add(scroll);
      scroll.getVerticalScrollBar().setUnitIncrement(64);
      scroll.getHorizontalScrollBar().setUnitIncrement(64);
      scroll.getViewport().addChangeListener(e -> visibleCells());
      scroll
          .getViewport()
          .addComponentListener(
              new ComponentAdapter() {
                public void componentResized(ComponentEvent e) {
                  arrange();
                }
              });
      setPreferredSize(new Dimension(810, 540));
    }

    void visibleCells() {
      for (var panel : List.copyOf(cells)) panel.checkVisible();
    }

    void arrange() {
      int n = cells.size();
      count.setText(Integer.toString(n));
      var area = scroll.getViewport().getExtentSize();
      cols =
          Math.min(
              Math.max(1, n),
              mode.getSelectedIndex() == 0
                  ? Math.max(1, area.width / 300)
                  : columns(mode.getSelectedIndex(), n, area.width, area.height));
      rows = Math.max(1, (n + cols - 1) / cols);
      int total = 4 * (cols - 1);
      for (int i = 0; i < cols; i++) total += width(i);
      grid.setPreferredSize(
          new Dimension(Math.max(area.width, total), Math.max(area.height, rows * 320)));
      grid.revalidate();
      grid.repaint();
      SwingUtilities.invokeLater(this::visibleCells);
    }

    void empty() {
      for (var panel : cells) panel.visibility(false);
      grid.removeAll();
      cells.clear();
      arrange();
    }

    void fill(List<String> ids) {
      empty();
      for (String id : ids) addCell(id);
      arrange();
      scroll.getViewport().setViewPosition(new Point());
    }

    void trim(Set<WitnessPanel> excess) {
      boolean changed = false;
      for (int i = cells.size() - 1; i >= 0; i--)
        if (excess.contains(cells.get(i))) {
          cells.remove(i).visibility(false);
          grid.remove(i);
          changed = true;
        }
      if (changed) arrange();
    }

    void append(String id) {
      var remaining = new LinkedHashSet<>(host.reading.displayed);
      for (var other : cells) remaining.remove(other.witness.getSelectedItem());
      for (var other : live()) remaining.remove(other.witness.getSelectedItem());
      if (remaining.isEmpty() || cells.size() >= host.reading.displayed.size()) return;
      if (id == null) id = remaining.iterator().next();
      if (!remaining.contains(id)) return;
      var panel = addCell(id);
      arrange();
      SwingUtilities.invokeLater(
          () ->
              panel.scrollRectToVisible(new Rectangle(0, 0, panel.getWidth(), panel.getHeight())));
    }

    WitnessPanel addCell(String id) {
      var panel = new WitnessPanel(serial++, host::loadCell, host::navigate);
      panel.defer();
      panel.managed = true;
      panel.update(host.reading, host.last);
      if (host.reading.displayed.contains(id)) panel.witness.setSelectedItem(id);
      cells.add(panel);
      var wrapper = new JPanel(new BorderLayout());
      wrapper.add(panel);
      var header = new JPanel(new FlowLayout(FlowLayout.TRAILING, 2, 0));
      WitnessPanel.button(
          header,
          "×",
          "Retirer ce panneau",
          () -> {
            panel.visibility(false);
            grid.remove(wrapper);
            cells.remove(panel);
            arrange();
          });
      var grip = new JLabel("⋮", SwingConstants.CENTER);
      grip.setPreferredSize(new Dimension(12, 10));
      grip.setCursor(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR));
      grip.setToolTipText("Glisser pour régler la colonne · double-clic pour réinitialiser");
      var drag =
          new MouseAdapter() {
            int col, start, base;

            public void mousePressed(MouseEvent e) {
              col = cells.indexOf(panel) % cols;
              start = e.getXOnScreen();
              base = width(col);
            }

            public void mouseDragged(MouseEvent e) {
              widths.put(col, Math.max(MIN, Math.min(4096, base + e.getXOnScreen() - start)));
              arrange();
            }

            public void mouseClicked(MouseEvent e) {
              if (e.getClickCount() == 2) {
                widths.remove(col);
                arrange();
              }
            }
          };
      grip.addMouseListener(drag);
      grip.addMouseMotionListener(drag);
      wrapper.add(grip, BorderLayout.EAST);
      wrapper.add(header, BorderLayout.NORTH);
      grid.add(wrapper);
      return panel;
    }
  }

  static List<List<String>> split(List<String> ids, int screens) {
    if (screens <= 0) throw new IllegalArgumentException();
    var out = new ArrayList<List<String>>();
    for (int i = 0, k = 0; i < screens && k < ids.size(); i++) {
      int n = (ids.size() - k + screens - i - 1) / (screens - i);
      out.add(List.copyOf(ids.subList(k, k + n)));
      k += n;
    }
    return out;
  }

  static List<Rectangle> areas() {
    var out = new ArrayList<Rectangle>();
    for (var device : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
      var config = device.getDefaultConfiguration();
      var a = config.getBounds();
      var in = Toolkit.getDefaultToolkit().getScreenInsets(config);
      out.add(
          new Rectangle(
              a.x + in.left,
              a.y + in.top,
              a.width - in.left - in.right,
              a.height - in.top - in.bottom));
    }
    return out;
  }

  /** Keep restored windows reachable after a monitor has been removed. */
  static Rectangle clamp(Rectangle r, List<Rectangle> areas) {
    var a =
        areas.stream()
            .filter(b -> b.contains(r.getCenterX(), r.getCenterY()))
            .findFirst()
            .orElse(areas.get(0));
    int w = Math.min(a.width, Math.max(350, r.width)),
        h = Math.min(a.height, Math.max(320, r.height));
    return new Rectangle(
        Math.max(a.x, Math.min(r.x, a.x + a.width - w)),
        Math.max(a.y, Math.min(r.y, a.y + a.height - h)),
        w,
        h);
  }

  Board floating(Rectangle bounds) {
    var dialog = new JDialog((Frame) null, "Varians · Mosaïque", false);
    var b = new Board();
    screens.put(dialog, b);
    dialog.setContentPane(b);
    dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
    dialog.addWindowListener(
        new WindowAdapter() {
          public void windowClosed(WindowEvent e) {
            if (screens.remove(dialog) != null) b.empty();
          }
        });
    dialog.setBounds(bounds);
    dialog.setVisible(true);
    return b;
  }

  /** Distribute the active witnesses among available display areas. */
  void spread() {
    var areas = areas();
    var groups = split(host.reading.displayed, areas.size());
    hideIndividual();
    host.workspace.hideView(ID);
    closeScreens();
    for (int i = 0; i < groups.size(); i++) {
      var rect = new Rectangle(areas.get(i));
      rect.grow(-10, -10);
      if (i == 0) {
        rect.width = Math.max(390, rect.width * 2 / 3);
        rect.x += Math.max(0, areas.get(i).width - rect.width - 20);
      }
      floating(clamp(rect, areas)).fill(groups.get(i));
    }
  }

  record Cell(String id, double zoom, boolean follow, boolean automatic) {
    Cell(WitnessPanel panel) {
      this(
          (String) panel.witness.getSelectedItem(),
          panel.picture.savedZoom(),
          panel.follow.isSelected(),
          panel.picture.automatic);
    }

    void apply(WitnessPanel panel) {
      if (panel.reading == null || !panel.reading.displayed.contains(id)) return;
      panel.witness.setSelectedItem(id);
      panel.picture.automatic = automatic;
      panel.picture.factor = zoom;
      panel.modeButtons();
      panel.follow.setSelected(follow);
      panel.picture.center();
      panel.save();
    }
  }

  record Group(int mode, Rectangle bounds, List<Cell> cells) {}

  Group group(Board board, Rectangle bounds) {
    return new Group(
        board.mode.getSelectedIndex(), bounds, board.cells.stream().map(Cell::new).toList());
  }

  void restore(Board board, Group group) {
    board.empty();
    board.mode.setSelectedIndex(group.mode);
    for (Cell cell : group.cells)
      if (host.reading.displayed.contains(cell.id)) cell.apply(board.addCell(cell.id));
    board.arrange();
  }

  static void put(Properties props, String key, Group g) {
    var r = g.bounds;
    props.setProperty(
        key,
        g.mode + " " + r.x + " " + r.y + " " + r.width + " " + r.height + " " + g.cells.size());
    int i = 0;
    for (var c : g.cells) {
      props.setProperty(key + ".lines." + i, Boolean.toString(c.automatic));
      props.setProperty(key + "." + (i++), c.zoom + " " + c.follow + " " + c.id);
    }
  }

  static Group get(Properties props, String key) {
    int[] a =
        Arrays.stream(props.getProperty(key).split(" ")).mapToInt(Integer::parseInt).toArray();
    if (a.length != 6 || a[0] < 0 || a[0] > 2 || a[5] < 0 || a[5] > props.size())
      throw new IllegalArgumentException();
    var cells = new ArrayList<Cell>();
    for (int i = 0; i < a[5]; i++) {
      var v = props.getProperty(key + "." + i).split(" ", 3);
      double zoom = Double.parseDouble(v[0]);
      if (!(zoom >= .25 && zoom <= 32) || !v[1].matches("true|false"))
        throw new IllegalArgumentException();
      boolean auto = Boolean.parseBoolean(props.getProperty(key + ".lines." + i, "true"));
      cells.add(new Cell(v[2], auto ? 1 : zoom, Boolean.parseBoolean(v[1]), auto));
    }
    return new Group(a[0], new Rectangle(a[1], a[2], a[3], a[4]), cells);
  }

  static void saveWidths(Properties props, String key, Board b) {
    b.widths.forEach((col, w) -> props.setProperty(key + ".width." + col, w.toString()));
  }

  static void readWidths(Properties props, String key, Board b) {
    b.widths.clear();
    for (int i = 0; i < b.cells.size(); i++)
      try {
        int w = Integer.parseInt(props.getProperty(key + ".width." + i, "0"));
        if (w >= Board.MIN && w <= 4096) b.widths.put(i, w);
      } catch (NumberFormatException ignored) {
      }
    b.arrange();
  }

  void profile(boolean read) {
    if (host.test != null) return;
    if (!ready()) return;
    try {
      var path =
          Path.of(
              System.getProperty("user.home"),
              ".varians-oxygen",
              UUID.nameUUIDFromBytes(
                      host.reading.edition.toUri().toString().getBytes(StandardCharsets.UTF_8))
                  + ".properties");
      if (read) restoreProfile(path);
      else saveProfile(path);
    } catch (Exception failure) {
      JOptionPane.showMessageDialog(
          null, "Disposition absente ou inaccessible · " + failure.getClass().getSimpleName());
    }
  }

  /**
   * Persist a local snapshot keyed by edition URI. Keep property names compatible with older
   * profiles.
   */
  private void saveProfile(Path path) throws Exception {
    var props = new Properties();
    put(props, "dock", group(dock, new Rectangle()));
    saveWidths(props, "dock", dock);
    props.setProperty("visible", Boolean.toString(host.workspace.isViewShowing(ID)));
    int n = 0;
    for (var entry : screens.entrySet()) {
      saveWidths(props, "screen" + n, entry.getValue());
      put(props, "screen" + n++, group(entry.getValue(), entry.getKey().getBounds()));
    }
    props.setProperty("screens", Integer.toString(n));
    int singles = 0;
    for (var e : host.windows.entrySet())
      if (e.getValue().reading != null)
        put(
            props,
            "single" + singles++,
            new Group(0, e.getKey().getBounds(), List.of(new Cell(e.getValue()))));
    props.setProperty("singles", Integer.toString(singles));
    for (var e : host.views.entrySet())
      if (host.workspace.isViewShowing(e.getKey()) && e.getValue().reading != null)
        put(props, e.getKey(), new Group(0, new Rectangle(), List.of(new Cell(e.getValue()))));
    Files.createDirectories(path.getParent());
    var tmp = Files.createTempFile(path.getParent(), "layout", ".tmp");
    try {
      try (var out = Files.newOutputStream(tmp)) {
        props.store(out, "Varians 0.12");
      }
      Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
    } finally {
      Files.deleteIfExists(tmp);
    }
    JOptionPane.showMessageDialog(null, "Disposition mémorisée pour cette édition.");
    return;
  }

  /** Decode the groups before disposing windows. Clamp saved bounds to today's monitors. */
  private void restoreProfile(Path path) throws Exception {
    var props = new Properties();
    try (var in = Files.newInputStream(path)) {
      props.load(in);
    }
    var main = get(props, "dock");
    var groups = new ArrayList<Group>();
    int n = Integer.parseInt(props.getProperty("screens"));
    if (n < 0 || n > props.size()) throw new IllegalArgumentException();
    for (int i = 0; i < n; i++) groups.add(get(props, "screen" + i));
    var nativeViews = new LinkedHashMap<String, Cell>();
    for (int i = 1; i <= COUNT; i++)
      if (props.containsKey(PREFIX + i))
        nativeViews.put(PREFIX + i, get(props, PREFIX + i).cells.get(0));
    int singles = Integer.parseInt(props.getProperty("singles", "0"));
    if (singles < 0 || singles > props.size()) throw new IllegalArgumentException();
    var singleGroups = new ArrayList<Group>();
    for (int i = 0; i < singles; i++) {
      var g = get(props, "single" + i);
      if (g.cells.size() != 1) throw new IllegalArgumentException();
      singleGroups.add(g);
    }
    var monitors = areas();
    for (var dialog : List.copyOf(host.windows.keySet())) {
      host.windows.remove(dialog).visibility(false);
      dialog.dispose();
    }
    for (var g : singleGroups) {
      var cell = g.cells.get(0);
      if (!host.reading.displayed.contains(cell.id)) continue;
      host.floatingRaw();
      var dialog = new ArrayList<>(host.windows.keySet()).get(host.windows.size() - 1);
      dialog.setBounds(clamp(g.bounds, monitors));
      cell.apply(host.windows.get(dialog));
    }
    closeScreens();
    restore(dock, main);
    readWidths(props, "dock", dock);
    int k = 0;
    for (var g : groups) {
      var b = floating(clamp(g.bounds, monitors));
      restore(b, g);
      readWidths(props, "screen" + k++, b);
    }
    for (int i = 1; i <= COUNT; i++) {
      String key = PREFIX + i;
      if (nativeViews.containsKey(key)) {
        host.workspace.showView(key, true);
        SwingUtilities.invokeLater(
            () -> {
              var panel = host.views.get(key);
              if (panel != null) nativeViews.get(key).apply(panel);
            });
      } else if (host.workspace.isViewShowing(key)) host.workspace.hideView(key);
    }
    if (Boolean.parseBoolean(props.getProperty("visible"))) host.workspace.showView(ID, true);
    else if (host.workspace.isViewShowing(ID)) host.workspace.hideView(ID);
  }
}
