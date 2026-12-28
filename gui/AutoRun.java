// SPDX-License-Identifier: Apache-2.0
package varians;

import java.nio.file.*;
import javax.swing.*;
import ro.sync.exml.workspace.api.PluginWorkspace;

/** One local test per explicit launcher request. No mouse control, network or exit. */
final class AutoRun {
  static Path claim(String token,Path home) throws Exception {
    if (token == null || !token.matches("[a-f0-9]{32}")) return null;
    Path dir=home.resolve("Varians-Tests").resolve("Auto-"+token);
    Path flag=dir.resolve("request.txt");
    if (Files.isSymbolicLink(dir) || !Files.isRegularFile(flag,LinkOption.NOFOLLOW_LINKS)
        || Files.size(flag)>128 || !Files.readString(flag).equals(Safety.VERSION+" "+token))
      return null;
    long age=System.currentTimeMillis()-Files.getLastModifiedTime(flag).toMillis();
    if (age<0 || age>180000) return null;
    Files.move(flag,dir.resolve("claimed.txt"));
    return dir;
  }

  static void fail(Path dir,String why) {
    try { Files.writeString(dir.resolve("failure.txt"),why,StandardOpenOption.CREATE_NEW); }
    catch(Exception ignored) {}
  }

  static void schedule(OxygenExtension host,JMenuBar bar) {
    final Path dir;
    try {
      dir=claim(System.getenv("VARIANS_OXYGEN_LOCAL_TEST"),Path.of(System.getProperty("user.home")));
    } catch(Exception e) { return; }
    if (dir==null) return;
    long until=System.nanoTime()+90_000_000_000L;
    Timer timer=new Timer(1000,null);
    timer.addActionListener(event -> {
      if (host.closed || System.nanoTime()>until) {
        timer.stop();
        fail(dir,"Oxygen startup timeout");
        return;
      }
      var window=SwingUtilities.getWindowAncestor(bar);
      if (window==null || !window.isShowing() || !window.isActive()) return;
      timer.stop();
      try {
        if (host.test!=null || host.active()!=null || host.file!=null
            || host.workspace.getAllEditorLocations(PluginWorkspace.MAIN_EDITING_AREA).length!=0
            || host.workspace.getAllEditorLocations(PluginWorkspace.DITA_MAPS_EDITING_AREA).length!=0
            || host.slots.values().stream().anyMatch(s->!s.attached())) {
          fail(dir,"Use an empty Oxygen session with all Varians panels attached.");
          return;
        }
        host.test=new NativeRun(host);
        host.test.main=window;
        host.test.exportDir=dir;
        host.test.automatic=true;
        host.test.begin(0);
      } catch(Exception e) {
        host.test=null;
        fail(dir,e.getClass().getSimpleName());
      }
    });
    timer.setInitialDelay(4500);
    timer.start();
  }
}
