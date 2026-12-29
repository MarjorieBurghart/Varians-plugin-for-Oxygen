// SPDX-License-Identifier: Apache-2.0
import ro.sync.exml.plugin.workspace.WorkspaceAccessPluginExtension;
class Load {
  public static void main(String[] args) throws Exception {
    try {
      Class<?> c = Class.forName("varians.OxygenExtension");
      if (!WorkspaceAccessPluginExtension.class.isAssignableFrom(c)) throw new AssertionError();
      var v = Class.forName("varians.Safety").getDeclaredField("VERSION");
      v.setAccessible(true);
      if (!args[0].equals(v.get(null))) throw new AssertionError("Wrong binary");
      if ("0.37.0".equals(args[0])) {
        for (String name : "NativeRun NativeDrag Probe RunJournal RunBundle AutoRun AutoCheck PaintProbe RecipeExtension Inspect ProjectEdit".split(" ")) {
          try {
            Class.forName("varians."+name,false,c.getClassLoader());
            throw new AssertionError("Unexpected class "+name);
          } catch (ClassNotFoundException expected) { }
        }
        if (c.getResource("/varians/demo/A1.png")!=null) throw new AssertionError("Embedded demo");
        System.out.println("OK production isolated from QA and unused classes");
      }
    } catch (ClassNotFoundException e) {
      if (!args[0].equals("absent") || !"varians.OxygenExtension".equals(e.getMessage())) throw e;
    }
  }
}
