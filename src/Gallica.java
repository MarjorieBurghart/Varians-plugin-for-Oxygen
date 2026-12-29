// SPDX-License-Identifier: Apache-2.0
package varians;

import java.io.*;
import java.net.URI;
import java.util.*;
import java.util.regex.*;

/** Preserve the published URI in the edition. Only adapt the image request. */
public final class Gallica {
  private static final Pattern FULL =
      Pattern.compile(
          "^/(?:iiif/|image/iiif/gallica/1[.]0[.]0/image/v3/)(ark:/12148/[a-zA-Z0-9._-]+/f[0-9]+)/full/(?:full|max|[0-9]+,|![0-9]+,[0-9]+)/0/(?:native|default)[.]jpg$");
  private static final String V3 = "https://openapi.bnf.fr/image/iiif/gallica/1.0.0/image/v3/";

  /** Translate supported legacy Gallica requests at the network boundary. */
  public static URI resolve(URI in, int side) {
    if (!"https".equals(in.getScheme())
        || in.getRawQuery() != null
        || in.getFragment() != null
        || in.getRawUserInfo() != null
        || in.getPort() != -1
        || in.getHost() == null
        || !(in.getHost().equals("gallica.bnf.fr") || in.getHost().equals("openapi.bnf.fr")))
      return in;
    Matcher m = FULL.matcher(in.getRawPath());
    if (!m.matches()) return in;
    int n = side == 0 ? 1500 : Math.min(1500, Math.max(256, side));
    return URI.create(V3 + m.group(1) + "/full/!" + n + "," + n + "/0/default.jpg");
  }

  interface Fetch {
    java.awt.image.BufferedImage get(URI uri) throws Exception;
  }

  static java.awt.image.BufferedImage load(URI uri, Fetch fetch) throws Exception {
    var sizes = new LinkedHashSet<URI>();
    sizes.add(uri);
    if (api(uri)
        && uri.getRawQuery() == null
        && uri.getFragment() == null
        && FULL.matcher(uri.getRawPath()).matches()) {
      var pair = Pattern.compile("/full/!(\\d+),(\\d+)/").matcher(uri.getRawPath());
      if (pair.find() && pair.group(1).equals(pair.group(2)) && pair.group(1).length() <= 4) {
        int first = Integer.parseInt(pair.group(1));
        for (int side : new int[] {900, 640}) if (side < first) sizes.add(resolve(uri, side));
      }
    }
    IOException last = null;
    for (var candidate : sizes) {
      if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
      try {
        return fetch.get(candidate);
      } catch (Resources.HttpFailure e) {
        if (!Set.of(500, 502, 503, 504).contains(e.status)) throw e;
        last = e;
      } catch (java.net.SocketTimeoutException e) {
        last = e;
      }
    }
    throw last;
  }

  static boolean api(URI uri) {
    return uri.toString().startsWith(V3);
  }

  private static final Deque<long[]> transfers = new ArrayDeque<>();
  private static long next;

  static synchronized void reserve() throws IOException {
    long now = System.currentTimeMillis();
    while (!transfers.isEmpty() && now - transfers.peekFirst()[0] > 61000) transfers.removeFirst();
    if (now < next || transfers.stream().mapToLong(v -> v[1]).sum() > 12500000)
      throw new IOException(Lang.t("oxygen.detail.quota"));
    if (!transfers.isEmpty()) {
      long wait = 800 - (now - transfers.peekLast()[0]);
      if (wait > 0)
        try {
          Thread.sleep(wait);
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
          throw new InterruptedIOException();
        }
    }
  }

  static synchronized void backoff() {
    next = System.currentTimeMillis() + 61000;
  }

  static synchronized InputStream read(URI uri) throws Exception {
    reserve();
    try (var in = Resources.get(uri)) {
      var bytes = in.readNBytes(2500001);
      transfers.addLast(new long[] {System.currentTimeMillis(), bytes.length});
      if (bytes.length > 2500000) throw new IOException(Lang.t("oxygen.detail.preview"));
      return new ByteArrayInputStream(bytes);
    } catch (IOException failure) {
      transfers.addLast(new long[] {System.currentTimeMillis(), 0});
      throw failure;
    }
  }
}
