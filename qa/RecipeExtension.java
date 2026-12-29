// SPDX-License-Identifier: Apache-2.0
package varians;

import java.awt.image.BufferedImage;
import java.net.URI;
import javax.swing.*;
import java.util.concurrent.FutureTask;

/** Entry point only for the separate desktop validation package. */
public final class RecipeExtension extends OxygenExtension {
  NativeRun test;
  @Override boolean busy() { return test!=null; }
  @Override void extraActions(JMenu menu,JMenuBar bar) {
    action(menu, Lang.t("oxygen.report"), () -> RunJournal.choose(bar));
    action(
        menu,
        Lang.t("oxygen.test"),
        () -> {
          if (test == null) {
            test = new NativeRun(this);
            test.main = SwingUtilities.getWindowAncestor(bar);
            test.start();
          }
        });
  }
  @Override void afterMenu(JMenuBar bar) { AutoRun.schedule(this,bar); }

  BufferedImage authorizedImage(URI uri) throws Exception {
    var grant=new FutureTask<Boolean>(() -> !closed &&
        policy.remote(uri,()->confirmImages(uri.getAuthority())));
    SwingUtilities.invokeAndWait(grant);
    if(!grant.get()) throw new java.io.IOException("HTTPS refused");
    return Resources.image(uri);
  }

  @Override public boolean applicationClosing() {
    if (test != null) {
      test.timer.stop();
      if (test.drag != null) test.drag.close();
    }
    return super.applicationClosing();
  }
}
