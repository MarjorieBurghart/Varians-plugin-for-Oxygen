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
    } catch (ClassNotFoundException e) {
      if (!args[0].equals("absent") || !"varians.OxygenExtension".equals(e.getMessage())) throw e;
    }
  }
}
