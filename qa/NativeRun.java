// SPDX-License-Identifier: Apache-2.0
package varians;

import static ro.sync.exml.editor.EditorPageConstants.*;

import java.awt.*;
import java.awt.event.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import javax.swing.*;
import ro.sync.exml.workspace.api.editor.WSEditor;
import ro.sync.exml.workspace.api.editor.page.author.WSAuthorEditorPage;
import ro.sync.exml.workspace.api.editor.page.text.WSTextEditorPage;

/** Opt-in test, confined to a clean copy of the bundled demonstration. */
final class NativeRun {
  static final String DEMO = "95eb392a579af8fa2e8fc3e76ac84775d65c4ed64cb3f10162b965aa5186cfe7";
  final RecipeExtension host;
  final javax.swing.Timer timer = new javax.swing.Timer(180, e -> tick());
  final StringBuilder log =
      new StringBuilder("Varians pour Oxygen 0.42.0\n" + Instant.now() + "\n");
  final String[] modes = {PAGE_TEXT, PAGE_AUTHOR};
  WSEditor editor;
  GraphicsDevice[] devices;

  Window main;
  boolean requested;
  boolean automatic;
  NativeDrag drag;

  /** Stable report codes are independent of declaration order and UI language. */
  enum Phase {
    CHECK_RETURN(-5),
    CHECK_DETACH(-4),
    WAIT_FOR_EDITOR(-3),
    SHOW_VIEW(-2),
    WAIT_FOR_VIEW(-1),
    CHANGE_MODE(0),
    POSITION_PANEL(1),
    CHECK_SECOND_IMAGE(2),
    CHECK_XML_CLICK(3),
    CHECK_FIRST_IMAGE(4),
    OPEN_GROUP(5),
    MEASURE_GROUP(6),
    CHECK_GROUP_RETURN(7),
    DRAG_TAB(8),
    CHECK_MANUAL_ZOOM(9),
    CHECK_NARROW(10),
    CHECK_RESTORED(11),
    CHECK_PAGE(12),
    CHECK_LINES(13),
    RETURN_GROUP(14), MULTI(15);
    final int reportCode;

    Phase(int reportCode) {
      this.reportCode = reportCode;
    }

    boolean isViewCheck() {
      return switch (this) {
        case CHECK_RETURN, CHECK_DETACH, SHOW_VIEW, WAIT_FOR_VIEW -> true;
        default -> false;
      };
    }

    boolean isSizingCheck() {
      return switch (this) {
        case CHECK_NARROW, CHECK_RESTORED, CHECK_PAGE, CHECK_LINES -> true;
        default -> false;
      };
    }
  }

  Phase phase = Phase.CHANGE_MODE;
  int mode, screen, ticks, success;
  JDialog window;
  WitnessPanel panel;
  Path file, exportDir;
  RunJournal journal;
  java.util.List<RunJournal.Screen> setup = java.util.List.of();
  String failure = "";
  final AutoCheck audit = new AutoCheck();
  JDialog returning;
  WitnessPanel returningPanel;
  final ArrayList<JDialog> groupWindows = new ArrayList<>();

  void checkpoint(String label) {
    if (journal == null) return;
    String data =
        RunBundle.encode(
            Probe.id(file.getParent()),
            log.toString(),
            measurements.toString(),
            drag == null ? "" : drag.trace.toString(),
            "",
            requested,
            net != null);
    journal.record(audit.decorate(RunJournal.describe(data, setup, label)));
  }

  void checkScreens() {
    RunJournal.stable(
        setup,
        RunJournal.screens(GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()));
  }

  NativeRun(RecipeExtension host) {
    this.host = host;
  }

  int view, round;
  static final int ROUNDS = 10;
  final ArrayList<DockSlot> owned = new ArrayList<>();
  final StringBuilder measurements =
      new StringBuilder("mode;cycle;ecran;vue;delai_ns;tas_utilise_octets\n");
  PaintProbe probe;

  DockSlot slot(int n) {
    return host.slots.get(OxygenExtension.PREFIX + n);
  }

  void release() {
    if (probe != null) {
      probe.clear();
      probe = null;
    }
    for (var slot : owned) slot.attach();
    owned.clear();
    window = null;
  }

  void detach(DockSlot slot, int screen) {
    if (!slot.attached()) throw new IllegalStateException("Rattacher la vue " + slot.number);
    owned.add(slot);
    slot.open(devices[screen].getDefaultConfiguration());
  }

  void prepare(DockSlot s) {
    s.panel.follow.setSelected(true);
    s.panel.witness.setSelectedItem("B");
    s.panel.picture.fit();
  }

  /**
   * Measure simultaneous updates before exercising the shared reattachment command. Use two panels
   * even on a single monitor.
   */
  void advanceGroup(Reading reading) throws Exception {
    if (phase == Phase.RETURN_GROUP) {
      for (int i = 0; i < owned.size(); i++) {
        var s = owned.get(i);
        if (s.dialog == null) throw new IllegalStateException("Groupe interrompu");
        if (!s.on(devices[i % devices.length]) || !AutoCheck.fits(s.panel.picture)) return;
      }
      for (var s : owned) groupWindows.add(s.dialog);
      host.reattach(java.util.List.copyOf(owned));
      transitionTo(Phase.CHECK_GROUP_RETURN);
      return;
    }
    if (phase == Phase.CHECK_GROUP_RETURN) {
      for (int i = 0; i < owned.size(); i++) {
        var s = owned.get(i);
        if (groupWindows.get(i).isDisplayable()
            || slot(i + 1) != s
            || !AutoCheck.returned(s, s.panel)
            || !s.panel.picture.automatic) return;
      }
      audit
          .trace
          .append("groupe ")
          .append(modes[mode])
          .append(' ')
          .append(owned.size())
          .append('\n');
      groupWindows.clear();
      owned.clear();
      screen = 0;
      if (++mode < modes.length) {
        var s = slot(visible.length);
        detach(s, 0);
        window = s.dialog;
        panel = s.panel;
        transitionTo(Phase.CHANGE_MODE);
        return;
      }
      Probe.check(file.getParent());
      checkpoint("Mesures et rattachements terminés");
      if (requested) {
        transitionTo(Phase.DRAG_TAB);
        drag = new NativeDrag(this, main);
        drag.start();
        return;
      }
      completeRun();
      return;
    }
    if (phase == Phase.OPEN_GROUP) {
      release();
      round = 0;
      for (int i = 0; i < devices.length; i++) {
        var s = slot(i + 1);
        prepare(s);
        s.panel.lines.doClick(0);
        detach(s, i);
      }
      transitionTo(Phase.MEASURE_GROUP);
      return;
    }
    for (int i = 0; i < devices.length; i++) {
      var s = owned.get(i);
      if (s.dialog == null) throw new IllegalStateException("Fenêtre fermée");
      if (!s.on(devices[i]) || s.panel.picture.image == null) return;
    }
    if (probe != null) {
      if (!probe.complete() || host.page.getCaretOffset() != reading.toEditor(probe.target)) return;
      for (var s : owned)
        if (!AutoCheck.fits(s.panel.picture))
          throw new IllegalStateException("Recadrage simultané");
      probe.record(measurements, modes[mode], round);
      probe.clear();
      probe = null;
    }
    if (round == ROUNDS) {
      checkpoint("Fin des cycles simultanés " + modes[mode]);
      if (owned.size() == 1) {
        var extra = slot(2);
        prepare(extra);
        extra.panel.lines.doClick(0);
        detach(extra, 0);
      }
      transitionTo(Phase.RETURN_GROUP);
      return;
    }
    int target = mark(reading, (++round % 2 == 1) ? "BL0" : "BL3");
    probe = new PaintProbe(owned.stream().map(s -> s.panel).toList(), target);
    probe.arm();
    host.navigate(target);
    transitionTo(Phase.MEASURE_GROUP);
  }

  final boolean[] visible = new boolean[OxygenExtension.COUNT];
  boolean snapshot;
  java.util.concurrent.CompletableFuture<String> net;

  void start() {
    var choice =
        JOptionPane.showOptionDialog(
            null,
            Lang.t("oxygen.msg.extended") + "\n" + Lang.t("oxygen.msg.testIntro") + "\n" + Lang.t("oxygen.msg.testWarning") + "\n" + Lang.t("oxygen.msg.testWeb"),
            "Varians · 0.42.0",
            JOptionPane.DEFAULT_OPTION,
            JOptionPane.QUESTION_MESSAGE,
            null,
            new String[] {
              Lang.t("oxygen.local"),
              Lang.t("oxygen.https"),
              Lang.t("oxygen.drag"),
              Lang.t("oxygen.full"),
              Lang.t("common.cancel")
            },
            Lang.t("oxygen.local"));
    begin(choice);
  }

  void begin(int choice) {
    if (automatic && choice != 0) throw new IllegalArgumentException();
    requested = choice == 2 || choice == 3;
    if (choice == 3) {
      var folder = new JFileChooser();
      folder.setDialogTitle(
          Lang.t("oxygen.msg.export"));
      folder.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
      if (folder.showDialog(main, Lang.t("oxygen.msg.chooseFolder")) != JFileChooser.APPROVE_OPTION) {
        host.test = null;
        return;
      }
      exportDir = folder.getSelectedFile().toPath();
    }
    if (requested
        && JOptionPane.showConfirmDialog(
                main,
                Lang.t("oxygen.msg.mouse") + "\n" + Lang.t("oxygen.msg.mouseHelp"),
                Lang.t("oxygen.msg.dragTitle"),
                JOptionPane.OK_CANCEL_OPTION)
            != JOptionPane.OK_OPTION) {
      host.test = null;
      return;
    }
    if (choice < 0 || choice > 3) {
      host.test = null;
      return;
    }
    try {
      if (host.slots.values().stream().anyMatch(s -> !s.attached()))
        throw new IllegalStateException("Rattacher les panneaux avant le test");
      file = Probe.prepare(Path.of(System.getProperty("user.home"), "Varians-Tests"));
      devices = GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices();
      log.append("Oxygen ")
          .append(host.workspace.getVersion())
          .append(" | écrans ")
          .append(devices.length)
          .append('\n');
      setup = RunJournal.screens(devices);
      RunJournal.validate(setup);
      journal = new RunJournal(file.getParent(), exportDir);
      if (choice == 1 || choice == 3)
        net =
            java.util.concurrent.CompletableFuture.supplyAsync(
                    () -> Probe.network(host::authorizedImage), host.images)
                .completeOnTimeout(
                    "HTTPS incomplet · délai", 90, java.util.concurrent.TimeUnit.SECONDS);
      splitConfig=Probe.segmented(file);
      Path first=file.resolveSibling("first.xml");
      host.sessions.put(first,splitConfig);
      checkpoint("XInclude");
      transitionTo(Phase.MULTI);
      if(!host.workspace.open(first.toUri().toURL())) throw new IllegalStateException("XInclude");
      timer.start();
    } catch (Exception e) {
      failure = e instanceof IllegalArgumentException ? e.getMessage() : "Préparation impossible";
      finish("INCOMPLET · préparation · " + e.getClass().getSimpleName());
    }
  }

  static int mark(Reading reading, String zone) throws Exception {
    return Reading.anchors(reading.assembledText).stream()
        .filter(xmlAnchor -> xmlAnchor.tag().facs().equals("#" + zone))
        .findFirst()
        .orElseThrow()
        .start();
  }

  /** Cycle through the registered slots, alternating the two return buttons and a close event. */
  void views() {
    if (view == visible.length) {
      var s = slot(view);
      detach(s, 0);
      window = s.dialog;
      panel = s.panel;
      transitionTo(Phase.CHANGE_MODE);
      return;
    }
    int n = view + 1;
    String id = OxygenExtension.PREFIX + n;
    if (phase == Phase.SHOW_VIEW) {
      host.workspace.showView(id, true);
      transitionTo(Phase.WAIT_FOR_VIEW);
      return;
    }
    var s = slot(n);
    if (s == null) return;
    var p = s.panel;
    if (p.reading == null || !file.equals(p.reading.file)) return;
    if (phase == Phase.WAIT_FOR_VIEW) {
      if (!host.workspace.isViewShowing(id) || !p.isShowing()) return;
      prepare(s);
      p.picture.zoom(1.25);
      detach(s, view % devices.length);
      transitionTo(Phase.CHECK_DETACH);
      return;
    }
    if (phase == Phase.CHECK_DETACH) {
      if (s.dialog == null) throw new IllegalStateException("Interruption");
      if (!s.on(devices[view % devices.length])) return;
      if (!"B".equals(p.witness.getSelectedItem()) || p.picture.factor != 1.25)
        throw new IllegalStateException("État perdu");
      returning = s.dialog;
      returningPanel = p;
      AutoCheck.back(s, view);
      host.workspace.showView(id, true);
      transitionTo(Phase.CHECK_RETURN);
      return;
    }
    if (returning.isDisplayable()
        || !AutoCheck.returned(s, returningPanel)
        || !p.isShowing()
        || !host.workspace.isViewShowing(id)) return;
    if (!"B".equals(p.witness.getSelectedItem())
        || p.picture.factor != 1.25
        || !p.follow.isSelected()) throw new IllegalStateException("État perdu au retour");
    owned.clear();
    returning = null;
    returningPanel = null;
    audit.trace.append("vue ").append(n).append(' ').append(AutoCheck.route(view)).append('\n');
    p.picture.fit();
    log.append("OK vue ")
        .append(++view)
        .append(" détachée et rattachée écran ")
        .append((view - 1) % devices.length + 1)
        .append('\n');
    if (view % 8 == 0) checkpoint("Vues vérifiées · " + view + "/32");
    transitionTo(Phase.SHOW_VIEW);
  }

  String gesture = "";

  void completeRun() {
    finish(devices.length < 2 ? "PARTIEL · un écran" : "OK · parcours multiécran");
  }

  /** Reset the timeout counter for the next asynchronous phase. */
  void transitionTo(Phase target) {
    phase = target;
    ticks = 0;
  }

  /**
   * Drive one event-thread iteration. A pending observation yields to Swing instead of blocking the
   * UI.
   */
  // Drive the actual editor asynchronously. Never close a modified document.
  final int[] route={0,1,2,3,4,5,2, 0,1,2,3,4,5,2};
  int step;
  Path splitConfig;
  final Map<Path,WSEditor> fragmentEditors=new LinkedHashMap<>();
  boolean navigating;

  final long[] captureMs={-1,-1};
  int measured;
  java.util.concurrent.CompletableFuture<Path> generated;
  Path largeFile;

  void measureLarge() throws Exception {
    int mib=measured==0?5:10;
    if(generated==null){
      generated=java.util.concurrent.CompletableFuture.supplyAsync(()->{
        try{return Probe.large(file,mib);}
        catch(Exception ex){throw new java.util.concurrent.CompletionException(ex);}
      });
      return;
    }
    if(!generated.isDone())return;
    if(largeFile==null){
      largeFile=generated.join();
      if(!host.workspace.open(largeFile.toUri().toURL())) throw new IllegalStateException("Author QA");
      ticks=0;
      return;
    }
    var ed=host.active();
    if(ed==null || !largeFile.equals(OxygenExtension.location(ed)))return;
    if(ed.isModified())throw new IllegalStateException("Modified QA file");
    if(!(ed.getCurrentPage() instanceof WSAuthorEditorPage rich)){
      if(!PAGE_AUTHOR.equals(ed.getCurrentPageID()))ed.changePage(PAGE_AUTHOR);
      return;
    }
    long start=System.nanoTime();
    String xml=OxygenExtension.content(ed,rich);
    var nodes=OxygenExtension.author(rich);
    long elapsed=(System.nanoTime()-start)/1_000_000;
    if(xml.length()<mib*1000000 || nodes.size()!=4096*mib)
      throw new IllegalStateException("Incomplete Author snapshot "+mib);
    if(ed.isModified() || ed!=host.active() || !largeFile.equals(OxygenExtension.location(ed))
        || !host.workspace.close(largeFile.toUri().toURL()))throw new IllegalStateException("QA close");
    captureMs[measured++]=elapsed;
    ticks=0;
    generated=null;
    largeFile=null;
    if(measured==2){
      transitionTo(Phase.WAIT_FOR_EDITOR);
      if(!host.workspace.open(file.toUri().toURL())) throw new IllegalStateException("Demo");
    }
  }

  void multi() throws Exception {
    if(step==route.length){measureLarge();return;}
    int line=route[step];
    Path part=file.resolveSibling(line<3?"first.xml":"second.xml");
    var current=host.active();
    if(current==null || !part.equals(OxygenExtension.location(current))) return;
    if(current.isModified()) throw new IllegalStateException("Modified");
    fragmentEditors.put(part,current);
    boolean author=step>=7;
    String modeId=author?PAGE_AUTHOR:PAGE_TEXT;
    if(author ? !(current.getCurrentPage() instanceof WSAuthorEditorPage)
              : !(current.getCurrentPage() instanceof WSTextEditorPage)) {
      if(!modeId.equals(current.getCurrentPageID())) current.changePage(modeId);
      navigating=false;
      return;
    }
    host.poll();
    var r=host.reading;
    if(r==null || !part.equals(r.file) || r.author!=author || host.page!=current.getCurrentPage()) return;
    int pos=mark(r,"BL"+line);
    int target=r.toEditor(pos);
    if(target<0) throw new IllegalStateException("Missing local anchor");
    if(!navigating) {
      navigating=true;
      host.navigate(pos);
      return;
    }
    if(host.page.getCaretOffset()!=target || r.toXml(target)!=(author?Assembly.tagEnd(r.assembledText,pos):pos)) return;
    Probe.segmentPair(r,r.toXml(target),line);
    ticks=0;
    step++;
    navigating=false;
    if(step<route.length) {
      if((line<3)!=(route[step]<3)) {
        navigating=true;
        host.navigate(mark(r,"BL"+route[step]));
      }
      return;
    }
    for(var e:fragmentEditors.entrySet())
      if(e.getValue().isModified() || !e.getKey().equals(OxygenExtension.location(e.getValue())))
        throw new IllegalStateException("Changed fragment");
    host.reset("Varians");
    for(var e:fragmentEditors.entrySet()) {
      host.sessions.remove(e.getKey());
      if(e.getValue().isModified() || !host.workspace.close(e.getKey().toUri().toURL()))
        throw new IllegalStateException("Fragment still open");
    }
    measureLarge();
  }

  void tick() {
    try {
      if (host.closed) {
        timer.stop();
        return;
      }
      try {
        checkScreens();
      } catch (Exception e) {
        failure = "Écrans modifiés · relancer la recette";
        finish("INCOMPLET · " + failure);
        return;
      }
      if (phase == Phase.DRAG_TAB) {
        try {
          if (host.active() != editor || editor.isModified())
            throw new IllegalStateException("Éditeur modifié");
          drag.step();
          if (drag.state != NativeDrag.DragStage.COMPLETE) return;
          gesture = "OK";
        } catch (Exception e) {
          gesture = "INCOMPLET · " + e.getClass().getSimpleName() + " · " + e.getMessage();
        }
        completeRun();
        return;
      }
      if (++ticks > 120) throw new IllegalStateException("Délai dépassé");
      if (phase == Phase.MULTI) { multi(); return; }
      if (phase == Phase.WAIT_FOR_EDITOR) {
        var opened = host.active();
        if (opened == null
            || !file.equals(OxygenExtension.location(opened))
            || opened.isModified()
            || !(opened.getCurrentPage() instanceof WSTextEditorPage
                || opened.getCurrentPage() instanceof WSAuthorEditorPage)) return;
        editor = opened;
        for (int i = 0; i < visible.length; i++)
          visible[i] = host.workspace.isViewShowing(OxygenExtension.PREFIX + (i + 1));
        snapshot = true;
        host.activate(null);
        transitionTo(Phase.SHOW_VIEW);
        return;
      }
      if (host.active() != editor || editor.isModified() || (window != null && !window.isShowing()))
        throw new IllegalStateException("Test interrompu");
      if (phase.isViewCheck()) {
        host.poll();
        views();
        return;
      }
      if (phase == Phase.CHANGE_MODE) {
        transitionTo(Phase.POSITION_PANEL);
        if (!modes[mode].equals(editor.getCurrentPageID())) editor.changePage(modes[mode]);
        return;
      }
      host.poll();
      var reading = host.reading;
      if (reading == null
          || !file.equals(host.file)
          || host.page != editor.getCurrentPage()
          || reading.author != (mode == 1)) return;
      if (phase == Phase.OPEN_GROUP
          || phase == Phase.MEASURE_GROUP
          || phase == Phase.CHECK_GROUP_RETURN
          || phase == Phase.RETURN_GROUP) {
        advanceGroup(reading);
        return;
      }
      advanceNavigation(reading);
    } catch (Exception e) {
      finish(
          "INCOMPLET · "
              + modes[Math.min(mode, 1)]
              + " écran "
              + (screen + 1)
              + " étape "
              + phase.reportCode
              + " · "
              + e.getClass().getSimpleName());
    }
  }

  int expected;

  /** Finish the run and restore the workspace even when a test was interrupted. */
  void finish(String result) {
    timer.stop();
    if (phase==Phase.MULTI) {
      if (splitConfig!=null) host.sessions.values().removeIf(config -> splitConfig.equals(config));
      if (fragmentEditors.containsKey(host.file)) host.reset("Varians");
      if (automatic) AutoRun.fail(exportDir,"XInclude "+step+"/14. Check the two temporary editors.");
    }
    audit.clear();
    if (drag != null) {
      drag.close();
      if (gesture.isEmpty()) gesture = "INCOMPLET";
      try {
        drag.save(gesture);
      } catch (Exception e) {
        gesture = "INCOMPLET · écriture";
      }
    }
    release();
    try {
      if (snapshot)
        for (int i = 0; i < visible.length; i++) {
          String id = OxygenExtension.PREFIX + (i + 1);
          if (!visible[i]) host.workspace.hideView(id);
          else host.workspace.showView(id, true);
        }
      if (editor != null && !editor.isModified() && file.equals(OxygenExtension.location(editor))) {
        host.sessions.remove(file);
        if (file.equals(host.file)) host.reset("Fin du test");
        if (!host.workspace.close(file.toUri().toURL()))
          log.append("Fermer la démonstration manuellement\n");
      }
    } catch (Exception e) {
      log.append("Vérifier la disposition des vues\n");
    }
    log.append(result)
        .append(" · ")
        .append(success)
        .append('/')
        .append(devices == null ? 0 : 2 * devices.length)
        .append('\n');
    if (file == null) {
      host.test = null;
      if (automatic) { AutoRun.fail(exportDir,"Demo preparation failed"); return; }
      JOptionPane.showMessageDialog(
          null,
          Lang.t("oxygen.msg.prepare") + "\n"
              + log);
      return;
    }
    try {
      Files.writeString(
          file.resolveSibling("Mesures-Oxygen-0.42.0-" + Probe.id(file.getParent()) + ".csv"),
          measurements,
          StandardOpenOption.CREATE_NEW);
    } catch (Exception e) {
      result = "INCOMPLET · enregistrement des mesures";
      log.append("Mesures indisponibles\n");
    }
    String summary;
    try {
      summary =
          result
              + (requested
                  ? "\nGlisser-déposer · " + (gesture.isEmpty() ? "non exécuté" : gesture)
                  : "")
              + "\n"
              + Probe.write(file.getParent(), "Test-Oxygen", log.toString());
    } catch (Exception e) {
      summary = "Copier ce relevé\n" + log;
    }
    checkpoint("Fin du parcours · export en attente");
    if (measured==2 && step==route.length)
      summary += "\nXInclude 14/14 · Text 7/7 · Author 7/7 · SHA-256 42/42"
          +"\nAuthor · 5 MiB "+captureMs[0]+" ms · 10 MiB "+captureMs[1]+" ms";
    final String message = summary + (failure.isEmpty() ? "" : "\n" + failure);
    if (net == null) {
      bundle(message, "");
      return;
    }
    net.whenComplete(
        (data, error) ->
            SwingUtilities.invokeLater(
                () -> {
                  if (host.closed) return;
                  String detail = error == null ? data : "HTTPS incomplet";
                  try {
                    Probe.write(file.getParent(), "Test-HTTPS", detail);
                  } catch (Exception e) {
                    detail += "\nRelevé HTTPS non enregistré";
                  }
                  bundle(message + "\n" + detail, detail);
                }));
  }

  void bundle(String message, String network) {
    String report =
        drag == null
            ? ""
            : drag.trace.toString() + (gesture.equals("OK") ? "OK" : "INCOMPLET") + "\n";
    String data =
        audit.decorate(
            RunJournal.describe(
                RunBundle.encode(
                    Probe.id(file.getParent()),
                    log.toString(),
                    measurements.toString(),
                    report,
                    network,
                    requested,
                    net != null),
                setup,
                "final"));
    final String evidence = withMeasurements(data);
    writeEvidence(message,evidence);
  }

  String withMeasurements(String data) {
    return step==route.length && measured==2
        ? "{\"multiFile\":{\"fragments\":2,\"witnesses\":3,\"checks\":14,\"text\":7,\"author\":7,\"depth\":2,\"segments\":2,\"pivots\":\"A/B\",\"imagePolicy\":true,\"imageHashes\":42,\"capture5Ms\":"+captureMs[0]+",\"capture10Ms\":"+captureMs[1]+",\"authorSamples\":"+host.authorSamples+",\"maxSnapshotMs\":"+host.peakAuthorMillis+"},"+data.substring(1) : data;
  }

  void writeEvidence(String message,String evidence) {
    java.util.concurrent.CompletableFuture.supplyAsync(
            () -> {
              String text = message;
              if (journal != null) {
                journal.pending.join();
                if (journal.fault) text += "\nUne sauvegarde intermédiaire a échoué.";
              }
              try {
                text += "\nRetour local · " + RunBundle.save(file.getParent(), evidence);
                if (journal != null)
                  try {
                    journal.local.done();
                  } catch (Exception ignored) {
                  }
              } catch (Exception e) {
                text += "\nRetour local non enregistré · " + e.getClass().getSimpleName();
              }
              if (exportDir != null) {
                try {
                  text += "\n" + Lang.t("oxygen.msg.copy") + " · " + RunBundle.save(exportDir, evidence);
                  if (journal != null && journal.copy != null)
                    try {
                      journal.copy.done();
                    } catch (Exception ignored) {
                    }
                } catch (Exception e) {
                  if (automatic) AutoRun.fail(exportDir,"Report export failed");
                  text += "\nCopie non enregistrée · " + e.getClass().getSimpleName();
                }
              }
              return text;
            })
        .thenAccept(
            text ->
                SwingUtilities.invokeLater(
                    () -> {
                      host.test = null;
                      if (!host.closed && !automatic) JOptionPane.showMessageDialog(main, text);
                    }));
  }

  /**
   * Each timer tick advances at most one navigation stage. Wait for the editor, image decoder and
   * paint callback to agree on the same target.
   */
  private void advanceNavigation(Reading reading) throws Exception {
    var config = devices[screen].getDefaultConfiguration();
    if (phase == Phase.POSITION_PANEL) {
      window.setBounds(
          DockSlot.place(config.getBounds(), Toolkit.getDefaultToolkit().getScreenInsets(config)));
      panel.follow.setSelected(true);
      panel.witness.setSelectedItem("B");
      panel.lines.doClick(0);
      audit.arm(panel, "B1", mark(reading, "BL0"));
      transitionTo(Phase.CHECK_FIRST_IMAGE);
      host.navigate(mark(reading, "BL0"));
      return;
    }
    var pic = panel.picture;
    if (phase == Phase.CHECK_FIRST_IMAGE) {
      if (pic.image == null
          || !panel.url.endsWith("B1.png")
          || pic.regions.isEmpty()
          || pic.regions.get(0).position() != mark(reading, "BL0")
          || host.page.getCaretOffset() != reading.toEditor(mark(reading, "BL0"))) return;
      if (!audit.ready()
          || ticks < 3
          || window.getGraphicsConfiguration().getDevice() != devices[screen]) return;
      audit.note(modes[mode], screen);
      audit.arm(panel, "Manuel", mark(reading, "BL0"));
      pic.zoom(1.25);
      transitionTo(Phase.CHECK_MANUAL_ZOOM);
      return;
    }
    if (phase == Phase.CHECK_MANUAL_ZOOM) {
      if (!audit.ready()) return;
      audit.note(modes[mode], screen);
      audit.arm(panel, "B2", mark(reading, "BL3"));
      transitionTo(Phase.CHECK_SECOND_IMAGE);
      host.navigate(mark(reading, "BL3"));
      return;
    }
    if (phase == Phase.CHECK_SECOND_IMAGE) {
      if (ticks < 2
          || !DockSlot.inside(config.getBounds(), window.getBounds())
          || window.getGraphicsConfiguration().getDevice() != devices[screen]
          || pic.image == null
          || !panel.url.endsWith("B2.png")
          || pic.regions.isEmpty()
          || !pic.isShowing()) return;
      var first = pic.regions.get(0);
      if (Reading.anchors(reading.assembledText).stream()
          .noneMatch(
              xmlAnchor ->
                  xmlAnchor.start() == first.position() && xmlAnchor.tag().facs().equals("#BL3")))
        return;
      if (host.page.getCaretOffset() != reading.toEditor(first.position())) return;
      if (!audit.ready()) return;
      audit.note(modes[mode], screen);
      audit.original = window.getBounds();
      audit.baseWidth = pic.getWidth();
      audit.arm(panel, "Etroit", first.position());
      window.setSize(audit.original.width - 80, audit.original.height);
      transitionTo(Phase.CHECK_NARROW);
      return;
    }
    if (phase.isSizingCheck()) {
      checkSizing(reading);
      return;
    }
    if (host.page.getCaretOffset() != reading.toEditor(expected)
        || pic.regions.isEmpty()
        || pic.regions.get(0).position() != expected) return;
    log.append("OK ")
        .append(modes[mode])
        .append(" écran ")
        .append(screen + 1)
        .append(" fenêtre ")
        .append(window.getBounds())
        .append(" échelle ")
        .append(config.getDefaultTransform().getScaleX())
        .append(" B1 → B2 → zoom → XML\n");
    success++;
    checkpoint("Navigation " + modes[mode] + " · écran " + (screen + 1));
    if (++screen < devices.length) {
      transitionTo(Phase.POSITION_PANEL);
      return;
    }
    screen = 0;
    transitionTo(Phase.OPEN_GROUP);
  }

  /**
   * Check fit after resizing, then synthesize a click on a different line to test the inverse map.
   */
  private void checkSizing(Reading reading) throws Exception {
    var pic = panel.picture;

    if (!audit.ready() || ticks < 2) return;
    if (window.getGraphicsConfiguration().getDevice() != devices[screen]
        || !panel.url.endsWith("B2.png")
        || host.page.getCaretOffset() != reading.toEditor(audit.target))
      throw new IllegalStateException("Cible modifiée");
    if (phase == Phase.CHECK_NARROW && audit.width >= audit.baseWidth) return;
    if (phase == Phase.CHECK_RESTORED && audit.width != audit.baseWidth) return;
    audit.note(modes[mode], screen);
    if (phase == Phase.CHECK_NARROW) {
      audit.arm(panel, "Retour", audit.target);
      window.setBounds(audit.original);
      transitionTo(Phase.CHECK_RESTORED);
      return;
    }
    if (phase == Phase.CHECK_RESTORED) {
      audit.arm(panel, "Page", audit.target);
      panel.page.doClick(0);
      transitionTo(Phase.CHECK_PAGE);
      return;
    }
    if (phase == Phase.CHECK_PAGE) {
      audit.arm(panel, "Lignes", audit.target);
      panel.lines.doClick(0);
      transitionTo(Phase.CHECK_LINES);
      return;
    }
    panel.page.doClick(0);
    int target = mark(reading, "BL4");
    var other =
        pic.hits.stream().filter(region -> region.position() == target).findFirst().orElseThrow();
    pic.zoom(1.1);
    var box = pic.rectangle(other);
    int x = (int) box.getCenterX(), y = (int) box.getCenterY();
    if (!pic.contains(x, y)) throw new IllegalStateException("Zone hors panneau");
    expected = other.position();
    transitionTo(Phase.CHECK_XML_CLICK);
    pic.dispatchEvent(
        new MouseEvent(
            pic, MouseEvent.MOUSE_CLICKED, System.currentTimeMillis(), 0, x, y, 1, false));
    return;
  }
}
