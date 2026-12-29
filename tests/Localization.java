// SPDX-License-Identifier: Apache-2.0
package varians;

import java.nio.file.*;
import javax.swing.*;

public class Localization {
  public static void main(String[] args) throws Exception {
    if (!Lang.current.equals(args[0])) throw new AssertionError(Lang.current);
    var keys=Lang.catalogs.get("fr").keySet();
    if (keys.size()!=236) throw new AssertionError(keys.size());
    try {
      new Project(Path.of("example.xml"),"unknown",java.util.List.of());
      throw new AssertionError("invalid project accepted");
    } catch (IllegalArgumentException ex) {
      if (!Lang.t("oxygen.tech.pivot").equals(ex.getMessage())) throw ex;
    }
    for(String k:keys)if(k.startsWith("oxygen.detail.")&&!Lang.catalogs.get(args[0]).containsKey(k))
      throw new AssertionError(k);
    try {
      Json.parse("{");
      throw new AssertionError("Truncated JSON accepted");
    } catch(IllegalArgumentException ex) {
      if(!ex.getMessage().contains(Lang.t("oxygen.detail.jsonString")))throw ex;
    }
    if (args.length==4) {
      var screen=java.awt.Toolkit.getDefaultToolkit().getScreenSize();
      double factor=java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
          .getDefaultScreenDevice().getDefaultConfiguration().getDefaultTransform().getScaleX();
      if (factor!=Integer.parseInt(args[2]) || !args[3].equals(screen.width+"x"+screen.height))
        throw new AssertionError(screen+" scale "+factor);
      System.out.println("OK geometry "+screen+" scale "+factor);
      SwingUtilities.invokeAndWait(Localization::desktop);
      System.out.println("OK display "+Lang.current+" resize, page, lines, follow, help, close");
      return;
    }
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

  static void shortcut(WitnessPanel panel, int key, boolean enabled) {
    var stroke=KeyStroke.getKeyStroke(key,java.awt.event.InputEvent.ALT_DOWN_MASK |
        java.awt.event.InputEvent.SHIFT_DOWN_MASK);
    var action=panel.getActionMap().get(panel.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).get(stroke));
    if(action==null || action.isEnabled()!=enabled) throw new AssertionError(stroke);
    if(enabled) action.actionPerformed(null);
  }

  static void desktop() {
    var window = new JFrame("Varians");
    try {
      var p = new WitnessPanel(0,(url,reply)->{},i->{});
      window.add(p);
      p.review.setVisible(true);
      p.retry.setVisible(true);
      p.alternate.setText("1/2 ›");
      p.alternate.setVisible(true);
      window.setSize(820,550);
      window.setVisible(true);
      for (int width : new int[]{820,440,620}) {
        window.setSize(width,550);
        window.validate();
        p.doLayout();
        if (!p.isShowing() || p.picture.getHeight()<=0 || p.follow.getWidth()<=0)
          throw new AssertionError("layout "+width);
        var buttons=new java.util.ArrayList<AbstractButton>();
        for(var child:p.follow.getParent().getComponents())
          if(child instanceof AbstractButton button) buttons.add(button);
        buttons.addAll(java.util.List.of(p.back,p.nextStop,p.review,p.retry,p.alternate));
        if(buttons.size()!=10 || p.witness.getVisibleRect().width<p.witness.getPreferredSize().width)
          throw new AssertionError("toolbar "+buttons.size());
        for (AbstractButton item : buttons) {
          if(item.getAccessibleContext().getAccessibleName()==null) throw new AssertionError("missing name");
          var visible=item.getVisibleRect();
          if (!item.isShowing() || visible.width<item.getPreferredSize().width ||
              visible.height<item.getPreferredSize().height ||
              item.getFont().canDisplayUpTo(item.getText())!=-1)
            throw new AssertionError("clipped or unsupported "+item.getText()+" "+visible+" "+item.getPreferredSize());
        }
        shortcut(p,'P',true);
        if (p.picture.automatic || !p.page.isSelected()) throw new AssertionError("page");
        shortcut(p,'L',true);
        if (!p.picture.automatic || !p.lines.isSelected()) throw new AssertionError("lines");
        shortcut(p,'F',true);
        if (p.follow.isSelected()) throw new AssertionError("follow");
        shortcut(p,'F',true);
        if (!p.follow.isSelected()) throw new AssertionError("follow reset");
      }
      p.review.setVisible(false);
      p.retry.setVisible(false);
      p.alternate.setVisible(false);
      for(int key:new int[]{'V','R','N'}) shortcut(p,key,false);
      var d=Lang.help(p);
      d.setVisible(true);
      var pane=(JScrollPane)d.getContentPane().getComponent(0);
      var body=(JTextArea)pane.getViewport().getView();
      if(body.getFont().canDisplayUpTo(body.getText())!=-1 ||
          d.getWidth()>java.awt.Toolkit.getDefaultToolkit().getScreenSize().width ||
          d.getHeight()>java.awt.Toolkit.getDefaultToolkit().getScreenSize().height)
        throw new AssertionError("help glyphs or size "+Lang.current);
      if (!d.isShowing() || body.isEditable() || body.getText().contains("{") ||
          !d.getTitle().contains(Lang.t("menu.help"))) throw new AssertionError("help");
      for (String id : java.util.List.of("active","follow","diagnose"))
        if (!body.getText().contains(Lang.t("oxygen."+id))) throw new AssertionError(id);
      d.getRootPane().getDefaultButton().doClick(0);
      if (d.isDisplayable()) throw new AssertionError("dialog still open");
    } finally { window.dispose(); }
  }
}
