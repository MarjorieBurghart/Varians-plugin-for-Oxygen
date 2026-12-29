// SPDX-License-Identifier: Apache-2.0
package varians;

import java.nio.file.*;
import javax.swing.*;

public class Localization {
  public static void main(String[] args) throws Exception {
    if (!Lang.current.equals(args[0])) throw new AssertionError(Lang.current);
    var keys=Lang.catalogs.get("fr").keySet();
    if (keys.size()!=148) throw new AssertionError(keys.size());
    var reason=Diagnostics.message(new NoSuchFileException("échantillon.xml"));
    if (!reason.equals(Lang.t("oxygen.msg.missing")+" · échantillon.xml")) throw new AssertionError(reason);
    if (!Lang.t("oxygen.msg.permission").contains("{source}")) throw new AssertionError();
    for (String code : Lang.codes) {
      var map=Lang.catalogs.get(code);
      if (map==null || !keys.equals(map.keySet()) || !map.get("manuscript.image_failed").contains("{detail}"))
        throw new AssertionError(code);
    }
    if (!Lang.text("xx","oxygen.follow").equals("Suivre")) throw new AssertionError();
    SwingUtilities.invokeAndWait(()->{
      var host=new JMenu();
      Lang.menu(host);
      if (((JMenu)host.getItem(0)).getItemCount()!=7) throw new AssertionError();
      var panel=new WitnessPanel(0,(url,reply)->{},i->{});
      if (!panel.follow.getText().equals(Lang.t("oxygen.follow"))) throw new AssertionError();
    });
    String report=Diagnostics.inspect(Path.of("exemple/project.xml"));
    if (!report.contains(Lang.t("oxygen.msg.projectName")) ||
        !report.endsWith(Lang.t("oxygen.msg.localOnly"))) throw new AssertionError(report);
    Path home=Files.createTempDirectory("varians-launch-");
    try {
      String token="ab".repeat(16);
      Path dir=Files.createDirectories(home.resolve("Varians-Tests/Auto-"+token));
      var flag=dir.resolve("request.txt");
      Files.writeString(flag,"0.23.0 "+token);
      if (AutoRun.claim(token,home)!=null || AutoRun.claim("../",home)!=null) throw new AssertionError();
      Files.writeString(flag,Safety.VERSION+" "+token);
      if (!dir.equals(AutoRun.claim(token,home)) || AutoRun.claim(token,home)!=null) throw new AssertionError();
    } finally {
      try (var stream=Files.walk(home)) {
        for (Path p:stream.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(p);
      }
    }
    System.out.println("OK "+Lang.current+" 7 catalogs x "+keys.size()+" keys, menu, panel, fallback, one-time request");
  }
}
