// SPDX-License-Identifier: Apache-2.0
package varians;

import java.awt.*;
import java.awt.event.*;
import java.nio.file.*;
import java.util.List;
import javax.swing.*;

/** Optional last stage. Never uses the plugin's own floating window. Runs on the EDT. */
final class NativeDrag {
  final NativeRun run;
  final Window main;
  final StringBuilder trace = new StringBuilder("Varians 0.23.0 · glisser\n");
  DockSlot slot;
  Window floating;
  Point home, from, to;
  Robot robot;
  boolean down, manual, back, cancelled;

  /**
   * Only the host tab uses this workflow. The plugin-owned dialog never requires pointer
   * automation.
   */
  enum DragStage {
    FIND_VIEW,
    PRESS_MOUSE,
    MOVE_POINTER,
    WAIT_FOR_DOCK_CHANGE,
    POSITION_WINDOW,
    MEASURE_RENDER,
    COMPLETE,
    WAIT_FOR_IMAGE,
    WAIT_FOR_FOCUS,
    CHANGE_MODE,
    WAIT_FOR_MODE,
    WAIT_FOR_TARGET
  }

  DragStage state = DragStage.FIND_VIEW;
  int wait, index, frame, stable;
  PaintProbe probe;
  int pass, cycle;

  static String mode(int pass) {
    return pass == 0 ? "Author" : "Text";
  }

  static String zone(int cycle) {
    return cycle % 2 == 0 ? "BL0" : "BL3";
  }

  static String sample(int pass, int index, int cycle, double scale, long nanos) {
    return mode(pass) + " " + (index + 1) + " " + (cycle + 1) + " " + scale + " " + nanos + "\n";
  }

  final KeyEventDispatcher escape =
      e -> {
        if (e.getID() == KeyEvent.KEY_PRESSED && e.getKeyCode() == KeyEvent.VK_ESCAPE) {
          cancelled = true;
          release();
        }
        return false;
      };

  NativeDrag(NativeRun run, Window main) {
    this.run = run;
    this.main = main;
  }

  static Point tab(JTabbedPane tabs, Component child, int number) {
    int i = tabs.getSelectedIndex();
    if (i < 0
        || !SwingUtilities.isDescendingFrom(child, tabs.getComponentAt(i))
        || !("Varians · " + number).equals(tabs.getTitleAt(i))
        || tabs.getTabComponentAt(i) != null) return null;
    Rectangle bounds = tabs.getBoundsAt(i);
    if (bounds == null || bounds.width < 60 || bounds.height < 12 || bounds.width <= bounds.height)
      return null;
    Point p = new Point(bounds.x + bounds.width / 3, bounds.y + bounds.height / 2);
    return tabs.indexAtLocation(p.x, p.y) == i
            && tabs.getVisibleRect().contains(p)
            && SwingUtilities.getDeepestComponentAt(tabs, p.x, p.y) == tabs
        ? p
        : null;
  }

  Point handle(Window win) {
    if (!win.isActive() || !slot.isShowing() || SwingUtilities.getWindowAncestor(slot) != win)
      return null;
    for (Container c = slot.getParent(); c != null; c = c.getParent())
      if (c instanceof JTabbedPane t) {
        Point p = tab(t, slot, 1);
        if (p == null) return null;
        SwingUtilities.convertPointToScreen(p, t);
        Point local = new Point(p);
        SwingUtilities.convertPointFromScreen(local, win);
        return SwingUtilities.getDeepestComponentAt(win, local.x, local.y) == t ? p : null;
      }
    return null;
  }

  static Point destination(Rectangle main, List<Rectangle> screens) {
    for (Rectangle bounds : screens) {
      Point p = new Point((int) bounds.getCenterX(), (int) bounds.getCenterY());
      if (!main.intersects(p.x - 70, p.y - 70, 140, 140)) return p;
    }
    return null;
  }

  static Point point(Point a, Point b, int i) {
    return new Point(a.x + (b.x - a.x) * i / 28, a.y + (b.y - a.y) * i / 28);
  }

  static boolean changed(
      boolean back,
      Object main,
      Object floating,
      Object current,
      boolean visible,
      boolean attached) {
    return visible
        && attached
        && current != null
        && (back ? current == main && floating != null && floating != main : current != main);
  }

  void start() {
    KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(escape);
    run.host.workspace.showView(OxygenExtension.PREFIX + 1, true);
  }

  void release() {
    if (down) {
      down = false;
      robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
    }
  }

  void close() {
    release();
    KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(escape);
    if (probe != null) probe.clear();
    if (slot != null) slot.toggle.setEnabled(true);
  }

  /** Release the pointer before asking the operator to finish the gesture. */
  void guide() {
    release();
    manual = true;
    state = DragStage.WAIT_FOR_DOCK_CHANGE;
    wait = 0;
    run.checkpoint(back ? "Rattachement guidé demandé" : "Détachement guidé demandé");
    run.timer.stop();
    JOptionPane.showMessageDialog(
        main,
        back
            ? "Rattachez la vue Varians · 1 par sa barre de titre à la fenêtre principale d’Oxygen.\nLe test vérifie automatiquement le retour. Échap pour arrêter."
            : "Après OK, faites glisser l’onglet Varians · 1 hors de la fenêtre Oxygen et relâchez.\nNe touchez plus la souris pendant les mesures. Échap pour arrêter.");
    if (!run.host.closed) run.timer.start();
  }

  void begin() {
    manual = false;
    frame = 0;
    wait = 0;
    stable = 0;
    try {
      from = handle(back ? floating : main);
      if (!back) home = from;
      to =
          back
              ? home
              : destination(
                  main.getBounds(),
                  java.util.Arrays.stream(run.devices)
                      .map(device -> device.getDefaultConfiguration().getBounds())
                      .toList());
      if (from != null && to != null && (!back || main.getBounds().contains(to))) {
        robot = new Robot();
        robot.mouseMove(from.x, from.y);
        state = DragStage.PRESS_MOUSE;
        return;
      }
    } catch (Exception ignored) {
    }
    guide();
  }

  /**
   * Advance one gesture or one display measurement. This path tests the host tab separately from
   * the plugin dialog.
   */
  void step() throws Exception {
    if (cancelled) throw new IllegalStateException("Arrêt demandé");
    if (++wait > 500) throw new IllegalStateException("Délai du geste");
    if (state == DragStage.FIND_VIEW) {
      slot = run.slot(1);
      if (slot == null
          || !slot.isShowing()
          || slot.panel.reading != run.host.reading
          || run.host.reading == null) return;
      if (main == null || SwingUtilities.getWindowAncestor(slot) != main || !slot.attached())
        throw new IllegalStateException("Ancrer la vue 1 avant le test");
      slot.toggle.setEnabled(false);
      run.prepare(slot);
      slot.panel.picture.zoom(1.25);
      state = DragStage.WAIT_FOR_IMAGE;
      return;
    }
    var win = SwingUtilities.getWindowAncestor(slot);
    if (!slot.attached()) throw new IllegalStateException("Fenêtre Varians exclue");
    if (state == DragStage.WAIT_FOR_IMAGE) {
      if (slot.panel.picture.image != null) begin();
      return;
    }
    if (state == DragStage.PRESS_MOUSE
        || state == DragStage.MOVE_POINTER
        || state == DragStage.WAIT_FOR_DOCK_CHANGE) {
      advanceGesture(win);
      return;
    }
    if (win != floating || !slot.isShowing())
      throw new IllegalStateException("Fenêtre déplacée ou fermée");
    if (state == DragStage.WAIT_FOR_FOCUS) {
      if (wait >= 4) begin();
      return;
    }
    if (state == DragStage.CHANGE_MODE) {
      state = DragStage.WAIT_FOR_MODE;
      wait = 0;
      if (!mode(pass).equals(run.editor.getCurrentPageID())) run.editor.changePage(mode(pass));
      return;
    }
    run.host.poll();
    var reading = run.host.reading;
    if (state == DragStage.WAIT_FOR_MODE) {
      if (reading == null
          || reading.author != (pass == 0)
          || !mode(pass).equals(run.editor.getCurrentPageID())
          || slot.panel.reading != reading
          || !run.file.equals(reading.file)) return;
      if (!"B".equals(slot.panel.witness.getSelectedItem())
          || !slot.panel.follow.isSelected()
          || slot.panel.picture.factor != 1.25)
        throw new IllegalStateException("État perdu au changement de mode");
      run.host.navigate(NativeRun.mark(reading, "BL3"));
      state = DragStage.WAIT_FOR_TARGET;
      wait = 0;
      return;
    }
    if (reading == null
        || reading.author != (pass == 0)
        || !mode(pass).equals(run.editor.getCurrentPageID())
        || !run.file.equals(reading.file)
        || slot.panel.reading != reading)
      throw new IllegalStateException("Mode ou fichier modifié");
    if (state == DragStage.WAIT_FOR_TARGET) {
      if (!slot.panel.url.endsWith("B2.png")
          || slot.panel.picture.image == null
          || run.host.page.getCaretOffset() != reading.toEditor(NativeRun.mark(reading, "BL3")))
        return;
      state = DragStage.POSITION_WINDOW;
      wait = 0;
      return;
    }
    var configuration = run.devices[index].getDefaultConfiguration();
    if (state == DragStage.POSITION_WINDOW) {
      floating.setBounds(
          NativeRun.place(
              configuration.getBounds(),
              Toolkit.getDefaultToolkit().getScreenInsets(configuration)));
      state = DragStage.MEASURE_RENDER;
      wait = 0;
      return;
    }
    if (wait > 120) throw new IllegalStateException("Délai écran " + (index + 1));
    if (wait < 3
        || floating.getGraphicsConfiguration().getDevice() != run.devices[index]
        || !NativeRun.inside(configuration.getBounds(), floating.getBounds())) return;
    if (probe == null) {
      int position = NativeRun.mark(reading, zone(cycle));
      probe = new PaintProbe(List.of(slot.panel), position);
      probe.arm();
      run.host.navigate(position);
      return;
    }
    if (!probe.complete() || run.host.page.getCaretOffset() != reading.toEditor(probe.target))
      return;
    if (!slot.panel.url.endsWith(cycle % 2 == 0 ? "B1.png" : "B2.png"))
      throw new IllegalStateException("Folio incorrect");
    trace.append(
        sample(
            pass, index, cycle, configuration.getDefaultTransform().getScaleX(), probe.times[0]));
    probe.clear();
    probe = null;
    wait = 0;
    if (++cycle < NativeRun.ROUNDS) return;
    run.checkpoint("Vue Oxygen " + mode(pass) + " · écran " + (index + 1));
    cycle = 0;
    if (++index < run.devices.length) {
      state = DragStage.POSITION_WINDOW;
      return;
    }
    if (++pass < 2) {
      index = 0;
      state = DragStage.CHANGE_MODE;
      return;
    }
    back = true;
    floating.toFront();
    floating.requestFocus();
    state = DragStage.WAIT_FOR_FOCUS;
    wait = 0;
  }

  void save(String status) throws Exception {
    Files.writeString(
        run.file.resolveSibling("Geste-Oxygen-0.23.0-" + Probe.id(run.file.getParent()) + ".txt"),
        trace.toString() + status + "\n",
        StandardOpenOption.CREATE_NEW);
  }

  /**
   * A resize or reparent event can arrive before the floating window settles. Require consecutive
   * stable observations before accepting either a guided or a robot drag.
   */
  private void advanceGesture(Window win) throws Exception {
    if (state == DragStage.PRESS_MOUSE) {
      if (!from.equals(handle(back ? floating : main))
          || MouseInfo.getPointerInfo().getLocation().distance(from) > 2) {
        guide();
        return;
      }
      robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
      down = true;
      state = DragStage.MOVE_POINTER;
      run.timer.setDelay(25);
      return;
    }
    if (state == DragStage.MOVE_POINTER) {
      Point p = point(from, to, ++frame);
      robot.mouseMove(p.x, p.y);
      if (frame == 28) {
        release();
        state = DragStage.WAIT_FOR_DOCK_CHANGE;
        wait = 0;
        run.timer.setDelay(180);
      }
      return;
    }
    if (state == DragStage.WAIT_FOR_DOCK_CHANGE) {
      if (!changed(back, main, floating, win, slot.isShowing(), slot.attached())) {
        stable = 0;
        if (!manual && wait > 16) guide();
        return;
      }
      if (!back && floating != win) {
        floating = win;
        stable = 0;
      }
      if (++stable < 4) return;
      var panel = slot.panel;
      if (!panel.follow.isSelected()
          || !"B".equals(panel.witness.getSelectedItem())
          || panel.picture.factor != 1.25) throw new IllegalStateException("État perdu");
      trace.append(back ? "retour " : "sortie ").append(manual ? "guidé" : "robot").append('\n');
      if (back) {
        state = DragStage.COMPLETE;
        return;
      }
      state = DragStage.CHANGE_MODE;
      wait = 0;
      return;
    }
  }
}
