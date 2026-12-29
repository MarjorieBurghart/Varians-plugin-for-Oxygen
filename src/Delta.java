// SPDX-License-Identifier: Apache-2.0
package varians;

import static varians.Project.*;

import java.nio.file.*;
import java.util.*;

/** One replacement in character data, measured in Oxygen's UTF-16 offsets. */
record Delta(int boundary, int shift) {
  int move(int position) {
    return position < boundary ? position : position + shift;
  }

  /**
   * Return a shift only if the replacement stays inside safe character data. Null asks the caller
   * to rebuild all indexes. Even a one-character edit may change markup.
   */
  static Delta between(String before, String after) {
    if (before.equals(after)) return new Delta(before.length(), 0);
    int changeStart = 0, oldEnd = before.length(), newEnd = after.length();
    while (changeStart < oldEnd
        && changeStart < newEnd
        && before.charAt(changeStart) == after.charAt(changeStart)) changeStart++;
    while (oldEnd > changeStart
        && newEnd > changeStart
        && before.charAt(oldEnd - 1) == after.charAt(newEnd - 1)) {
      oldEnd--;
      newEnd--;
    }
    // Skip markup, including quoted '>', processing instructions, CDATA and comments.
    int depth = 0, textStart = 0;
    for (int i = before.indexOf('<');
        i >= 0 && i < changeStart;
        i = before.indexOf('<', textStart)) {
      if (before.startsWith("<!--", i)) textStart = before.indexOf("-->", i + 4) + 3;
      else if (before.startsWith("<![CDATA[", i)) textStart = before.indexOf("]]>", i + 9) + 3;
      else if (before.startsWith("<?", i)) textStart = before.indexOf("?>", i + 2) + 2;
      else {
        textStart = Assembly.tagEnd(before, i);
        if (before.startsWith("</", i)) depth--;
        else if (before.charAt(textStart - 2) != '/') depth++;
      }
      if (textStart > changeStart || textStart <= i) return null;
    }
    int end = before.indexOf('<', textStart);
    if (depth <= 0 || end < oldEnd) return null;
    String originalText = before.substring(textStart, end);
    String replacementText = after.substring(textStart, end + newEnd - oldEnd);
    if (originalText.contains("&")
        || replacementText.contains("&")
        || replacementText.contains("<")
        || replacementText.contains("]]>")) return null;
    if (!replacementText
        .codePoints()
        .allMatch(
            ch ->
                ch == 9
                    || ch == 10
                    || ch == 13
                    || ch >= 32 && ch <= 0xd7ff
                    || ch >= 0xe000 && ch <= 0xfffd
                    || ch >= 0x10000 && ch <= 0x10ffff)) return null;
    // A lacuna boundary is the END of the preceding tag, not the next character.
    return new Delta(oldEnd, newEnd - oldEnd);
  }

  /** Capture project inputs so the caller can invalidate an otherwise reusable reading. */
  record Stamp(long bytes,java.nio.file.attribute.FileTime modified,Object key) {}
  record Input(Stamp stamp,String digest) {}

  private static Stamp stamp(Path path)throws java.io.IOException {
    var a=Files.readAttributes(path,java.nio.file.attribute.BasicFileAttributes.class);
    return new Stamp(a.size(),a.lastModifiedTime(),a.fileKey());
  }
  static Input inspect(Path path,Input last)throws Exception {
    if(!Files.isRegularFile(path))return new Input(null,"-");
    Stamp before=stamp(path);
    if(last!=null && before.equals(last.stamp()))return last;
    String hash=FileDigest.hash(path);
    if(!before.equals(stamp(path)))throw new java.io.IOException("Concurrent update: "+path.getFileName());
    return new Input(before,hash);
  }

  static Map<Path, Input> dependencies(Path config,Map<Path,Input> previous) throws Exception {
    if (config == null) return Map.of();
    Path dir = config.toAbsolutePath().getParent();
    var paths = new LinkedHashSet<Path>();
    paths.add(config);
    for (var witness : Project.read(config).witnesses()) {
      if (witness.alignment() != null) paths.add(witness.alignment());
      if (witness.type().equals("iiif")) {
        paths.add(Bindings.cache(dir, witness.id()));
        paths.add(ImagePolicy.store(dir,witness.id()).resolve("index.json"));
        if (!witness.manifest().contains(":") && !witness.manifest().isBlank())
          paths.add(dir.resolve(witness.manifest()));
      }
    }
    var document = parse(Safety.text(config, Safety.XML_BYTES));
    for (var witnessElement :
        children(children(document.getDocumentElement(), "witnesses").get(0), "witness"))
      for (var alto : children(witnessElement, "alto"))
        for (var fileElement : children(alto, "file"))
          paths.add(dir.resolve(or(a(fileElement, "file"), a(fileElement, "path"))));
    var values = new LinkedHashMap<Path, Input>();
    for (var path : paths)
      values.put(path, inspect(path,previous.get(path)));
    return values;
  }
}
