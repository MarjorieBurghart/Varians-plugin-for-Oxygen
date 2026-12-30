// SPDX-License-Identifier: Apache-2.0
package varians;

import java.awt.image.BufferedImage;
import java.net.URI;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

/** Session-scoped, bounded whole-page cache. No files written. */
final class TileStore {
  interface Source {
    BufferedImage read(URI uri) throws Exception;
  }

  final long budget;
  final LinkedHashMap<URI, BufferedImage> cache = new LinkedHashMap<>(16, .75f, true);
  final Map<URI, CompletableFuture<BufferedImage>> loading = new HashMap<>();
  private final Executor executor;
  private final Source source;
  private long size;

  TileStore(long budget, Executor executor, Source source) {
    this.budget = budget;
    this.executor = executor;
    this.source = source;
  }

  static long weight(BufferedImage image) {
    return 4L * image.getWidth() * image.getHeight();
  }

  synchronized void clear() {
    cache.clear();
    loading.clear();
    size = 0;
  }

  synchronized void forget(String server) {
    loading.keySet().removeIf(uri -> server.equals(SessionSafety.origin(uri)));
    cache.entrySet().removeIf(entry -> {
      if (!server.equals(SessionSafety.origin(entry.getKey()))) return false;
      size-=weight(entry.getValue());
      return true;
    });
  }

  /** Share an in-flight image request between panels displaying the same URI. */
  synchronized CompletableFuture<BufferedImage> image(URI uri) {
    var decodedImage = cache.get(uri);
    if (decodedImage != null) return CompletableFuture.completedFuture(decodedImage);
    if (loading.containsKey(uri)) return loading.get(uri);
    var task = new CompletableFuture<BufferedImage>();
    loading.put(uri, task);
    try {
      executor.execute(
          () -> {
            synchronized (this) {
              if (loading.get(uri) != task) {
                task.cancel(false);
                return;
              }
            }
            try {
              var result = Objects.requireNonNull(source.read(uri));
              synchronized (this) {
                if (loading.remove(uri, task) && weight(result) <= budget) {
                  cache.put(uri, result);
                  size += weight(result);
                  while (size > budget) {
                    var it = cache.values().iterator();
                    size -= weight(it.next());
                    it.remove();
                  }
                }
              }
              task.complete(result);
            } catch (Throwable failure) {
              synchronized (this) {
                loading.remove(uri, task);
              }
              task.completeExceptionally(failure);
              if(failure instanceof Error fatal && !(fatal instanceof OutOfMemoryError))throw fatal;
            }
          });
    } catch (OutOfMemoryError exhausted) {
      loading.remove(uri,task);
      task.completeExceptionally(exhausted);
    } catch (RejectedExecutionException full) {
      loading.remove(uri, task);
      task.completeExceptionally(new java.io.IOException(Lang.t("oxygen.detail.busy")));
    }
    return task;
  }
}
