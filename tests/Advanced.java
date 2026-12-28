// SPDX-License-Identifier: Apache-2.0
package varians;

import static varians.Host.ok;

import java.awt.image.BufferedImage;
import java.net.URI;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import javax.swing.*;

public class Advanced {
  static void state() throws Exception {
    var file = Path.of("demonstration/Deux-temoins.xml").toRealPath();
    var r = new Reading(file, null, Files.readString(file), null);
    var im = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
    var first = new WitnessPanel(0, (url, done) -> done.accept(im, ""), n -> {});
    first.update(r, r.source.indexOf("cloche"));
    first.witness.setSelectedItem("B");
    first.picture.fit();
    first.picture.zoom(2);
    first.follow.doClick();
    var second = new WitnessPanel(0, (url, done) -> done.accept(im, ""), n -> {});
    second.update(r, r.source.indexOf("cloche"));
    ok(second.witness.getSelectedItem().equals("B"), "restauration du témoin");
    ok(!second.follow.isSelected() && second.picture.factor == 2, "suivi et zoom mémorisés");
    second.follow.doClick();
    second.update(r, r.source.indexOf("livre"));
    ok(
        second.picture.factor == 2 && second.url.endsWith("B2.png"),
        "zoom conservé au changement de page");
    second.defaults();
    ok(
        second.follow.isSelected()
            && second.picture.factor == 1
            && second.witness.getSelectedItem().equals("A"),
        "réinitialisation");
    ok(new DisplayPrefs(file, 2).read().witness() == null, "isolation des préférences");
  }

  public static void main(String[] args) throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          try {
            state();
          } catch (Exception e) {
            throw new RuntimeException(e);
          }
        });
    var queue = new ArrayList<Runnable>();
    var n = new AtomicInteger();
    var store =
        new TileStore(
            400,
            queue::add,
            u -> {
              n.incrementAndGet();
              return new BufferedImage(10, 10, 1);
            });
    URI a = URI.create("https://example.org/a"), b = URI.create("https://example.org/b");
    var x = store.image(a);
    ok(store.image(a) == x && queue.size() == 1, "déduplication des lectures simultanées");
    queue.remove(0).run();
    ok(store.image(a).join() == x.join() && n.get() == 1, "réutilisation mémoire");
    store.image(b);
    queue.remove(0).run();
    ok(!store.cache.containsKey(a) && store.cache.containsKey(b), "éviction du plus ancien folio");
    store.image(a);
    store.clear();
    queue.remove(0).run();
    ok(store.cache.isEmpty() && n.get() == 2, "annulation après purge");
    for (String suffix :
        new String[] {"full/0/native.jpg", "full/0/default.jpg", "max/0/default.jpg"}) {
      var uri = URI.create("https://example.org/iiif/full/" + suffix);
      ok(
          Resources.preview(uri, 1024).toString().endsWith("/1024,/0/" + suffix.split("/")[2]),
          "IIIF " + suffix);
    }
    var signed = URI.create("https://example.org/full/max/0/default.jpg?id=x");
    ok(Resources.preview(signed, 2048).equals(signed), "URL paramétrée conservée");
  }
}
