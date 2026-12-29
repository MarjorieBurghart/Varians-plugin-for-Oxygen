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
  static void multiple() throws Exception {
    Path root=Files.createTempDirectory("varians-multi-");
    try {
      Path demo=Probe.prepare(root), cfg=Probe.split(demo);
      var readings=new Reading[2];
      for(int i=0;i<2;i++) {
        Path path=demo.resolveSibling(i==0?"first.xml":"second.xml");
        readings[i]=new Reading(path,cfg,Files.readString(path),null);
      }
      var image=new BufferedImage(90,70,BufferedImage.TYPE_INT_RGB);
      WitnessPanel.Loader loader=(url,reply)->reply.accept(image,"");
      var a=new WitnessPanel(0,loader,x->{});
      var b=new WitnessPanel(1,loader,x->{});
      int[] offsets=new int[6];
      for(int i=0;i<6;i++) offsets[i]=NativeRun.mark(readings[0],"BL"+i);
      for(int i=0;i<1200;i++) {
        int line=i%6;
        var r=readings[line/3];
        int pos=offsets[line], local=r.toEditor(pos);
        if(local<0 || r.toXml(local)!=pos || readings[1-line/3].toEditor(pos)!=-1)
          throw new AssertionError("Wrong fragment "+i);
        Probe.pair(r,pos,line);
        a.update(r,pos);
        b.update(r,pos);
        if(!a.url.endsWith("A1.png") || !b.url.endsWith(line<3?"B1.png":"B2.png") ||
            a.picture.regions.size()!=1 || b.picture.regions.size()!=1 ||
            a.picture.regions.get(0).position()!=r.frame("A",pos).regions().get(0).position() ||
            b.picture.regions.get(0).position()!=pos) throw new AssertionError("Panels "+i);
      }
      ok(true,"1200 synchronized positions, 2 fragments, 2 witness panels");
      for(int part=0;part<2;part++) {
        var live=readings[part];
        var nodes=new ArrayList<Reading.Anchor>();
        int cursor=40;
        for(var anchor:Reading.anchors(live.source)) {
          nodes.add(new Reading.Anchor(anchor.tag(),cursor,cursor+1));
          cursor+=13;
        }
        var author=new Reading(live.file,cfg,live.source,nodes);
        for(int i=part*3;i<part*3+3;i++) {
          int end=author.toEditor(offsets[i]);
          if(end<0 || author.toXml(end)!=Assembly.tagEnd(author.assembledText,offsets[i]))
            throw new AssertionError("Author mapping "+i);
          Probe.pair(author,author.toXml(end),i);
        }
      }
      ok(true,"Author simulated anchors across both fragments");
      var second=readings[1];
      var edited=new Reading(second.file,cfg,second.source.replace("Sur la table","日本語 𝔄 Sur la table"),null,second);
      int moved=NativeRun.mark(edited,"BL5");
      Probe.pair(edited,moved,5);
      ok(edited.toEditor(moved)==edited.source.lastIndexOf("<lb ") && edited.toEditor(offsets[0])==-1,
          "Unicode edit in included document");
      var config=Path.of("exemple-02/project.xml").toRealPath();
      var chapter=config.resolveSibling("part.xml");
      var restricted=new Reading(chapter,config,Files.readString(chapter),null);
      int beta=restricted.toXml(restricted.source.indexOf("beta"));
      int gamma=restricted.toXml(restricted.source.indexOf("gamma"));
      ok(restricted.toXml(restricted.source.indexOf("exclu"))==-1 && beta>=0 && gamma>beta &&
          restricted.frame("B",beta).gap() && !restricted.frame("B",gamma).gap(),
          "XPointer exclusion and lacuna crossing files");
    } finally {
      try(var paths=Files.walk(root)){
        for(var path:paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
      }
    }
  }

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
            multiple();
          } catch (Exception e) {
            throw new RuntimeException(e);
          }
        });
  }
}
