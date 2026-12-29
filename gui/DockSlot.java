// SPDX-License-Identifier: Apache-2.0
package varians;

import java.awt.*;
import java.awt.event.*;
import javax.swing.*;

/** Stable Oxygen view. Only the plugin-owned child moves between Swing containers. */
final class DockSlot extends JPanel {
  static Rectangle place(Rectangle bounds, Insets edge) {
    int w = bounds.width - edge.left - edge.right, h = bounds.height - edge.top - edge.bottom;
    if (w < 360 || h < 380) throw new IllegalArgumentException("Écran trop petit");
    int a = Math.min(w, 560), b = Math.min(h, 700);
    return new Rectangle(
        bounds.x + edge.left + (w - a) / 2, bounds.y + edge.top + (h - b) / 2, a, b);
  }

  static boolean inside(Rectangle area, Rectangle window) {
    return area.contains(window.getCenterX(), window.getCenterY())
        && window.width >= 350
        && window.height >= 350;
  }

  final WitnessPanel panel;
  final JButton toggle = new JButton(Lang.t("oxygen.detach"));
  final int number;
  JDialog dialog;
  JPanel outside;

  DockSlot(WitnessPanel panel, int number) {
    super(new BorderLayout());
    this.panel = panel;
    this.number = number;
    setMinimumSize(new Dimension(180, 160));
    add(toggle, BorderLayout.NORTH);
    add(panel);
    toggle.setToolTipText(Lang.t("workspace.detach.tip"));
    toggle.addActionListener(
        e -> {
          if (outside != null) attach();
          else {
            var configuration = getGraphicsConfiguration();
            if (configuration != null) open(configuration);
          }
        });
  }

  /** Reparent the live component so its witness, zoom and listeners survive the move. */
  void moveOut(JPanel target) {
    if (outside != null || panel.getParent() != this)
      throw new IllegalStateException("Vue indisponible");
    outside = target;
    toggle.setToolTipText(Lang.t("workspace.attach.tip"));
    toggle.setText(Lang.t("workspace.attach")+" "+number);
    var back = new JButton(Lang.t("workspace.attach")+" "+number);
    back.addActionListener(e -> attach());
    target.add(back, BorderLayout.NORTH);
    target.add(panel, BorderLayout.CENTER);
    revalidate();
    repaint();
    target.revalidate();
  }

  void open(GraphicsConfiguration configuration) {
    if (outside != null) throw new IllegalStateException(Lang.t("oxygen.detail.detached"));
    var d = new JDialog((Frame) null, "Varians · " + number, false, configuration);
    dialog = d;
    try {
      var target = new JPanel(new BorderLayout());
      d.setContentPane(target);
      d.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
      d.addWindowListener(
          new WindowAdapter() {
            public void windowClosing(WindowEvent e) {
              if (dialog == d) attach();
            }

            public void windowClosed(WindowEvent e) {
              if (dialog == d) attach();
            }
          });
      moveOut(target);
      d.setBounds(
          DockSlot.place(
              configuration.getBounds(),
              Toolkit.getDefaultToolkit().getScreenInsets(configuration)));
      d.setVisible(true);
    } catch (RuntimeException failure) {
      attach();
      throw failure;
    }
  }

  /**
   * Restore the original component. Clear the dialog reference before disposal because closing it
   * can deliver another window event.
   */
  void attach() {
    var d = dialog;
    dialog = null;
    if (outside != null) {
      outside.remove(panel);
      outside = null;
      add(panel, BorderLayout.CENTER);
      toggle.setToolTipText(Lang.t("workspace.detach.tip"));
      toggle.setText(Lang.t("oxygen.detach"));
      revalidate();
      repaint();
    }
    if (d != null) d.dispose();
  }

  boolean attached() {
    return outside == null && dialog == null && panel.getParent() == this;
  }

  boolean on(GraphicsDevice device) {
    return dialog != null
        && dialog.isShowing()
        && panel.isShowing()
        && panel.getParent() == outside
        && SwingUtilities.getWindowAncestor(panel) == dialog
        && dialog.getGraphicsConfiguration().getDevice() == device
        && DockSlot.inside(device.getDefaultConfiguration().getBounds(), dialog.getBounds());
  }
}
