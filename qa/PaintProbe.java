// SPDX-License-Identifier: Apache-2.0
package varians;

import java.util.*;
import java.util.List;

/**
 * Times navigation until every participating panel has painted the requested position. This
 * measures Swing rendering, not monitor presentation latency.
 */
final class PaintProbe {
  final List<WitnessPanel> panels;
  final long[] times;
  final int target;
  long start;

  PaintProbe(List<WitnessPanel> panels, int target) {
    this.panels = List.copyOf(panels);
    this.target = target;
    times = new long[panels.size()];
  }

  void arm() {
    Arrays.fill(times, 0);
    for (int i = 0; i < times.length; i++) {
      int index = i;
      var pic = panels.get(i).picture;
      pic.afterPaint =
          () -> {
            if (times[index] == 0
                && pic.image != null
                && pic.regions.stream().anyMatch(region -> region.position() == target))
              times[index] = Math.max(1, System.nanoTime() - start);
          };
    }
    start = System.nanoTime();
  }

  boolean complete() {
    return times.length > 0 && Arrays.stream(times).allMatch(v -> v > 0);
  }

  void clear() {
    for (var panel : panels) panel.picture.afterPaint = null;
  }

  void record(StringBuilder log, String mode, int round) {
    if (!complete()) throw new IllegalStateException("Rendu incomplet");
    long used = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
    for (int i = 0; i < times.length; i++)
      log.append(mode)
          .append(';')
          .append(round)
          .append(';')
          .append(i + 1)
          .append(';')
          .append(panels.get(i).slot + 1)
          .append(';')
          .append(times[i])
          .append(';')
          .append(used)
          .append('\n');
  }
}
