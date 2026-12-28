// SPDX-License-Identifier: Apache-2.0
package varians;

import java.awt.*;
import java.awt.event.WindowEvent;
import java.awt.geom.Rectangle2D;
import javax.swing.*;

/** Measurements after Swing has painted, independent of Picture.framed(). */
final class AutoCheck {
  final StringBuilder trace = new StringBuilder();
  WitnessPanel panel;
  String kind;
  int target, baseWidth;
  boolean painted;
  int width, height;
  String result;
  Rectangle original;

  static String route(int index) {
    return switch (index % 3) {
      case 0 -> "bouton";
      case 1 -> "vue";
      default -> "fermeture";
    };
  }

  static void back(DockSlot s, int index) {
    switch (route(index)) {
      case "bouton" ->
          ((JButton) ((BorderLayout) s.outside.getLayout()).getLayoutComponent(BorderLayout.NORTH))
              .doClick(0);
      case "vue" -> s.toggle.doClick(0);
      default -> s.dialog.dispatchEvent(new WindowEvent(s.dialog, WindowEvent.WINDOW_CLOSING));
    }
  }

  static boolean returned(DockSlot slot, WitnessPanel p) {
    return slot.attached()
        && slot.panel == p
        && p.getParent() == slot
        && "B".equals(p.witness.getSelectedItem())
        && p.follow.isSelected();
  }

  /** Independently verify centering and fit from the rendered line bounds. */
  static boolean fits(WitnessPanel.Picture pic) {
    if (!pic.automatic
        || pic.image == null
        || pic.regions.isEmpty()
        || pic.getWidth() <= 8
        || pic.getHeight() <= 8) return false;
    Rectangle2D rectangle = null;
    for (var region : pic.regions) {
      var box = pic.rectangle(region);
      if (box.isEmpty()) return false;
      rectangle = rectangle == null ? box : rectangle.createUnion(box);
    }
    double x = pic.getWidth() / 2., y = pic.getHeight() / 2.;
    return Math.abs(x - rectangle.getCenterX()) < .05
        && Math.abs(y - rectangle.getCenterY()) < .05
        && Math.abs(Math.min(rectangle.getMinX(), rectangle.getMinY()) - 4) < .05;
  }

  static boolean page(WitnessPanel.Picture p) {
    if (p.image == null || p.automatic) return false;
    double x = p.left(), y = p.top();
    return Math.abs(p.dx) < .05
        && Math.abs(p.dy) < .05
        && x >= -.05
        && y >= -.05
        && Math.min(x, y) < .05;
  }

  /** Wait for the requested selection to be painted before recording its dimensions. */
  void arm(WitnessPanel p, String name, int position) {
    clear();
    panel = p;
    kind = name;
    target = position;
    painted = false;
    result = null;
    var pic = p.picture;
    pic.afterPaint =
        () -> {
          if (pic.image == null
              || pic.regions.stream().noneMatch(region -> region.position() == position)) return;
          int w = pic.getWidth(), h = pic.getHeight();
          if (w <= 8 || h <= 8) return;
          boolean ok =
              switch (name) {
                case "Page" -> p.page.isSelected() && page(pic) && pic.factor == 1;
                case "Manuel" ->
                    p.lines.isSelected() && pic.automatic && pic.factor > 1 && !fits(pic);
                default -> p.lines.isSelected() && fits(pic);
              };
          painted = ok;
          width = w;
          height = h;
          result = ok ? name + " " + w + " " + h : null;
        };
    pic.repaint();
  }

  boolean ready() {
    return painted
        && panel != null
        && panel.picture.getWidth() == width
        && panel.picture.getHeight() == height;
  }

  void clear() {
    if (panel != null) {
      panel.picture.afterPaint = null;
      panel = null;
    }
  }

  void note(String mode, int screen) {
    trace.append(mode).append(' ').append(screen + 1).append(' ').append(result).append('\n');
    clear();
  }

  String decorate(String data) {
    return "{\"controls\":" + RunBundle.quote(trace.toString()) + "," + data.substring(1);
  }
}
