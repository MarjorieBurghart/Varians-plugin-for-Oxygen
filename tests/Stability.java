// SPDX-License-Identifier: Apache-2.0
package varians;

import static varians.Host.ok;

import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;
import javax.swing.*;

/**
 * Exercises failure paths and checks that invalid input does not silently replace the expected
 * state.
 */
public class Stability {
  static void run() throws Exception {
    var f = Path.of("demonstration/Deux-temoins.xml").toRealPath();
    String xml = Files.readString(f);
    var r = new Reading(f, null, xml, null);
    var replies = new ArrayList<BiConsumer<BufferedImage, String>>();
    var p = new WitnessPanel(0, (url, reply) -> replies.add(reply), n -> {});
    int pos = xml.indexOf("Sur la table");
    p.update(r, 0);
    p.witness.setSelectedItem("B");
    p.update(r, pos);
    int n = replies.size();
    var img = new BufferedImage(10, 12, 1);
    replies.get(n - 1).accept(null, "502");
    p.update(r, pos + 1);
    ok(
        p.retry.isVisible() && p.picture.image == null && replies.size() == n,
        "échec sans boucle réseau");
    p.retry.doClick();
    replies.get(n).accept(img, "");
    ok(p.picture.image == img && !p.retry.isVisible(), "nouvel essai réussi");
    p.update(r, xml.indexOf("Le gardien"));
    p.update(r, pos);
    replies.get(n + 2).accept(img, "");
    replies.get(n + 1).accept(null, "tardive");
    ok(!p.retry.isVisible() && p.picture.image == img, "réponse tardive ignorée");
    p.follow.doClick();
    var t = new Reading(f, null, xml.replace("Le gardien", "Le vieux gardien"), null, r);
    p.update(t, 0);
    ok(
        t.incremental && p.position == t.source.indexOf("Sur la table") && p.url.endsWith("B2.png"),
        "passage figé après insertion");
    p.update(new Reading(f, null, t.source.replace("Le vieux", "<hi>Le</hi> vieux"), null, t), 0);
    ok(p.position == -1 && p.picture.image == null, "reconstruction sans attribution douteuse");
    p.follow.doClick();
    ok(p.position == 0, "retour au curseur");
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
