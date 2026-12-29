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
    var undone=new Reading(f,null,xml,null,t);
    p.update(undone,0);
    ok(undone.incremental && p.position==pos && p.url.endsWith("B2.png"),"suppression avant le passage figé");
    p.update(t=new Reading(f,null,t.source,null,undone),0);
    p.update(new Reading(f, null, t.source.replace("Le vieux", "<hi>Le</hi> vieux"), null, t), 0);
    ok(p.position == -1 && p.picture.image == null, "reconstruction sans attribution douteuse");
    p.follow.doClick();
    ok(p.position == 0, "retour au curseur");

    var config=Path.of("exemple/project.xml").toRealPath();
    var edition=Project.read(config).edition();
    var source=Files.readString(edition);
    var aligned=new Reading(edition,config,source,null);
    int alpha=source.indexOf("alpha"), beta=source.indexOf("beta");
    ok(aligned.sync.lines(alpha).stream().filter(l->l.witness().equals("B")).count()==2,
        "deux lignes pour un pivot");
    ok(aligned.sync.positions("B","q::L").size()==2,"une ligne pour deux pivots");
    String open="<app><rdg wit='#B'><lacunaStart/></rdg></app>";
    String end="<app><rdg wit='#B'><lacunaEnd/></rdg></app>";
    String gap=source.replace("alpha",open+"alpha"+end);
    var interrupted=new Reading(edition,config,gap,null,aligned);
    int a=gap.indexOf("alpha"), b=gap.indexOf("beta");
    ok(!interrupted.incremental && interrupted.frame("B",a).gap()
        && interrupted.frame("B",a).url().isEmpty() && !interrupted.frame("A",a).gap()
        && interrupted.sync.lines(a).stream().noneMatch(l->l.witness().equals("B")),
        "lacune prioritaire sur les liens JSON");
    ok(!interrupted.frame("B",b).gap() && interrupted.sync.lines(b).equals(aligned.sync.lines(beta)),
        "reprise après lacune");
    String shifted=gap.replace("alpha","日本語 é alpha");
    var moved=new Reading(edition,config,shifted,null,interrupted);
    ok(moved.frame("B",shifted.indexOf("alpha")).gap()
        && !moved.frame("B",shifted.indexOf("beta")).gap(),"limites après édition Unicode");
    String unfinished=gap.replace(end,"");
    var incomplete=new Reading(edition,config,unfinished,null,moved);
    ok(incomplete.frame("B",unfinished.indexOf("gamma")).gap(),"lacune ouverte sans image parasite");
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
