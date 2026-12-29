// SPDX-License-Identifier: Apache-2.0
package varians;

import static varians.Project.*;
import java.nio.file.*;
import java.util.*;

/** One immutable selection per document. Offsets always refer to the full assembly. */
final class Segments {
  final Path master;
  final Map<Path,Path> owners = new LinkedHashMap<>();
  final Map<Path,Project> projects = new LinkedHashMap<>();
  final List<String> notes = new ArrayList<>();

  Segments(Path config, Project project, Assembly assembly) throws Exception {
    master = project.edition().toRealPath();
    owners.put(master,master);
    projects.put(master,project);
    if (config == null) return;
    var doc = parse(Safety.text(config,Safety.XML_BYTES));
    Map<String,String> overrides = new LinkedHashMap<>();
    for (var group : children(doc.getDocumentElement(),"parts"))
      for (var part : children(group,"part")) {
        String name=a(part,"name").strip(), base=a(part,"base").strip();
        if (name.isEmpty() || base.isEmpty()) notes.add("incomplete_part · "+name);
        else if (overrides.putIfAbsent(name,base)!=null) notes.add("duplicate_part · "+name);
      }
    var ids = new HashSet<String>();
    for (var w:project.witnesses()) ids.add(w.id());
    Path root = config.toAbsolutePath().getParent().resolve("alignments");
    var seen = new HashSet<String>();
    for (var entry:assembly.parents().entrySet()) {
      if (Thread.interrupted()) throw new InterruptedException();
      Path file=entry.getKey();
      owners.put(file,owners.get(entry.getValue()));
      String name=file.getFileName().toString();
      if (name.lastIndexOf('.')>0) name=name.substring(0,name.lastIndexOf('.'));
      if (name.equals(".") || name.equals("..")) continue;
      Path dir=root.resolve(name);
      boolean exists=Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS) && !Files.isSymbolicLink(root);
      if (!seen.add(name)) {
        if (exists) notes.add("duplicate_name · "+name+" · "+file);
        continue;
      }
      if (!exists) continue;
      var alignments=new HashMap<String,Path>();
      boolean separate=false;
      try (var entries=Files.newDirectoryStream(dir,"*.json")) {
        for (Path json:entries) {
          if (!Files.isRegularFile(json,LinkOption.NOFOLLOW_LINKS)) continue;
          String filename=json.getFileName().toString();
          String id=filename.substring(0,filename.length()-5);
          separate=true;
          if (!ids.contains(id)) notes.add("unknown_witness · "+name+" · "+id);
          else alignments.put(id,json);
        }
      } catch (java.io.IOException | DirectoryIteratorException failure) {
        notes.add("alignment_folder_unreadable · "+name);
        separate=true;
        alignments.clear();
      }
      if (!separate) continue;
      String base=overrides.getOrDefault(name,project.base());
      if (!ids.contains(base)) {
        notes.add("unknown_base · "+name+" · "+base);
        base=project.base();
      }
      if (!alignments.containsKey(base)) notes.add("no_base_alignment · "+name+" · "+base);
      var witnesses=new ArrayList<Witness>();
      for (var w:project.witnesses())
        witnesses.add(new Witness(w.id(),w.label(),alignments.get(w.id()),w.type(),
            w.manifest(),w.images(),w.siglum()));
      owners.put(file,file);
      projects.put(file,new Project(project.edition(),base,witnesses));
    }
    for (String name:overrides.keySet())
      if (!seen.contains(name)) notes.add("unknown_part · "+name);
  }

  Path owner(Path file) { return owners.getOrDefault(file,master); }
  boolean split() { return projects.size()>1; }
}
