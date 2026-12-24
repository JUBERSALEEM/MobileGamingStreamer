package com.pedro.encoder;

import java.util.HashMap;
import java.util.Map;

/**
 * Per-codec callback execution and retirement fence.
 *
 * A callback captures the generation returned by [register] when its codec is
 * installed. Retirement is split into two explicit phases so a lifecycle stop
 * can close admission BEFORE unblocking and draining in-flight callbacks:
 *
 * 1. [beginRetirement] atomically invalidates ownership so no new callback can
 *    be admitted (Race A). It never waits and never holds a lock across a
 *    MediaCodec operation.
 * 2. [awaitQuiescence] waits for callbacks already admitted on OTHER threads
 *    to finish their downstream processing (Race B), while excluding the
 *    calling thread so a re-entrant stop cannot deadlock on itself.
 *
 * Every admitted execution holds a unique lease; [isActive] re-checks that
 * lease AND ownership immediately before any downstream frame/format
 * processing, so even a callback that was already inside a slow operation
 * when retirement began cannot forward stale data afterwards.
 *
 * Generic and Android-free so the exact production fence is exercised by
 * deterministic JVM tests. Non-MediaCodec paths (e.g. G711) do not use a
 * MediaCodec lease.
 */
public final class CodecCallbackOwnership<T> {
  public static final long DEFAULT_QUIESCENCE_MS = 10_000L;

  private long generation = 0L;
  private T instance;
  private boolean retiring = false;
  private long nextExecutionId = 0L;
  private final Map<Long, Thread> activeExecutions = new HashMap<>();

  public synchronized long register(T instance) {
    if (instance == null) throw new IllegalArgumentException("codec instance is null");
    generation += 1L;
    this.instance = instance;
    this.retiring = false;
    return generation;
  }

  /** Close admission for [retired] immediately; returns its generation, or 0 if not current. */
  public synchronized long beginRetirement(T retired) {
    if (retired == null || instance != retired) return 0L;
    long retiredGeneration = generation;
    retiring = true;
    instance = null;
    generation += 1L;
    return retiredGeneration;
  }

  /** Convenience for non-lifecycle callers: begin retirement and drain admitted work. */
  public void retire(T retired) {
    if (beginRetirement(retired) > 0L) awaitQuiescence(DEFAULT_QUIESCENCE_MS);
  }

  /** True only when the callback's captured codec AND generation are current. */
  public synchronized boolean owns(T candidate, long callbackGeneration) {
    return ownsLocked(candidate, callbackGeneration);
  }

  private boolean ownsLocked(T candidate, long callbackGeneration) {
    return candidate != null && callbackGeneration > 0L && !retiring &&
        callbackGeneration == generation && instance == candidate;
  }

  /**
   * Admit one callback execution. Returns a positive lease id, or 0 when the
   * codec is retired/unowned. The caller MUST call [endExecution] in a finally
   * block.
   */
  public synchronized long beginExecution(T candidate, long callbackGeneration) {
    if (!ownsLocked(candidate, callbackGeneration)) return 0L;
    long executionId = ++nextExecutionId;
    activeExecutions.put(executionId, Thread.currentThread());
    return executionId;
  }

  public synchronized void endExecution(long executionId) {
    if (activeExecutions.remove(executionId) != null) notifyAll();
  }

  /** True while this admitted execution may still perform downstream processing. */
  public synchronized boolean isActive(long executionId, T candidate, long callbackGeneration) {
    return executionId > 0L && activeExecutions.containsKey(executionId) &&
        ownsLocked(candidate, callbackGeneration);
  }

  /**
   * Wait for admitted executions on other threads to finish. Returns when
   * quiescent, on timeout, or on interrupt; never holds the monitor while
   * waiting and never waits on executions owned by the caller's own thread.
   */
  public void awaitQuiescence(long timeoutMs) {
    final long deadline = System.nanoTime() + Math.max(0L, timeoutMs) * 1_000_000L;
    synchronized (this) {
      while (hasForeignExecution(Thread.currentThread())) {
        long remaining = deadline - System.nanoTime();
        if (remaining <= 0L) return;
        try {
          wait(Math.max(1L, remaining / 1_000_000L));
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
          return;
        }
      }
    }
  }

  private boolean hasForeignExecution(Thread caller) {
    for (Thread owner : activeExecutions.values()) {
      if (owner != caller) return true;
    }
    return false;
  }

  public synchronized long currentGeneration() {
    return generation;
  }

  public synchronized T currentInstance() {
    return instance;
  }

  public synchronized int activeExecutionCount() {
    return activeExecutions.size();
  }
}
