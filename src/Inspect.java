// SPDX-License-Identifier: Apache-2.0
package varians;

import java.nio.file.*;
import java.util.*;

/** Read-only diagnostic utility. */
public class Inspect {
  public static void main(String[] args) throws Exception {
    if (args.length != 3 || !Set.of("project", "tei").contains(args[0]))
      throw new IllegalArgumentException("project|tei fichier passage");
    var file = Path.of(args[1]);
    var project = args[0].equals("tei") ? new Project(file, "", List.of()) : Project.read(file);
    var assembly=Assembly.open(project.edition());
    String xml = assembly.xml();
    int offset = xml.indexOf(args[2]);
    if (offset < 0 || args[2].isEmpty() || offset != xml.lastIndexOf(args[2]))
      throw new IllegalArgumentException("Choisir un passage unique de la source");
    var plan=new Segments(args[0].equals("tei") ? null : file,project,assembly);
    var sync = args[0].equals("tei") ? new Sync(project, xml)
        : Sync.select(file,xml,assembly,plan,plan.owner(assembly.origin(offset).file()),false);
    sync.warnings().forEach(System.err::println);
    System.out.println("Lacunes " + sync.lacunae(offset));
    System.out.println("Position UTF-16 " + offset);
    sync.pages(offset).forEach((w, target) -> System.out.println(w + " " + target));
    sync.lines(offset).forEach(System.out::println);
  }
}
