// SPDX-License-Identifier: Apache-2.0
package varians;

import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.net.URI;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import javax.swing.*;

public class Visual {
  static void layout(java.awt.Container c) {
    c.doLayout();
    for (var child : c.getComponents())
      if (child instanceof java.awt.Container nested) layout(nested);
  }

  static void render() throws Exception {
    var file = Path.of("demonstration/Deux-temoins.xml").toRealPath();
    String xml = Files.readString(file);
    var reading = new Reading(file, null, xml, null);
    var marks = Reading.anchors(xml);
    var nodes = new ArrayList<Reading.Anchor>();
    for (var m : marks)
      nodes.add(new Reading.Anchor(m.tag(), nodes.size() * 4 + 2, nodes.size() * 4 + 4));
    var author = new Reading(file, null, xml, nodes);
    int[] clicked = {-1};
    var panels = new WitnessPanel[2];
    var canvas = new BufferedImage(1120, 720, BufferedImage.TYPE_INT_RGB);
    var graphics = canvas.createGraphics();
    for (int i = 0; i < 2; i++) {
      int index = i;
      var panel =
          new WitnessPanel(
              index,
              (url, reply) -> {
                try {
                  reply.accept(Resources.image(URI.create(url)), "");
                } catch (Exception e) {
                  throw new RuntimeException(e);
                }
              },
              pos -> clicked[0] = pos);
      panels[i] = panel;
      panel.setSize(560, 720);
      layout(panel);
      for (var c : panel.getComponents())
        if (c instanceof java.awt.Container container) container.doLayout();
      for (int j = 0; j < 6; j++) {
        int pos = xml.indexOf("/>", xml.indexOf("#BL" + j)) + 2;
        panel.update(reading, pos);
        var view = panel.picture;
        var region = view.regions.get(0);
        var box = view.rectangle(region);
        var expected =
            xml.indexOf(
                "<lb edRef=\"#"
                    + (i == 0 ? "A" : "B")
                    + "\" facs=\"#"
                    + (i == 0 ? "A" : "B")
                    + "L"
                    + j);
        clicked[0] = -1;
        view.dispatchEvent(
            new MouseEvent(
                view,
                MouseEvent.MOUSE_CLICKED,
                1,
                0,
                (int) box.getCenterX(),
                (int) box.getCenterY(),
                1,
                false));
        int mapped = author.toEditor(expected);
        Host.ok(
            clicked[0] == expected
                && mapped >= 0
                && author.toXml(mapped) >= expected
                && author
                    .frame(i == 0 ? "A" : "B", author.toXml(mapped))
                    .regions()
                    .get(0)
                    .box()
                    .equals(region.box()),
            "démonstration Text et Author " + (i == 0 ? "A" : "B") + " ligne " + (j + 1));
      }
      panel.update(reading, xml.indexOf("Sur la table"));
      var g = graphics.create(i * 560, 0, 560, 720);
      panel.printAll(g);
      g.dispose();
    }
    graphics.dispose();
    ImageIO.write(canvas, "png", new java.io.ByteArrayOutputStream());
    Host.ok(
        panels[0].url.endsWith("A1.png") && panels[1].url.endsWith("B2.png"),
        "changement indépendant de B");
    var callbacks = new ArrayList<java.util.function.BiConsumer<BufferedImage, String>>();
    var late = new WitnessPanel(1, (url, reply) -> callbacks.add(reply), i -> {});
    late.update(reading, xml.indexOf("cloche"));
    late.update(reading, xml.indexOf("livre"));
    callbacks.get(1).accept(canvas, "");
    callbacks.get(0).accept(null, "périmé");
    Host.ok(late.picture.image == canvas, "chargement obsolète ignoré");
  }

  public static void main(String[] args) throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          try {
            render();
          } catch (Exception e) {
            throw new RuntimeException(e);
          }
        });
  }
}
