// SPDX-License-Identifier: Apache-2.0
package varians;

import static varians.Host.ok;

import java.net.URI;
import java.nio.file.*;
import java.util.*;

public class GallicaTest {
  public static void main(String[] args) throws Exception {
    var old =
        URI.create(
            "https://gallica.bnf.fr/iiif/ark:/12148/btv1b10510386g/f493/full/full/0/native.jpg");
    var expected =
        "https://openapi.bnf.fr/image/iiif/gallica/1.0.0/image/v3/ark:/12148/btv1b10510386g/f493/full/!960,960/0/default.jpg";
    ok(
        Gallica.resolve(old, 960).toString().equals(expected),
        "ancienne adresse Gallica vers IIIF 3");
    ok(Gallica.resolve(old, 4096).toString().contains("!1500,1500"), "plafond BnF");
    ok(Gallica.resolve(old, 0).equals(Gallica.resolve(old, 1500)), "mode original borné");
    ok(
        Gallica.resolve(URI.create(expected), 960).equals(URI.create(expected)),
        "adresse v3 stable");
    for (String url :
        List.of(
            old + "?token=test",
            old + "#part",
            old.toString().replace("/full/full/", "/1,2,3,4/full/"),
            old.toString().replace("gallica.bnf.fr", "example.org"))) {
      var uri = URI.create(url);
      ok(
          Gallica.resolve(uri, 960).equals(uri),
          "conservation de " + uri.getHost() + " " + uri.getRawPath());
    }
    var image = new java.awt.image.BufferedImage(2, 2, 1);
    for (int code : new int[] {500, 502, 503, 504, 429, 403, 404}) {
      var calls = new ArrayList<URI>();
      boolean retry = code >= 500;
      try {
        var result =
            Gallica.load(
                URI.create(expected),
                u -> {
                  calls.add(u);
                  if (calls.size() == 1) throw new Resources.HttpFailure(code, u);
                  return image;
                });
        ok(
            retry
                && result == image
                && calls.equals(List.of(URI.create(expected), Gallica.resolve(old, 900))),
            "repli 900 HTTP " + code);
      } catch (Resources.HttpFailure e) {
        ok(!retry && e.status == code && calls.size() == 1, "sans reprise HTTP " + code);
      }
    }
    var calls = new ArrayList<URI>();
    try {
      Gallica.load(
          Gallica.resolve(old, 1500),
          u -> {
            calls.add(u);
            throw new java.net.SocketTimeoutException();
          });
      throw new AssertionError();
    } catch (java.net.SocketTimeoutException e) {
      ok(
          calls.equals(
              List.of(
                  Gallica.resolve(old, 1500),
                  Gallica.resolve(old, 900),
                  Gallica.resolve(old, 640))),
          "limite de trois tentatives");
    }
    calls.clear();
    Gallica.load(
        URI.create(expected),
        u -> {
          calls.add(u);
          return image;
        });
    ok(calls.size() == 1, "succès sans requête supplémentaire");
  }
}
