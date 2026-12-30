// SPDX-License-Identifier: Apache-2.0
package varians;

import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** Shared ceilings for individual resources. The host also owns memory outside these caches. */
final class Safety {
  static final String VERSION = "0.42.0";
  static final int XML_BYTES = 64_000_000;
  static final int XML_CHARS = 32_000_000;
  static final int ALIGNMENT_BYTES = 64_000_000;
  static final int MANIFEST_BYTES = 32_000_000;
  static final int REPORT_BYTES = 1_000_000;
  static final int MAX_INCLUDES = 2000, MAX_DEPTH = 32, JSON_DEPTH = 100;
  static final int MAX_PIXELS = 80_000_000;
  static final int CONNECT_MS = 12_000, READ_MS = 20_000;
  static final int IMAGE_QUEUE = 128;
  static final long IMAGE_CACHE = Math.min(96L << 20, Runtime.getRuntime().maxMemory() / 8);
  static final long TILE_CACHE = Math.min(48L << 20, Runtime.getRuntime().maxMemory() / 12);

  private Safety() {}

  /** Cap the read itself even when a synchronized file grows after the size check. */
  static String text(Path file, int maximum) throws IOException {
    if (Files.size(file) > maximum) throw new IOException(Lang.t("oxygen.detail.fileLarge"));
    try (InputStream input = Files.newInputStream(file)) {
      byte[] bytes = input.readNBytes(maximum + 1);
      if (bytes.length > maximum) throw new IOException(Lang.t("oxygen.detail.fileLarge"));
      return StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString();
    }
  }

  static void flush(Path path) throws IOException {
    try (var channel =
        FileChannel.open(path, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
      channel.force(true);
    }
  }
}
