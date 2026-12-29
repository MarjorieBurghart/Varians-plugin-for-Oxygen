// SPDX-License-Identifier: Apache-2.0
package varians;

import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import java.util.function.*;
import javax.swing.*;

/**
 * Shows one witness at a time. Converts a reading frame into image requests, overlay rectangles and
 * navigation controls. A board can reuse this component for a single cell.
 */
final class WitnessPanel extends JPanel {
  final JComboBox<String> witness = new JComboBox<>();
  final JCheckBox follow = new JCheckBox(Lang.t("oxygen.follow"), true);
  final JLabel status = new JLabel(Lang.t("oxygen.open"));
  final Picture picture = new Picture();
  final JToggleButton lines = new JToggleButton(Lang.t("oxygen.lines"), true), page = new JToggleButton(Lang.t("oxygen.page"));

  void modeButtons() {
    lines.setSelected(picture.automatic);
    page.setSelected(!picture.automatic);
  }

  final int slot;
  int serial;
  String url = "";
  Reading reading;
  Reading.Frame shown;
  int position = -1, latest = -1;
  final JButton back = new JButton("‹"), nextStop = new JButton("›");
  final JLabel counter = new JLabel("—", SwingConstants.CENTER);
  List<Integer> route = List.of();

  boolean inGap() {
    return reading != null
        && witness.getSelectedItem() != null
        && reading.sync.gap((String) witness.getSelectedItem(), position) != null;
  }

  void showRoute() {
    int index = Collections.binarySearch(route, position);
    if (index < 0) index = -index - 2;
    counter.setText((index + 1) + " / " + route.size());
    back.setEnabled(index > 0 || index == 0 && inGap());
    nextStop.setEnabled(index + 1 < route.size());
    counter.setToolTipText(index < 0 ? null : reading.describe(route.get(index)));
  }

  void jump(int pos) {
    position = pos;
    refresh();
    navigate.accept(pos);
  }

  void moveBy(int step) {
    int index = Collections.binarySearch(route, position);
    if (index < 0) index = -index - 2;
    int target = index + ((step < 0 && inGap()) ? 0 : step);
    if (target >= 0 && target < route.size()) jump(route.get(target));
  }

  record Choice(int pos, String description) {
    public String toString() {
      return description;
    }
  }

  void bind(JButton button, String text, int step, int key) {
    button.setToolTipText(text);
    button.getAccessibleContext().setAccessibleName(text);
    button.addActionListener(e -> moveBy(step));
    getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
        .put(KeyStroke.getKeyStroke(key, InputEvent.ALT_DOWN_MASK), text);
    getActionMap()
        .put(
            text,
            new AbstractAction() {
              public void actionPerformed(ActionEvent e) {
                moveBy(step);
              }
            });
  }

  boolean filling;
  DisplayPrefs prefs;
  int pageIndex;
  List<String> options = List.of();
  final JButton review = new JButton();

  record Hint(String label, int position, String url) {
    public String toString() {
      return label;
    }
  }

  List<Hint> hints = List.of();

  /** Offer an editor destination when several passages share the clicked area. */
  void choose(Hint h) {
    String id = (String) witness.getSelectedItem();
    position = h.position();
    options = reading.urls(id, position);
    pageIndex = Math.max(0, options.indexOf(h.url()));
    refresh();
    navigate.accept(position);
  }

  void listHints(String id) {
    route = reading.routes.getOrDefault(id, List.of());
    var items = new ArrayList<Hint>();
    for (var e : reading.sync.alerts.all().entrySet()) {
      var line = e.getKey();
      if (!id.equals(line.witness())) continue;
      var positions = reading.sync.positions(id, line.key());
      if (!positions.isEmpty())
        items.add(new Hint(e.getValue() + " · " + line.key(), positions.get(0), line.image()));
    }
    hints = List.copyOf(items);
    review.setText(Lang.t("oxygen.review") + " (" + hints.size() + ")");
    review.setVisible(!hints.isEmpty());
  }

  final JButton retry = new JButton(Lang.t("oxygen.retry"));
  final JButton alternate = new JButton();

  void save() {
    if (!filling && prefs != null)
      prefs.save(
          (String) witness.getSelectedItem(),
          follow.isSelected(),
          picture.savedZoom(),
          picture.automatic);
  }

  void defaults() {
    if (reading == null) return;
    if (!reading.displayed.isEmpty()) witness.setSelectedIndex(slot % reading.displayed.size());
    follow.setSelected(true);
    picture.focusLines();
    save();
    refresh();
  }

  interface Loader {
    void load(String url, BiConsumer<BufferedImage, String> reply);
  }

  final Loader loader;
  final IntConsumer navigate;

  WitnessPanel(int slot, Loader loader, IntConsumer navigate) {
    super(new BorderLayout());
    this.slot = slot;
    this.loader = loader;
    this.navigate = navigate;
    setMinimumSize(new Dimension(180, 140));
    var tools =
        new JPanel(new FlowLayout(FlowLayout.LEADING, 3, 2)) {
          @Override
          public Dimension getPreferredSize() {
            int width = WitnessPanel.this.getWidth();
            if (width <= 0) return super.getPreferredSize();
            int x = 3, h = 0, y = 2;
            for (Component c : getComponents())
              if (c.isVisible()) {
                var size = c.getPreferredSize();
                if (x > 3 && x + size.width + 3 > width) {
                  y += h + 2;
                  x = 3;
                  h = 0;
                }
                h = Math.max(h, size.height);
                x += size.width + 3;
              }
            return new Dimension(width, y + h + 2);
          }
        };
    addComponentListener(
        new ComponentAdapter() {
          public void componentResized(ComponentEvent e) {
            tools.revalidate();
            revalidate();
          }
        });
    witness.setRenderer(
        new DefaultListCellRenderer() {
          public Component getListCellRendererComponent(
              JList<?> list, Object value, int index, boolean selected, boolean focus) {
            return super.getListCellRendererComponent(
                list, "".equals(value) ? Lang.t("oxygen.noId") : value, index, selected, focus);
          }
        });
    witness.setPrototypeDisplayValue(Lang.t("diagnostics.column.witness"));
    witness.getAccessibleContext().setAccessibleName(Lang.t("diagnostics.column.witness"));
    tools.add(witness);
    tools.add(follow);
    button(tools, "−", Lang.t("oxygen.minus"), () -> picture.zoom(.8));
    button(tools, "+", Lang.t("oxygen.plus"), () -> picture.zoom(1.25));
    picture.automatic = true;
    var modes = new ButtonGroup();
    modes.add(lines);
    modes.add(page);
    lines.setToolTipText(Lang.t("oxygen.fitTip"));
    page.setToolTipText(Lang.t("oxygen.pageTip"));
    lines.addActionListener(e -> picture.focusLines());
    page.addActionListener(e -> picture.fit());
    tools.add(lines);
    tools.add(page);
    status.setBorder(BorderFactory.createEmptyBorder(5, 8, 6, 6));
    alternate.setVisible(false);
    alternate.setToolTipText(Lang.t("oxygen.alternate"));
    alternate.addActionListener(
        e -> {
          pageIndex++;
          refresh();
        });
    alternate.getAccessibleContext().setAccessibleName(Lang.t("oxygen.alternate"));
    var footer = new JPanel(new BorderLayout());
    review.setVisible(false);
    review.setToolTipText(Lang.t("oxygen.reviewTip"));
    review.addActionListener(
        e -> {
          if (hints.isEmpty()) return;
          var selected =
              (Hint)
                  JOptionPane.showInputDialog(
                      this,
                      Lang.t("oxygen.inspect"),
                      "Varians",
                      JOptionPane.PLAIN_MESSAGE,
                      null,
                      hints.toArray(),
                      hints.get(0));
          if (selected != null) choose(selected);
        });
    retry.setVisible(false);
    retry.addActionListener(
        e -> {
          url = "";
          shown = null;
          refresh();
        });
    var actions = new JPanel(new FlowLayout(FlowLayout.LEADING, 1, 0));
    actions.add(review);
    actions.add(retry);
    footer.add(actions, BorderLayout.WEST);
    footer.add(status);
    footer.add(alternate, BorderLayout.EAST);
    var bar = new JPanel(new BorderLayout());
    bind(back, Lang.t("common.previous")+" (Alt + ↑)", -1, KeyEvent.VK_UP);
    bind(nextStop, Lang.t("common.next")+" (Alt + ↓)", 1, KeyEvent.VK_DOWN);
    bar.add(back, BorderLayout.WEST);
    bar.add(counter);
    bar.add(nextStop, BorderLayout.EAST);
    var header = new JPanel(new BorderLayout());
    header.add(tools, BorderLayout.NORTH);
    header.add(bar);
    showRoute();
    add(header, BorderLayout.NORTH);
    add(picture);
    add(footer, BorderLayout.SOUTH);
    picture.onChange =
        () -> {
          modeButtons();
          save();
        };
    setPreferredSize(new Dimension(380, 490));
    witness.addActionListener(
        e -> {
          if (!filling && reading != null && witness.getSelectedItem() != null) {
            shown = null;
            pageIndex = 0;
            listHints((String) witness.getSelectedItem());
            refresh();
            save();
          }
        });
    follow.addActionListener(
        e -> {
          if (follow.isSelected()) {
            position = latest;
            refresh();
          }
          save();
        });
    shortcut(KeyEvent.VK_L,lines);
    shortcut(KeyEvent.VK_P,page);
    shortcut(KeyEvent.VK_F,follow);
    shortcut(KeyEvent.VK_N,alternate);
    shortcut(KeyEvent.VK_R,retry);
    shortcut(KeyEvent.VK_V,review);
    picture.hit =
        points -> {
          if (points.size() == 1) jump(points.get(0));
          else if (!points.isEmpty()) {
            var entries =
                points.stream().map(pos -> new Choice(pos, reading.describe(pos))).toArray();
            var p =
                (Choice)
                    JOptionPane.showInputDialog(
                        this,
                        Lang.t("oxygen.msg.passage"),
                        Lang.t("diagnostics.column.witness"),
                        JOptionPane.QUESTION_MESSAGE,
                        null,
                        entries,
                        entries[0]);
            if (p != null) jump(p.pos());
          }
        };
  }

  // Scope shortcuts to this witness. Never consume a key in the XML editor.
  void shortcut(int key, AbstractButton button) {
    var stroke = KeyStroke.getKeyStroke(key, InputEvent.ALT_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK);
    String id = "varians.panel." + key;
    var action = new AbstractAction() {
      @Override public boolean isEnabled() {
        return button.isEnabled() && button.isShowing() && !witness.isPopupVisible();
      }
      @Override public void actionPerformed(ActionEvent event) {
        if (isEnabled()) button.doClick(0);
      }
    };
    getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(stroke,id);
    getActionMap().put(id,action);
    String label = button.getToolTipText();
    if (label == null) label = button.getText();
    String description = label + " (Alt + Shift + " + KeyEvent.getKeyText(key) + ")";
    button.setToolTipText(description);
    button.getAccessibleContext().setAccessibleDescription(description);
  }

  static void button(JPanel host, String label, String desc, Runnable action) {
    var b = new JButton(label);
    b.setToolTipText(desc);
    b.getAccessibleContext().setAccessibleName(desc);
    b.addActionListener(e -> action.run());
    host.add(b);
  }

  void clear(String message) {
    serial++;
    retry.setVisible(false);
    alternate.setVisible(false);
    shown = null;
    url = "";
    picture.showImage(null);
    picture.hits = List.of();
    picture.regions = List.of();
    picture.alerts = Set.of();
    status.setText(message);
    status.setToolTipText(message);
  }

  DisplayPrefs.State pendingState;

  void update(Reading next, int pos) {
    if (managed && next == null && reading != null)
      pendingState =
          new DisplayPrefs.State(
              (String) witness.getSelectedItem(),
              follow.isSelected(),
              picture.savedZoom(),
              picture.automatic);
    latest = pos;
    if (follow.isSelected()
        || reading == null
        || next == null
        || !reading.edition.equals(next.edition)
        || !reading.file.equals(next.file)) position = pos;
    else if (next != reading && position >= 0) {
      if (next.predecessor.get() == reading && next.delta != null) {
        int moved = next.delta.move(position);
        position =
            Math.min(
                moved,
                next.delta.move(next.delta.boundary()) < position
                        && position < next.delta.boundary()
                    ? next.delta.move(next.delta.boundary())
                    : moved);
      } else if (!reading.assembledText.equals(next.assembledText)) position = -1;
    }
    if (next != reading) {
      route = List.of();
      save();
      var old = witness.getSelectedItem();
      boolean same = reading != null && next != null && reading.file.equals(next.file);
      reading = next;
      filling = true;
      witness.removeAllItems();
      clear(Lang.t("oxygen.noWitness"));
      prefs = managed || next == null ? null : new DisplayPrefs(next.edition, slot);
      if (next != null && !next.displayed.isEmpty()) {
        var state =
            managed
                ? (pendingState == null
                    ? new DisplayPrefs.State(null, true, 1, true)
                    : pendingState)
                : prefs.read();
        pendingState = null;
        if (!same) {
          follow.setSelected(state.follow());
          picture.automatic = state.automatic();
          picture.factor = state.zoom();
          modeButtons();
          old = state.witness();
        }
        for (String id : next.displayed) witness.addItem(id);
        witness.setSelectedIndex(
            old != null && next.displayed.contains(old)
                ? next.displayed.indexOf(old)
                : slot % next.displayed.size());
      }
      review.setVisible(false);
      if (witness.getSelectedItem() != null) listHints((String) witness.getSelectedItem());
      filling = false;
      refresh();
    } else if (follow.isSelected()) refresh();
  }

  boolean managed, awake = true;

  void visibility(boolean visible) {
    if (visible == awake) return;
    awake = visible;
    if (visible) refresh();
    else {
      serial++;
      url = "";
      shown = null;
      picture.showImage(null);
      picture.hits = List.of();
    }
  }

  void defer() {
    visibility(false);
    addComponentListener(
        new ComponentAdapter() {
          public void componentResized(ComponentEvent e) {
            checkVisible();
          }
        });
    addHierarchyListener(
        e -> {
          if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0) checkVisible();
        });
  }

  void checkVisible() {
    visibility(isShowing() && !getVisibleRect().isEmpty());
  }

  /** Reconcile image selection and highlights with the current reading. */
  void refresh() {
    if (!awake) return;
    showRoute();
    var id = (String) witness.getSelectedItem();
    if (id == null || reading == null) return;
    if (position < 0) {
      clear(Lang.t("oxygen.wait"));
      return;
    }
    var choices = reading.urls(id, position);
    if (!choices.equals(options)) {
      options = choices;
      pageIndex = 0;
    }
    if (!choices.isEmpty()) pageIndex = Math.floorMod(pageIndex, choices.size());
    alternate.setVisible(choices.size() > 1);
    alternate.setText((pageIndex + 1) + "/" + choices.size() + " ›");
    var frame = reading.frame(id, position, pageIndex);
    if (frame.equals(shown) && !url.isEmpty()) return;
    shown = frame;
    if (frame.url().isEmpty()) {
      clear(frame.caption() + (frame.gap() || reading.absentHere.contains(id) ? "" : " · " + Lang.t("oxygen.msg.noImageHere")));
      return;
    }
    picture.regions = frame.regions();
    if (picture.automatic) picture.factor = 1;
    picture.hits = reading.hits.getOrDefault(id, Map.of()).getOrDefault(frame.url(), List.of());
    var warnings = new LinkedHashMap<String, String>();
    for (var r : frame.regions()) {
      var reason = reading.sync.alerts.all().get(new Sync.Line(id, r.key(), r.box(), frame.url()));
      if (reason != null) warnings.put(r.key(), reason);
    }
    picture.alerts = warnings.keySet();
    var reason = String.join(", ", new LinkedHashSet<>(warnings.values()));
    status.setText((reason.isEmpty() ? "" : reason + " · ") + frame.caption());
    status.setToolTipText(status.getText() + " · " + frame.url());
    if (frame.url().equals(url)) {
      if (retry.isVisible()) status.setText(Lang.t("manuscript.image_failed").replace("{detail}", ""));
      picture.center();
      return;
    }
    retry.setVisible(false);
    int request = ++serial;
    url = frame.url();
    picture.showImage(null);
    loader.load(
        url,
        (decodedImage, error) -> {
          if (serial != request) return;
          if (decodedImage == null) {
            retry.setVisible(true);
            status.setText(Lang.t("manuscript.image_failed").replace("{detail}", " · "+error));
            return;
          }
          picture.showImage(decodedImage);
        });
  }

  /**
   * Maps source coordinates to pixels and then to Swing component units. Mouse hit testing must use
   * the same transform as painting.
   */
  static final class Picture extends JComponent {
    BufferedImage image;
    Set<String> alerts = Set.of();
    List<Reading.Region> regions = List.of(), hits = List.of();
    Consumer<List<Integer>> hit = p -> {};
    Runnable onChange = () -> {};
    double factor = 1, dx, dy;
    boolean automatic;
    static final double PAD = 4;
    Rectangle2D.Double bounds;
    List<Reading.Region> cachedRegions;
    BufferedImage cachedImage;

    double savedZoom() {
      return automatic ? 1 : factor;
    }

    Point last;
    boolean dragged;

    Picture() {
      setPreferredSize(new Dimension(360, 440));
      var mouse =
          new MouseAdapter() {
            public void mousePressed(MouseEvent e) {
              last = e.getPoint();
              dragged = false;
            }

            public void mouseDragged(MouseEvent e) {
              if (last == null) return;
              dragged = true;
              dx += e.getX() - last.x;
              dy += e.getY() - last.y;
              last = e.getPoint();
              repaint();
            }

            public void mouseClicked(MouseEvent e) {
              if (dragged || image == null) return;
              if (e.getClickCount() > 1) {
                fit();
                return;
              }
              double min = Double.MAX_VALUE;
              var found = new LinkedHashSet<Integer>();
              for (var r : hits) {
                var box = rectangle(r);
                if (!box.contains(e.getPoint())) continue;
                double area = box.width * box.height;
                if (area < min) {
                  found.clear();
                  min = area;
                }
                if (area == min) found.add(r.position());
              }
              hit.accept(List.copyOf(found));
            }

            public void mouseWheelMoved(MouseWheelEvent e) {
              double old = factor;
              zoom(Math.pow(1.12, -e.getPreciseWheelRotation()));
              dx += (e.getX() - getWidth() / 2.) * (1 - factor / old);
              dy += (e.getY() - getHeight() / 2.) * (1 - factor / old);
            }
          };
      addMouseListener(mouse);
      addMouseMotionListener(mouse);
      addMouseWheelListener(mouse);
      addComponentListener(
          new ComponentAdapter() {
            public void componentResized(ComponentEvent e) {
              center();
            }
          });
    }

    void showImage(BufferedImage decodedImage) {
      image = decodedImage;
      cachedImage = null;
      cachedRegions = null;
      bounds = null;
      center();
    }

    /** Reset the manual transform and show the whole page. */
    void fit() {
      automatic = false;
      factor = 1;
      dx = dy = 0;
      repaint();
      onChange.run();
    }

    /** Restore automatic line framing after manual exploration. */
    void focusLines() {
      automatic = true;
      factor = 1;
      center();
      onChange.run();
    }

    /** Convert a source rectangle to image pixels, accounting for an offset grid origin. */
    Rectangle2D.Double pixels(Reading.Region r) {
      var sourceBox = r.box();
      var grid = r.scale();
      double sx = grid==null?1.0/Resources.strideOf(image):1, sy = sx, x = sourceBox.x(), y = sourceBox.y();
      if (grid != null) {
        sx = image.getWidth() / grid.width();
        sy = image.getHeight() / grid.height();
        x -= grid.x();
        y -= grid.y();
      }
      return new Rectangle2D.Double(
          x * sx, y * sy, sourceBox.width() * sx, sourceBox.height() * sy);
    }

    // Each region may have a different coordinate system. Union only in decoded image pixels.
    /**
     * Union rectangles only after projecting each region into the decoded image. Distinct layouts
     * can describe the same photograph at different resolutions.
     */
    Rectangle2D.Double selection() {
      if (!automatic || image == null || regions.isEmpty()) return null;
      if (cachedImage == image && cachedRegions == regions) return bounds;
      cachedImage = image;
      cachedRegions = regions;
      bounds = null;
      for (var region : regions) {
        var b = pixels(region);
        if (b.isEmpty() || !Double.isFinite(b.x + b.y + b.width + b.height)) continue;
        if (bounds == null) bounds = b;
        else bounds.add(b);
      }
      return bounds;
    }

    /**
     * Choose the smaller of the horizontal and vertical fit ratios so no selected line is cropped.
     * Apply manual magnification afterwards.
     */
    double scale() {
      var b = selection();
      if (b != null)
        return factor
            * Math.min(
                Math.max(1, getWidth() - 2 * PAD) / b.width,
                Math.max(1, getHeight() - 2 * PAD) / b.height);
      return factor
          * Math.min(
              (double) getWidth() / image.getWidth(), (double) getHeight() / image.getHeight());
    }

    double left() {
      var b = selection();
      return getWidth() / 2. - scale() * (b == null ? image.getWidth() / 2. : b.getCenterX()) + dx;
    }

    double top() {
      var b = selection();
      return getHeight() / 2.
          - scale() * (b == null ? image.getHeight() / 2. : b.getCenterY())
          + dy;
    }

    Rectangle2D.Double rectangle(Reading.Region r) {
      var b = pixels(r);
      double k = scale();
      return new Rectangle2D.Double(left() + b.x * k, top() + b.y * k, b.width * k, b.height * k);
    }

    boolean framed() {
      if (!automatic || image == null || regions.isEmpty() || getWidth() <= 8 || getHeight() <= 8)
        return false;
      Rectangle2D.Double union = null;
      for (var r : regions) {
        var box = rectangle(r);
        if (union == null) union = box;
        else union.add(box);
      }
      return union.getMinX() >= PAD - .01
          && union.getMinY() >= PAD - .01
          && union.getMaxX() <= getWidth() - PAD + .01
          && union.getMaxY() <= getHeight() - PAD + .01
          && (Math.abs(union.width + 2 * PAD - getWidth()) < .01
              || Math.abs(union.height + 2 * PAD - getHeight()) < .01);
    }

    void zoom(double by) {
      double old = factor;
      factor = Math.max(.25, Math.min(32, factor * by));
      dx *= factor / old;
      dy *= factor / old;
      repaint();
      onChange.run();
    }

    void center() {
      dx = dy = 0;
      if (automatic) factor = 1;
      if (!automatic && image != null && !regions.isEmpty()) {
        var b = rectangle(regions.get(regions.size() / 2));
        if (scale() * image.getWidth() > getWidth()) dx = getWidth() / 2. - b.getCenterX();
        if (scale() * image.getHeight() > getHeight()) dy = getHeight() / 2. - b.getCenterY();
      }
      repaint();
    }

    Runnable afterPaint;

    protected void paintComponent(Graphics raw) {
      Graphics2D graphics = (Graphics2D) raw.create();
      try {
        graphics.setColor(new Color(36, 43, 48));
        graphics.fillRect(0, 0, getWidth(), getHeight());
        if (image == null) return;
        graphics.setRenderingHint(
            RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.drawImage(image, new AffineTransform(scale(), 0, 0, scale(), left(), top()), null);
        for (var r : regions) {
          var rect = rectangle(r);
          boolean flag = alerts.contains(r.key());
          graphics.setColor(flag ? new Color(210, 30, 110, 85) : new Color(255, 191, 35, 72));
          graphics.fill(rect);
          graphics.setColor(flag ? new Color(148, 0, 66) : new Color(187, 79, 10));
          graphics.draw(rect);
        }
        if (afterPaint != null) afterPaint.run();
      } finally {
        graphics.dispose();
      }
    }
  }
}
