package com.pedro.encoder;

/**
 * Immutable per-codec callback ownership token.
 *
 * A callback captures the generation returned by [register] when its codec is
 * installed. Retiring the codec invalidates ownership BEFORE stop/release, so
 * queued callbacks from a retired codec can never be mistaken for callbacks
 * from a replacement, even if the handler thread join times out.
 *
 * Generic and Android-free so the exact production fence can be exercised by
 * deterministic JVM tests. Non-MediaCodec paths (e.g. G711) simply do not use
 * a MediaCodec token.
 */
public final class CodecCallbackOwnership<T> {
  private long generation = 0L;
  private T instance;

  public synchronized long register(T instance) {
    if (instance == null) throw new IllegalArgumentException("codec instance is null");
    generation += 1L;
    this.instance = instance;
    return generation;
  }

  /** Invalidate ONLY the retired codec's ownership; a replacement is unaffected. */
  public synchronized void retire(T retired) {
    if (retired == null) return;
    if (instance == retired) {
      instance = null;
      generation += 1L;
    }
  }

  /** True only when the callback's captured codec AND generation are current. */
  public synchronized boolean owns(T candidate, long callbackGeneration) {
    return candidate != null && callbackGeneration > 0L &&
        callbackGeneration == generation && instance == candidate;
  }

  public synchronized long currentGeneration() {
    return generation;
  }

  public synchronized T currentInstance() {
    return instance;
  }
}
