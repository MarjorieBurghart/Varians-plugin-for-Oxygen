// SPDX-License-Identifier: Apache-2.0
package varians;

import java.util.*;

/** Read-only hints for column layouts. Never adjust links or coordinates. */
final class Alerts {
  private final Map<Sync.Line, String> reasons = new LinkedHashMap<>();
  private final List<Sync.Line> page = new ArrayList<>();
  private final List<Object> links = new ArrayList<>();

  void add(Sync.Line line, Object refs) {
    page.add(line);
    links.add(refs);
  }

  void endPage(boolean last, Map<Sync.Line, Sync.Scale> scales) {
    double[] widths =
        page.stream()
            .filter(l -> l.box() != null && scales.containsKey(l))
            .mapToDouble(l -> l.box().width() / scales.get(l).width())
            .sorted()
            .toArray();
    if (widths.length >= 8 && widths[widths.length / 2] < .47) {
      double median = widths[widths.length / 2];
      for (var l : page) {
        var sourceGrid = scales.get(l);
        var sourceBox = l.box();
        if (sourceGrid == null || sourceBox == null) continue;
        double x = sourceBox.x() / sourceGrid.width(),
            y = sourceBox.y() / sourceGrid.height(),
            w = sourceBox.width() / sourceGrid.width();
        if (x > .6 && y < .094 && w < Math.min(.22, median * .7))
          reasons.put(l, Lang.t("oxygen.msg.foliation"));
        else if (y > .88 || y > .81 && w < .125) reasons.put(l, Lang.t("oxygen.msg.bottom"));
        else if (w > .48 && w > median * 1.6) reasons.put(l, Lang.t("oxygen.msg.columns"));
      }
      // A cluster linked to a single final pivot across different columns.
      int n = page.size(), i = n - 1;
      if (last && links.get(i) instanceof List<?> tail && tail.size() == 1) {
        while (i > 0 && tail.equals(links.get(i - 1))) i--;
        if (n - i >= 3 && n - i <= 10) {
          var stats =
              page.subList(i, n).stream()
                  .filter(l -> l.box() != null && scales.containsKey(l))
                  .mapToDouble(l -> l.box().x() / scales.get(l).width())
                  .summaryStatistics();
          if (stats.getMax() - stats.getMin() > .25)
            for (var line : page.subList(i, n))
              reasons.put(line, Lang.t("oxygen.msg.endColumns"));
        }
      }
    }
    page.clear();
    links.clear();
  }

  void discard(String id) {
    reasons.keySet().removeIf(line -> line.witness().equals(id));
    links.clear();
    page.clear();
  }

  Map<Sync.Line, String> all() {
    return Collections.unmodifiableMap(reasons);
  }
}
