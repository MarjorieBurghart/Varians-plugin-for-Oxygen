// SPDX-License-Identifier: Apache-2.0
package varians;

import static varians.Project.*;

import java.awt.image.BufferedImage;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import org.w3c.dom.*;

/**
 * Converts IIIF manifests and ALTO or PAGE layouts to local records. Parsing and downloading are
 * separate operations so an editor refresh can stay offline.
 */
public final class Resources {
  private Resources() {}

  public record Canvas(
      int ordinal, String id, String image, String service, int version, int width, int height, String label, String rawPage) {
    public Canvas(int ordinal,String id,String image,String service,int version,int width,int height) {
      this(ordinal,id,image,service,version,width,height,"","iiif-%04d".formatted(ordinal));
    }
    public String url() {
      return !image.isEmpty()
          ? image
          : ImagePolicy.request(service,version);
    }
  }

  static Map<?, ?> map(Object v) {
    return v instanceof Map<?, ?> m ? m : Map.of();
  }

  static List<?> list(Object v) {
    return v instanceof List<?> l ? l : List.of();
  }

  static Object first(Object v) {
    return v instanceof List<?> l ? (l.isEmpty() ? null : l.get(0)) : v;
  }

  static String str(Object v) {
    return v == null ? "" : v.toString();
  }

  static String identifier(Map<?, ?> m) {
    return or(str(m.get("id")), str(m.get("@id")));
  }

  static String web(String s) {
    return s.matches("https?://.+") ? s : "";
  }

  static int dim(Map<?, ?> b, Map<?, ?> c, String k) {
    try {
      var dim=new java.math.BigDecimal(or(str(b.get(k)),or(str(c.get(k)),"0")));
      return dim.compareTo(java.math.BigDecimal.ONE)<0 ||
          dim.compareTo(java.math.BigDecimal.valueOf(Integer.MAX_VALUE))>0?0:dim.intValue();
    }
    catch (ArithmeticException | NumberFormatException bad) { return 0; }
  }

  /** Read canvas metadata in presentation order from an already available manifest. */
  public static List<Canvas> manifest(String json, String source) {
    var m = map(Json.parse(json.replaceFirst("^\uFEFF", "")));
    if ("varians-iiif-manifest-cache".equals(m.get("_format"))) {
      require(source.isEmpty() || str(m.get("source")).isBlank() || source.equals(m.get("source")), Lang.t("oxygen.detail.stale"));
      m = map(m.get("manifest"));
    }
    boolean v2 = m.get("sequences") instanceof List;
    var items = list(v2 ? map(first(m.get("sequences"))).get("canvases") : m.get("items"));
    var result = new ArrayList<Canvas>();
    int i = 0;
    for (var item : items) {
      i++;
      var c = map(item);
      Map<?, ?> b = Map.of();
      if (v2) b = map(map(first(c.get("images"))).get("resource"));
      else {
        if (c.containsKey("type") && !"Canvas".equals(c.get("type"))) continue;
        outer:
        for (var page : list(c.get("items")))
          for (var raw : list(map(page).get("items"))) {
            var ann = map(raw);
            if (ann.containsKey("motivation") && !"painting".equals(ann.get("motivation")))
              continue;
            var body = map(first(ann.get("body")));
            if ("Choice".equals(body.get("type"))) body = map(first(body.get("items")));
            if (!body.isEmpty()
                && (!body.containsKey("type") || "Image".equals(body.get("type")))) {
              b = body;
              break outer;
            }
          }
      }
      Object svc = first(b.get("service"));
      String service =
          web(svc instanceof String s ? s : identifier(map(svc))).replaceAll("/+$", "");
      String image = web(identifier(b));
      if (image.isEmpty() && service.isEmpty()) continue;
      int ver = str(svc).contains("ImageService3") || str(svc).contains("/image/3/") ? 3 : 2;
      if (str(svc).contains("ImageService1") || str(svc).contains("/image/1/")) ver = 1;
      result.add(
          new Canvas(
              result.size()+1,
              or(identifier(c), "iiif-%04d".formatted(i)),
              image,
              service,
              ver,
              dim(b, c, "width"),
              dim(b, c, "height"), ImagePolicy.labelText(c.get("label")), "iiif-%04d".formatted(i)));
    }
    require(!result.isEmpty(), Lang.t("oxygen.detail.empty"));
    return List.copyOf(result);
  }

  // Only explicit user actions may invoke these methods. Never fetch while parsing XML.
  /** Derive a width-limited request when the source URI permits it. */
  public static URI preview(URI original, int width) {
    require(width >= 256 && width <= 8192, Lang.t("oxygen.detail.width"));
    if (!"https".equals(original.getScheme())
        || original.getRawQuery() != null
        || original.getFragment() != null) return original;
    return URI.create(
        original
            .toString()
            .replaceFirst(
                "/full/(full|max)/0/(native|default)[.]jpg$", "/full/" + width + ",/0/$2.jpg"));
  }

  /** Request a preview for display and retain the original URI as the resource identity. */
  public static BufferedImage optimized(URI uri, int width) throws Exception {
    return optimized(uri,width,Resources::image);
  }

  /** Recheck a user's grant on each attempt, including the full-resolution fallback. */
  static BufferedImage optimized(URI uri,int width,Gallica.Fetch fetch) throws Exception {
    var bnf = Gallica.resolve(uri, width);
    if (Gallica.api(bnf)) return Gallica.load(bnf, fetch);
    var smaller = preview(uri, width);
    if (!smaller.equals(uri)) {
      try {
        return fetch.get(smaller);
      } catch (IOException | IllegalArgumentException failure) {
        /* full-resolution fallback */
      }
    }
    return fetch.get(uri);
  }

  static final class HttpFailure extends IOException {
    final int status;

    HttpFailure(int status, URI uri) {
      super("HTTP " + status + " · " + uri.getHost());
      this.status = status;
    }
  }

  static InputStream get(URI uri) throws Exception {
    require(
        "https".equals(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null,
        "HTTPS requis");
    var conn = (javax.net.ssl.HttpsURLConnection) uri.toURL().openConnection();
    conn.setRequestProperty("User-Agent", "Varians-Oxygen/" + Safety.VERSION);
    conn.setRequestProperty("Accept", "image/*, application/json, */*");
    conn.setConnectTimeout(Safety.CONNECT_MS);
    conn.setReadTimeout(Safety.READ_MS);
    conn.setInstanceFollowRedirects(false);
    conn.setUseCaches(false);
    int status = conn.getResponseCode();
    if (status != 200) {
      conn.disconnect();
      if (status == 429 && Gallica.api(uri)) Gallica.backoff();
      throw new HttpFailure(status, uri);
    }
    if (Gallica.api(uri)
        && (conn.getContentType() == null
            || !conn.getContentType().toLowerCase(Locale.ROOT).startsWith("image/"))) {
      conn.disconnect();
      throw new IOException(Lang.t("oxygen.detail.bnf"));
    }
    return conn.getInputStream();
  }

  public static BufferedImage image(URI uri) throws Exception {
    return sampled(uri, 0);
  }

  // Local calibrated images only. Keep the original spatial grid in Reading.
  // Only downsampled rasters need an original-pixel scale when the TEI has no grid.
  private static final Map<BufferedImage,Integer> sampling =
      Collections.synchronizedMap(new WeakHashMap<>());
  static int strideOf(BufferedImage image){return sampling.getOrDefault(image,1);}

  static int stride(int w,int h,int edge,long budget){
    require(w>0 && h>0 && edge>=0 && budget>0,"Invalid image dimensions");
    int high=Math.max(w,h);
    int low=edge==0?1:1+(high-1)/edge;
    while(low<high){
      int mid=low+(high-low)/2;
      if((1L+(w-1)/mid)*(1L+(h-1)/mid)>budget)low=mid+1;
      else high=mid;
    }
    return low;
  }

  /** A zero edge disables the thumbnail limit. The heap budget still applies. */
  public static BufferedImage sampled(URI uri, int maxEdge) throws Exception {
    if (maxEdge < 0) throw new IllegalArgumentException("Invalid edge");
    try (var in =
            "file".equals(uri.getScheme())
                ? Files.newInputStream(Path.of(uri))
                : Gallica.api(uri) ? Gallica.read(uri) : get(uri);
        var stream = ImageIO.createImageInputStream(in)) {
      var readers = ImageIO.getImageReaders(stream);
      require(readers.hasNext(), Lang.t("oxygen.detail.decode"));
      var reader = readers.next();
      try {
        reader.setInput(stream);
        require(
            (long) reader.getWidth(0) * reader.getHeight(0) <= Safety.MAX_PIXELS,
            Lang.t("oxygen.detail.oversize"));
        long limit=Math.min(40_000_000L,Runtime.getRuntime().maxMemory()/48);
        int stride=stride(reader.getWidth(0),reader.getHeight(0),maxEdge,limit);
        if(stride==1)return reader.read(0);
        var params = reader.getDefaultReadParam();
        params.setSourceSubsampling(stride, stride, 0, 0);
        BufferedImage result=reader.read(0,params);
        sampling.put(result,stride);
        return result;
      } finally {
        reader.dispose();
      }
    }
  }

  public record Layout(
      String page, String id, Sync.Box box, String text, double width, double height) {}

  static Element child(Element element, String name) {
    for (Node n = element.getFirstChild(); n != null; n = n.getNextSibling())
      if (n instanceof Element t && name.equals(t.getLocalName())) return t;
    return null;
  }

  static double number(Element element, String k) {
    return Double.parseDouble(or(a(element, k), or(a(element, k.toLowerCase(Locale.ROOT)), "0")));
  }

  private static Sync.Box polygon(String points) {
    double[] xy =
        Arrays.stream(points.strip().split("[,\\s]+")).mapToDouble(Double::parseDouble).toArray();
    require(xy.length >= 4 && xy.length % 2 == 0, Lang.t("oxygen.detail.polygon"));
    double x = xy[0], y = xy[1], right = x, bottom = y;
    for (int i = 2; i < xy.length; i += 2) {
      x = Math.min(x, xy[i]);
      right = Math.max(right, xy[i]);
      y = Math.min(y, xy[i + 1]);
      bottom = Math.max(bottom, xy[i + 1]);
    }
    return new Sync.Box(x, y, right - x, bottom - y);
  }

  /** Read line identifiers and geometry in the source coordinate system. */
  public static List<Layout> layout(Path path) throws Exception {
    var document = parse(Safety.text(path, Safety.XML_BYTES));
    var root = document.getDocumentElement().getLocalName();
    boolean page = root.equals("PcGts");
    require(page || root.equals("alto"), Lang.t("oxygen.detail.layout"));
    var pages = document.getElementsByTagNameNS("*", "Page");
    var result = new ArrayList<Layout>();
    for (int i = 0; i < pages.getLength(); i++) {
      var pageElement = (Element) pages.item(i);
      String key =
          or(
              a(pageElement, "ID"),
              or(
                  a(pageElement, "id"),
                  path.getFileName().toString().replaceFirst("[.][^.]+$", "")
                      + "-%04d".formatted(i + 1)));
      var lines = pageElement.getElementsByTagNameNS("*", "TextLine");
      for (int j = 0; j < lines.getLength(); j++) {
        var lineElement = (Element) lines.item(j);
        String id =
            or(a(lineElement, "ID"), or(a(lineElement, "id"), key + "-line-%04d".formatted(j + 1)));
        Sync.Box sourceBox = null;
        if (!page && number(lineElement, "WIDTH") > 0 && number(lineElement, "HEIGHT") > 0)
          sourceBox =
              new Sync.Box(
                  number(lineElement, "HPOS"),
                  number(lineElement, "VPOS"),
                  number(lineElement, "WIDTH"),
                  number(lineElement, "HEIGHT"));
        else {
          var poly =
              page
                  ? child(lineElement, "Coords")
                  : (Element) lineElement.getElementsByTagNameNS("*", "Polygon").item(0);
          if (poly != null) sourceBox = polygon(or(a(poly, "points"), a(poly, "POINTS")));
        }
        var words = new StringJoiner(" ");
        var textEquivalent = child(lineElement, "TextEquiv");
        if (page && textEquivalent != null && child(textEquivalent, "Unicode") != null)
          words.add(child(textEquivalent, "Unicode").getTextContent());
        else {
          var tokens = lineElement.getElementsByTagNameNS("*", page ? "Word" : "String");
          for (int k = 0; k < tokens.getLength(); k++) {
            var word = (Element) tokens.item(k);
            var u = word.getElementsByTagNameNS("*", "Unicode").item(0);
            words.add(page ? (u == null ? "" : u.getTextContent()) : a(word, "CONTENT"));
          }
        }
        result.add(
            new Layout(
                key,
                id,
                sourceBox,
                words.toString(),
                number(pageElement, page ? "imageWidth" : "WIDTH"),
                number(pageElement, page ? "imageHeight" : "HEIGHT")));
      }
    }
    return List.copyOf(result);
  }
}
