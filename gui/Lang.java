// SPDX-License-Identifier: Apache-2.0
package varians;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.prefs.Preferences;
import javax.swing.*;
import org.w3c.dom.Element;

/** Only resources in the plugin JAR are read. Project data cannot override UI labels. */
final class Lang {
  static final List<String> codes = List.of("fr","en","cs","de","it","ja","ru");
  static final Map<String,Map<String,String>> catalogs = new LinkedHashMap<>();
  static final Map<String,String> names = new LinkedHashMap<>();
  static final String current;
  static {
    for (String code : codes) {
      try (var stream = Lang.class.getResourceAsStream("/varians/i18n/"+code+".xml")) {
        var root = Project.parse(new String(stream.readAllBytes(),StandardCharsets.UTF_8)).getDocumentElement();
        if (!code.equals(root.getAttribute("lang"))) throw new IllegalArgumentException(code);
        var map = new HashMap<String,String>();
        for (Element e : Project.children(root,"string")) {
          String key = e.getAttribute("key");
          if (e.getTextContent().isBlank() || map.put(key,e.getTextContent())!=null)
            throw new IllegalArgumentException(key);
        }
        catalogs.put(code,Map.copyOf(map));
        names.put(code,root.getAttribute("label"));
      } catch (Exception e) {
        if (code.equals("fr")) throw new ExceptionInInitializerError(e);
      }
    }
    String code = Locale.getDefault(Locale.Category.DISPLAY).getLanguage();
    try { code = prefs().get("uiLanguage",code); } catch (SecurityException ignored) {}
    current = catalogs.containsKey(code) ? code : "fr";
  }

  private static Preferences prefs() {
    return Preferences.userRoot().node(DisplayPrefs.ROOT);
  }

  static String text(String code,String key) {
    var fallback = catalogs.get("fr");
    return catalogs.getOrDefault(code,fallback).getOrDefault(key,fallback.getOrDefault(key,key));
  }

  static String t(String key) { return text(current,key); }

  static JDialog help(java.awt.Component parent) {
    var d = new JDialog(SwingUtilities.getWindowAncestor(parent), "Varians · " + t("menu.help"));
    d.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
    String content = String.join("\n\n", t("oxygen.tech.start"), t("oxygen.tech.navigate"), t("oxygen.tech.check"));
    for (String id : List.of("active","follow","diagnose"))
      content = content.replace("{"+id+"}",t("oxygen."+id));
    var body = new JTextArea(content,13,39);
    body.setEditable(false);
    body.setLineWrap(true);
    body.setWrapStyleWord(true);
    body.setMargin(new java.awt.Insets(12,12,12,12));
    body.setCaretPosition(0);
    body.getAccessibleContext().setAccessibleName(t("menu.help"));
    d.add(new JScrollPane(body));
    var close = new JButton(t("common.close"));
    close.addActionListener(event -> d.dispose());
    var buttons = new JPanel();
    buttons.add(close);
    d.add(buttons,java.awt.BorderLayout.SOUTH);
    d.getRootPane().setDefaultButton(close);
    d.getRootPane().registerKeyboardAction(e -> d.dispose(),KeyStroke.getKeyStroke("ESCAPE"),JComponent.WHEN_IN_FOCUSED_WINDOW);
    d.pack();
    d.setLocationRelativeTo(parent);
    return d;
  }

  static void menu(JMenu host) {
    var menu = new JMenu(t("viewer.language"));
    var group = new ButtonGroup();
    for (String code : names.keySet()) {
      var item = new JRadioButtonMenuItem(names.get(code),code.equals(current));
      group.add(item);
      menu.add(item);
      item.addActionListener(event -> {
        try {
          prefs().put("uiLanguage",code);
          prefs().flush();
          JOptionPane.showMessageDialog(host,text(code,"oxygen.restart"));
        } catch (Exception failure) {
          JOptionPane.showMessageDialog(host,failure.toString(),"Varians",JOptionPane.ERROR_MESSAGE);
        }
      });
    }
    host.add(menu);
  }
}
