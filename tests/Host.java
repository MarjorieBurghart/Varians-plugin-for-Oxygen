// SPDX-License-Identifier: Apache-2.0
package varians;
import static ro.sync.exml.editor.EditorPageConstants.*;

import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.lang.reflect.Proxy;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;
import javax.swing.*;
import javax.swing.text.PlainDocument;
import ro.sync.ecss.extensions.api.AuthorDocumentController;
import ro.sync.ecss.extensions.api.node.*;
import ro.sync.exml.workspace.api.editor.WSEditor;
import ro.sync.exml.workspace.api.editor.page.author.WSAuthorEditorPage;
import ro.sync.exml.workspace.api.editor.page.text.WSTextEditorPage;
import ro.sync.exml.workspace.api.standalone.*;

/** Exercises the extension against a simulated host. Native docking requires a desktop run. */
public class Host {
  static <T> T mock(Class<T> type, BiFunction<String, Object[], Object> callback) {
    return type.cast(
        Proxy.newProxyInstance(
            type.getClassLoader(),
            new Class[] {type},
            (p, m, a) -> {
              Object v = callback.apply(m.getName(), a);
              if (v == null && m.getReturnType() == boolean.class) return false;
              if (v == null && m.getReturnType() == int.class) return 0;
              return v;
            }));
  }

  static void ok(boolean b, String name) {
    if (!b) throw new AssertionError(name);
    System.out.println("OK " + name);
  }

  static ViewComponentCustomizer vc;
  static MenuBarCustomizer mc;
  static Object current;
  static int caret;
  static OxygenExtension ext;
  static Path file;
  static String xml;
  static PlainDocument document;
  static WSEditor editor;
  static WSAuthorEditorPage author;
  static WSTextEditorPage text;

  static Object pageCall(String key, Object[] args) {
    return switch (key) {
      case "getCaretOffset" -> caret;
      case "setCaretPosition" -> {
        caret = (int) args[0];
        yield null;
      }
      case "getDocument" -> document;
      default -> null;
    };
  }

  static AuthorDocumentController authorController(String xml) throws Exception {
    var nodes = new ArrayList<AuthorNode>();
    for (var a : Reading.anchors(xml)) {
      int start = 10 + nodes.size() * 5;
      nodes.add(
          mock(
              AuthorElement.class,
              (key, args) ->
                  switch (key) {
                    case "getStartOffset" -> start;
                    case "getEndOffset" -> start + 1;
                    case "getLocalName" -> a.tag().name();
                    case "getAttribute" -> {
                      String v =
                          switch ((String) args[0]) {
                            case "edRef" -> a.tag().ed();
                            case "facs" -> a.tag().facs();
                            case "n" -> a.tag().n();
                            default -> "";
                          };
                      yield v.isEmpty() ? null : new AttrValue(v);
                    }
                    default -> null;
                  }));
    }
    var controller =
        mock(
            AuthorDocumentController.class,
            (k, a) -> k.equals("findNodesByXPath") ? nodes.toArray(AuthorNode[]::new) : null);
    return controller;
  }

  static final Set<String> visible = new HashSet<>();
  static JMenuItem closeAll;
  static void setup() throws Exception {
    file = Path.of("exemple/édition test.xml").toRealPath();
    xml = Files.readString(file);
    document = new PlainDocument();
    document.insertString(0, xml, null);
    var url = file.toUri().toURL();
    text = mock(WSTextEditorPage.class, Host::pageCall);
    var controller=authorController(xml);
    author =
        mock(
            WSAuthorEditorPage.class,
            (k, a) -> k.equals("getDocumentController") ? controller : pageCall(k, a));
    current = text;
    caret = xml.indexOf("alpha");
    editor =
        mock(
            WSEditor.class,
            (k, a) ->
                switch (k) {
                  case "getCurrentPage" -> current;
                  case "getEditorLocation" -> url;
                  case "createContentReader" -> new StringReader(xml);
                  default -> null;
                });
    var ws =
        mock(
            StandalonePluginWorkspace.class,
            (k, a) ->
                switch (k) {
                  case "hideView" -> visible.remove((String)a[0]);
                  case "showView" -> visible.add((String)a[0]);
                  case "isViewShowing" -> visible.contains((String)a[0]);
                  case "addMenuBarCustomizer" -> {
                    mc = (MenuBarCustomizer) a[0];
                    yield null;
                  }
                  case "addViewComponentCustomizer" -> {
                    vc = (ViewComponentCustomizer) a[0];
                    yield null;
                  }
                  case "getCurrentEditorAccess" -> editor;
                  default -> null;
                });
    ext = new OxygenExtension();
    ext.applicationStarted(ws);
    var bar = new JMenuBar();
    mc.customizeMainMenu(bar);
    mc.customizeMainMenu(bar);
    ok(bar.getMenuCount() == 1, "menu sans doublon");
    for(var item:bar.getMenu(0).getMenuComponents())
      if(item instanceof JMenuItem action)
        ok(!action.getText().equals(Lang.t("oxygen.test")) &&
           !action.getText().equals(Lang.t("oxygen.report")), "production menu");
    for (int i = 1; i <= 32; i++) {
      var info = new ViewInfo("VariansWitness" + i, null, "", null);
      vc.customizeView(info);
      var component = info.getComponent();
      vc.customizeView(info);
      ok(
          component instanceof DockSlot slot
              && slot.attached()
              && slot.panel == ext.views.get("VariansWitness" + i)
              && component == info.getComponent(),
          "vue réutilisée " + i);
    }
    var mosaic = new ViewInfo("VariansMosaic", null, "", null);
    vc.customizeView(mosaic);
    ok(mosaic.getComponent() == ext.layouts.dock, "vue ancrable de mosaïque");
    ok(Arrays.stream(bar.getMenu(0).getMenuComponents()).anyMatch(item ->
        item instanceof JMenuItem action && action.getText().equals(Lang.t("oxygen.servers"))),
        "HTTPS permissions menu");
    closeAll = bar.getMenu(0).getItem(4);
    ok(closeAll.getText().equals(Lang.t("oxygen.closeAll")), "close all action");
    visible.addAll(List.of("VariansWitness1","VariansWitness2","VariansWitness3","VariansMosaic","Other"));
  }

  static void closeAndResume() {
    ok(visible.equals(Set.of("Other")), "restored Varians views hidden at startup");
    ext.activate(file.resolveSibling("project.xml"));
    visible.addAll(List.of("VariansWitness1","VariansWitness32","VariansMosaic"));
    int before = ext.ticket;
    closeAll.doClick(0);
    closeAll.doClick(0);
    ext.poll();
    ok(visible.equals(Set.of("Other")) && ext.sessions.isEmpty() && ext.page==null &&
        ext.ticket>before && ext.reading==null && !ext.closed && !ext.openDefaults &&
        ext.active()==editor,"close all cancels work and preserves editor");
    ok(new ProjectLinks().automatic(file)==null &&
        new ProjectLinks().choices(file).contains(file.resolveSibling("project.xml")),
        "closed association paused across restart");
    ext.savedProject(false);
    ok(new ProjectLinks().automatic(file)!=null,"manual resume keeps association");
  }

  static void restartWithProject() {
    var ws=ext.workspace;
    ext.applicationClosing();
    visible.clear();
    ext=new OxygenExtension();
    ext.applicationStarted(ws);
    for(int i=1;i<=32;i++) vc.customizeView(new ViewInfo("VariansWitness"+i,null,"",null));
    ext.poll();
  }

  static void await() throws Exception {
    for (int i = 0; i < 80; i++) {
      Thread.sleep(60);
      boolean[] ready = {false};
      SwingUtilities.invokeAndWait(
          () -> {
            ext.poll();
            ready[0] = ext.reading != null;
          });
      if (ready[0]) return;
    }
    throw new AssertionError(ext.panels().get(0).status.getText());
  }

  static void graphical() {
    var view = new WitnessPanel.Picture();
    view.setSize(400, 200);
    var im = new BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB);
    var r =
        new Reading.Region(new Sync.Box(10, 20, 20, 20), new Sync.Scale(0, 0, 100, 100), 70, "a");
    view.regions = List.of(r);
    view.hits = List.of(r);
    view.showImage(im);
    var canvas = new BufferedImage(400, 200, BufferedImage.TYPE_INT_RGB);
    var g = canvas.createGraphics();
    view.paint(g);
    g.dispose();
    ok(canvas.getRGB(60, 55) != canvas.getRGB(10, 10), "surlignage hors écran");
    int[] clicked = {-1};
    view.hit =
        positions -> {
          if (!positions.isEmpty()) clicked[0] = positions.get(0);
        };
    view.dispatchEvent(new MouseEvent(view, MouseEvent.MOUSE_CLICKED, 1, 0, 60, 55, 1, false));
    ok(clicked[0] == 70, "clic image avec conversion des coordonnées");
    view.zoom(2);
    ok(view.rectangle(r).width == 160, "zoom et redimensionnement");
    view.center();
    ok(view.rectangle(r).getCenterX() == 200, "centrage de la ligne");
    view.fit();
    ok(view.factor == 1 && view.dx == 0, "ajustement");
  }

  // Drive the same async navigation state machine as the installed plugin.
  static void exerciseFragments() throws Exception {
    Path dir=Files.createTempDirectory("varians-host-");
    var plugin=new RecipeExtension();
    try {
      var menu=new JMenu();
      plugin.extraActions(menu,new JMenuBar());
      ok(menu.getItemCount()==2 && Lang.t("oxygen.test").equals(menu.getItem(1).getText()),"QA menu isolated");
      try {
        plugin.authorizedImage(java.net.URI.create("https://example.invalid/test.png"));
        throw new AssertionError("unexpected network grant");
      } catch(java.io.IOException denied) {
        ok("HTTPS refused".equals(denied.getMessage()),"QA headless HTTPS denied before request");
      }
      var run=new NativeRun(plugin);
      ok(run.withMeasurements("{}").equals("{}"),"unfinished run has no measurements");
      run.file=Probe.prepare(dir);
      run.splitConfig=Probe.segmented(run.file);
      var master=run.file.resolveSibling("master.xml").toRealPath();
      var part=run.file.resolveSibling("first.xml").toRealPath();
      var parts=ProjectLinks.validate(run.splitConfig,part);
      var links=new ProjectLinks();
      ok(parts.contains(master) && links.remember(run.splitConfig,parts) &&
          new ProjectLinks().automatic(part).equals(run.splitConfig) &&
          new ProjectLinks().automatic(master).equals(run.splitConfig),"project links include nested fragments");
      ok(ProjectLinks.validate(run.splitConfig,run.file).isEmpty(),"unrelated XML rejected");
      Path alternate=run.splitConfig.resolveSibling("alternate.xml");
      ok(links.remember(alternate,Set.of(part)) && new ProjectLinks().automatic(part)==null &&
          new ProjectLinks().choices(part).size()==2,"ambiguous association waits for choice");
      ok(links.forget(alternate) && links.pause(run.splitConfig) && new ProjectLinks().automatic(master)==null &&
          links.remember(run.splitConfig,Set.of(master)) && new ProjectLinks().choices(part).isEmpty() &&
          links.forget(run.splitConfig) && new ProjectLinks().choices(master).isEmpty(),"paused, changed and forgotten associations");
      run.transitionTo(NativeRun.Phase.MULTI);
      plugin.test=run;
      var editors=new LinkedHashMap<java.net.URI,WSEditor>();
      var opened=new ArrayList<String>();
      var closed=new ArrayList<String>();
      WSEditor[] active={null};
      for(String name:List.of("first.xml","second.xml","Deux-temoins.xml","author-5.xml","author-10.xml")) {
        var path=run.file.resolveSibling(name);
        if(name.startsWith("author-"))Probe.large(run.file,name.equals("author-5.xml")?5:10);
        var url=path.toUri().toURL();
        var doc=new PlainDocument();
        doc.insertString(0,Files.readString(path),null);
        int[] cursor={0};
        var page=mock(WSTextEditorPage.class,(key,args)->switch(key) {
          case "getDocument" -> doc;
          case "getCaretOffset" -> cursor[0];
          case "setCaretPosition" -> { cursor[0]=(int)args[0]; yield null; }
          default -> null;
        });
        var source=Files.readString(path);
        var controller=authorController(source);
        if(name.startsWith("author-"))Files.delete(path);
        var rich=mock(WSAuthorEditorPage.class,(key,args)->switch(key) {
          case "getDocumentController" -> controller;
          case "getCaretOffset" -> cursor[0];
          case "setCaretPosition" -> { cursor[0]=(int)args[0]; yield null; }
          default -> null;
        });
        boolean[] authorMode={false};
        editors.put(path.toUri(),mock(WSEditor.class,(key,args)->switch(key) {
          case "getEditorLocation" -> url;
          case "getCurrentPage" -> authorMode[0]?rich:page;
          case "getCurrentPageID" -> authorMode[0]?PAGE_AUTHOR:PAGE_TEXT;
          case "changePage" -> { authorMode[0]=PAGE_AUTHOR.equals(args[0]); cursor[0]=0; yield null; }
          case "createContentReader" -> new StringReader(source);
          default -> null;
        }));
      }
      plugin.workspace=mock(StandalonePluginWorkspace.class,(key,args)->switch(key) {
        case "getCurrentEditorAccess" -> active[0];
        case "open","close" -> {
          var uri=java.net.URI.create(args[0].toString());
          if(!editors.containsKey(uri)) throw new AssertionError(uri);
          if(key.equals("open")) active[0]=editors.get(uri);
          (key.equals("open")?opened:closed).add(Path.of(uri).getFileName().toString());
          yield true;
        }
        default -> null;
      });
      var first=run.file.resolveSibling("first.xml");
      plugin.sessions.put(first,run.splitConfig);
      plugin.workspace.open(first.toUri().toURL());
      for(int i=0;i<240;i++) {
        SwingUtilities.invokeAndWait(()->{
          try {run.multi();} catch(Exception e){throw new RuntimeException(e);}
        });
        if(run.phase==NativeRun.Phase.WAIT_FOR_EDITOR) break;
        Thread.sleep(40);
      }
      String report=run.withMeasurements("{\"stage\":\"final\"}");
      ok(!run.automatic && Json.parse(report) instanceof Map<?,?> m &&
          m.get("multiFile") instanceof Map<?,?> metrics && metrics.get("capture10Ms")!=null &&
          metrics.get("capture5Ms")!=null && metrics.get("imageHashes").toString().equals("42"),
          "interactive multi-file report");
      run.automatic=true;
      ok(report.equals(run.withMeasurements("{\"stage\":\"final\"}")),"same automated report");
      ok(run.step==14 && run.measured==2 && run.captureMs[0]>=0 && run.captureMs[1]>=0 && opened.equals(List.of("first.xml","second.xml","first.xml","second.xml","first.xml","author-5.xml","author-10.xml","Deux-temoins.xml"))
          && closed.equals(List.of("first.xml","second.xml","author-5.xml","author-10.xml")) && plugin.sessions.isEmpty(),
          "XInclude editor round trip, 14 checks Text and Author, two segments A/B, cleanup "+opened+" "+closed+" "+run.step);
      SwingUtilities.invokeAndWait(()->{
        active[0]=editors.get(first.toUri());
        plugin.activate(run.splitConfig);
        var second=first.resolveSibling("second.xml");
        ok(run.splitConfig.equals(plugin.sessions.get(second)), "included tabs share project");
        active[0]=editors.get(second.toUri());
        plugin.poll();
        ok(second.equals(plugin.file),"direct tab switch without image click");
      });
    } finally {
      SwingUtilities.invokeAndWait(()->plugin.applicationClosing());
      try(var paths=Files.walk(dir)){
        for(var path:paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
      }
    }
  }

  // The SDK controller here returns precomputed nodes. Report the cost separately from desktop data.
  static void measureCapture() throws Exception {
    for(int mb:new int[]{1,5,10}){
      String xml="<TEI xmlns='http://www.tei-c.org/ns/1.0'><text><body><p>"+
          ("<lb edRef='#A'/>"+"x".repeat(240)).repeat(mb*4096)+"</p></body></text></TEI>";
      var ctrl=authorController(xml);
      var p=mock(WSAuthorEditorPage.class,(k,a)->k.equals("getDocumentController")?ctrl:null);
      var ed=mock(WSEditor.class,(k,a)->k.equals("createContentReader")?new StringReader(xml):null);
      SwingUtilities.invokeAndWait(()->{
        try{
          long start=System.nanoTime();
          var live=OxygenExtension.content(ed,p);
          var marks=OxygenExtension.author(p);
          long ms=(System.nanoTime()-start)/1_000_000;
          ok(xml.equals(live)&&marks.size()==4096*mb,"SDK simulated Author MiB="+mb+" captureMs="+ms);
        }catch(Exception e){throw new RuntimeException(e);}
      });
    }
    ok(OxygenExtension.quietMillis(1,1)==260 && OxygenExtension.quietMillis(5000000,1)==800
        && OxygenExtension.quietMillis(10000000,1)==1200 && OxygenExtension.quietMillis(1,900)==2000,
        "Author snapshot backoff");
    Path f=Files.createTempFile("delta", ".json");
    try{
      Files.writeString(f,"abc");
      var first=Delta.inspect(f,null);
      ok(first==Delta.inspect(f,first),"unchanged file reuses digest");
      Files.writeString(f,"def");
      Files.setLastModifiedTime(f,java.nio.file.attribute.FileTime.fromMillis(first.stamp().modified().toMillis()+10000));
      var edited=Delta.inspect(f,first);
      ok(!edited.digest().equals(first.digest()),"same size, different timestamp");
      Files.writeString(f,"expanded");
      Files.setLastModifiedTime(f,edited.stamp().modified());
      ok(!Delta.inspect(f,edited).digest().equals(edited.digest()),"same timestamp, new size");
    }finally{Files.deleteIfExists(f);}
  }

  public static void main(String[] args) throws Exception {
    measureCapture();
    exerciseFragments();
    try {
      SwingUtilities.invokeAndWait(
          () -> {
            try {
              setup();
            } catch (Exception e) {
              throw new RuntimeException(e);
            }
          });
      SwingUtilities.invokeAndWait(Host::closeAndResume);
      await();
      SwingUtilities.invokeAndWait(Host::restartWithProject);
      await();
      SwingUtilities.invokeAndWait(()->ok(ext.sessions.get(file)!=null &&
          visible.contains("VariansWitness1"), "automatic resume after restart"));
      var missing=file.resolveSibling("missing-editor-33.xml").toUri().toURL();
      SwingUtilities.invokeAndWait(()->{
        var original=editor;
        editor=mock(WSEditor.class,(k,a)->switch(k){
          case "getCurrentPage" -> author;
          case "getEditorLocation" -> missing;
          default -> null;
        });
        for(int i=0;i<15;i++) ext.poll();
        editor=original;
        ext.poll();
      });
      await();
      SwingUtilities.invokeAndWait(()->{
        ok(ext.policy.report().lines().filter(x->x.endsWith("READ_FAILED")).count()==1,
            "single event on repeated editor failure");
        ok(ext.reading!=null && ext.file.equals(file),"automatic return to editor A");
      });
      SwingUtilities.invokeAndWait(()->{
        var failure=new IOException("index temporarily unavailable");
        for(long delay:new long[]{1000,2000,4000,8000,16000,30000,30000}) {
          long start=System.currentTimeMillis();
          ext.problem(failure);
          ok(ext.due>=start+delay && ext.due<=System.currentTimeMillis()+delay,
              "retry delay "+delay);
        }
        ok(ext.policy.report().lines().filter(x->x.endsWith("READ_FAILED")).count()==2,
            "single event on repeated indexing failure");
        ext.dirty();
        ext.problem(failure);
        ok(ext.due<=System.currentTimeMillis()+1000,"dirty resets delay");
      });
      await();
      SwingUtilities.invokeAndWait(()->{
        ok(ext.reading!=null && ext.due==0,"index recovered without manual refresh");
      });
      SwingUtilities.invokeAndWait(
          () -> {
            ok(ext.reading.frame("A", ext.last).label().equals("p::1"), "Text vers pivot");
            var panel = ext.panels().get(0);
            panel.follow.doClick();
            String previous = panel.status.getText();
            caret = xml.indexOf("gamma");
            ext.poll();
            ok(
                previous.equals(panel.status.getText())
                    && ext.reading.frame("A", ext.last).label().equals("p::3"),
                "gel indépendant");
            panel.follow.doClick();
            ok(panel.status.getText().equals("p::3"), "reprise du suivi");
            ext.navigate(xml.indexOf("<lb edRef"));
            ok(caret == xml.indexOf("<lb edRef"), "image vers Text");
            current = author;
            caret = 22;
            ext.poll();
          });
      await();
      SwingUtilities.invokeAndWait(
          () -> {
            ok(
                ext.reading.author && ext.reading.frame("A", ext.last).label().equals("p::1"),
                "Author vers pivot");
            ext.navigate(xml.lastIndexOf("<lb edRef"));
            ok(caret == 37, "image vers Author");
            ext.poll();
            ok(
                ext.reading.frame("B", ext.last).label().equals("B2"),
                "Author changement de folio B");
            current = text;
            caret = xml.indexOf("beta");
            ext.poll();
          });
      await();
      SwingUtilities.invokeAndWait(
          () -> {
            ok(
                !ext.reading.author && ext.reading.frame("A", ext.last).label().equals("p::2"),
                "retour Text");
            try {
              document.insertString(0, "<!-- modifié -->", null);
            } catch (Exception e) {
              throw new RuntimeException(e);
            }
            caret += 16;
          });
      await();
      SwingUtilities.invokeAndWait(
          () -> {
            ok(ext.reading.source.startsWith("<!-- modifié -->"), "modification en mémoire");
            ok(!ext.reading.incremental, "reconstruction après changement structurel");
            try {
              document.insertString(ext.reading.source.indexOf("beta") + 1, "ajout", null);
            } catch (Exception e) {
              throw new RuntimeException(e);
            }
          });
      await();
      SwingUtilities.invokeAndWait(
          () -> {
            ok(
                ext.reading.incremental && ext.reading.source.contains("bajouteta"),
                "modification textuelle incrémentale");
            graphical();
          });
      ok(Files.readString(file).equals(xml), "aucune écriture TEI");
      var part = Path.of("exemple-02/part.xml").toRealPath();
      var live = Files.readString(part).replace("beta", "motInséré");
      var read = new Reading(part, part.resolveSibling("project.xml"), live, null);
      int b = read.toXml(live.indexOf("motInséré"));
      ok(read.frame("B", b).gap(), "lacune dans une partie active");
      ok(read.toEditor(b) == live.indexOf("motInséré"), "position dans la partie modifiée");
      boolean refused = false;
      try {
        new Reading(file, null, xml, List.of());
      } catch (IllegalArgumentException ex) {
        refused = true;
      }
      ok(refused, "jalons Author incohérents refusés");
    } finally {
      if (ext != null) SwingUtilities.invokeAndWait(() -> ext.applicationClosing());
    }
  }
}
