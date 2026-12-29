// SPDX-License-Identifier: Apache-2.0
package varians;

import static varians.Host.ok;

import java.awt.event.*;
import java.nio.file.*;
import javax.swing.*;

/** Checks navigation between the source and displayed regions. */
public class Navigation {
  static void run() throws Exception {
    var file = Path.of("demonstration/Deux-temoins.xml").toRealPath();
    var r = new Reading(file, null, Files.readString(file), null);
    int[] clicked = {-1};
    var panel =
        new WitnessPanel(
            1,
            (url, reply) -> {
              try {
                reply.accept(Resources.image(java.net.URI.create(url)), "");
              } catch (Exception e) {
                throw new RuntimeException(e);
              }
            },
            p -> clicked[0] = p);
    panel.picture.setSize(520, 510);
    panel.update(r, 0);
    panel.witness.setSelectedItem("B");
    var route = panel.route;
    ok(route.size() >= 6 && !panel.back.isEnabled(), "première borne");
    for (var pos : route) {
      panel.moveBy(1);
      ok(clicked[0] == pos && panel.url.equals(r.frame("B", pos).url()), "aller au jalon " + pos);
    }
    ok(!panel.nextStop.isEnabled() && panel.url.endsWith("B2.png"), "fin du deuxième folio");
    panel.follow.doClick();
    panel.update(r, 0);
    panel.back.doClick();
    ok(clicked[0] == route.get(route.size() - 2), "navigation du panneau figé");
    var pic = panel.picture;
    double x = (113 - pic.left()) / pic.scale(), y = (167 - pic.top()) / pic.scale();
    pic.dispatchEvent(
        new MouseWheelEvent(
            pic,
            MouseEvent.MOUSE_WHEEL,
            1,
            0,
            113,
            167,
            0,
            false,
            MouseWheelEvent.WHEEL_UNIT_SCROLL,
            1,
            -2));
    ok(
        pic.factor > 1
            && Math.abs((113 - pic.left()) / pic.scale() - x) < .001
            && Math.abs((167 - pic.top()) / pic.scale() - y) < .001,
        "zoom ancré au pointeur");
    panel.follow.doClick();
    ok(panel.position == 0, "reprise sur le curseur courant");
    // Independent check using the known coordinates of the synthetic facsimiles.
    for (int w : new int[]{320,520,910}) {
      pic.setSize(w,510);
      for (int i=0;i<6;i++) {
        String key="BL"+i;
        int line=Files.readString(file).indexOf("facs=\"#"+key+"\"");
        int caret=Files.readString(file).indexOf('>',line)+1;
        panel.update(r,caret);
        ok(line>=0 && panel.url.endsWith(i<3?"B1.png":"B2.png"), "TEI to folio "+key);
        var target=pic.hits.stream().filter(h->key.equals(h.key())).findFirst().orElseThrow();
        ok(pic.regions.stream().anyMatch(h->key.equals(h.key())), "highlight "+key);
        pic.fit();
        // Click a DIFFERENT line of this folio, without using the region renderer to pick coordinates.
        int other=i/3*3+(i+1)%3;
        var dest=pic.hits.stream().filter(h->("BL"+other).equals(h.key())).findFirst().orElseThrow();
        clicked[0]=-1;
        pic.dispatchEvent(new MouseEvent(pic,MouseEvent.MOUSE_CLICKED,1,0,
            (int)(pic.left()+470*pic.scale()),(int)(pic.top()+(204+150*(other%3))*pic.scale()),1,false));
        ok(clicked[0]==dest.position() && clicked[0]!=target.position() &&
            panel.position==clicked[0] && pic.regions.stream().anyMatch(h->h.key().equals(dest.key())),
            "image to TEI "+key+" at "+w);
        clicked[0]=-1;
        pic.dispatchEvent(new MouseEvent(pic,MouseEvent.MOUSE_CLICKED,1,0,0,0,1,false));
        ok(clicked[0]==-1,"margin");
      }
    }
    ok(r.describe(route.get(0)).contains("Deux-temoins.xml"), "source affichée");
  }

  public static void main(String[] args) throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          try {
            run();
          } catch (Exception e) {
            throw new RuntimeException(e);
          }
        });
  }
}
