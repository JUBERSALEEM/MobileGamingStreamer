package com.pedro.encoder;

import java.util.HashMap;
import java.util.Map;

/**
 * Per-codec callback and synchronous-drain execution fence.
 *
 * A callback or drain captures the generation returned by [register] when its
 * codec is installed. Retirement is split into explicit phases so a lifecycle
 * stop can close admission BEFORE unblocking and draining in-flight work:
 *
 * 1. [beginRetirement] atomically invalidates ownership so no new operation can
 *    be admitted (Race A). It never waits and never holds a lock across a
 *    MediaCodec operation.
 * 2. [awaitQuiescence] reports an explicit [QuiescenceResult] for operations
 *    already admitted on any thread (Race B). Callers MUST fail closed on
 *    anything other than QUIESCENT: no resource teardown may overtake an
 *    admitted operation.
 *
 * Every admitted operation holds a unique lease; [isActive] re-checks that
 * lease AND ownership immediately before every downstream codec operation,
 * frame/format forward or recovery callback.
 *
 * Generic and Android-free so the exact production fence is exercised by
 * deterministic JVM tests. Non-MediaCodec paths (e.g. G711) do not use a
 * MediaCodec lease.
 */
public final class CodecCallbackOwnership<T> {
  public static final long DEFAULT_QUIESCENCE_MS = 10_000L;

  public enum QuiescenceResult { QUIESCENT, TIMED_OUT, INTERRUPTED }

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
  public QuiescenceResult retire(T retired) {
    if (beginRetirement(retired) <= 0L) return QuiescenceResult.QUIESCENT;
    return awaitQuiescence(DEFAULT_QUIESCENCE_MS);
  }

  /** True only when the operation's captured codec AND generation are current. */
  public synchronized boolean owns(T candidate, long callbackGeneration) {
    return ownsLocked(candidate, callbackGeneration);
  }

  private boolean ownsLocked(T candidate, long callbackGeneration) {
    return candidate != null && callbackGeneration > 0L && !retiring &&
        callbackGeneration == generation && instance == candidate;
  }

  /**
   * Admit one callback or synchronous drain operation. Returns a positive
   * lease id, or 0 when the codec is retired/unowned. The caller MUST call
   * [endExecution] in a finally block.
   */
  public synchronized long beginExecution(T candidate, long callbackGeneration) {
    if (!ownsLocked(candidate, callbackGeneration)) return 0L;
    long executionId = ++nextExecutionId;
    activeExecutions.put(executionId, Thread.currentThread());
    return executionId;
  }

  public synchronized boolean endExecution(long executionId) {
    boolean removed = activeExecutions.remove(executionId) != null;
    if (removed) notifyAll();
    return removed;
  }

  /** True while this admitted operation may still perform downstream processing. */
  public synchronized boolean isActive(long executionId, T candidate, long callbackGeneration) {
    return executionId > 0L && activeExecutions.containsKey(executionId) &&
        ownsLocked(candidate, callbackGeneration);
  }

  /** True when [thread] owns at least one active lease (re-entrant stop detection). */
  public synchronized boolean hasActiveExecution(Thread thread) {
    for (Thread owner : activeExecutions.values()) {
      if (owner == thread) return true;
    }
    return false;
  }

  /**
   * Bounded quiescence wait for all admitted operations. Returns QUIESCENT
   * only when the active set is empty; TIMED_OUT and INTERRUPTED are explicit
   * failures that forbid destructive teardown. Preserves the interrupt flag
   * on INTERRUPTED.
   */
  public synchronized QuiescenceResult awaitQuiescence(long timeoutMs) {
    final long deadline = System.nanoTime() + Math.max(0L, timeoutMs) * 1_000_000L;
    while (!activeExecutions.isEmpty()) {
      long remaining = deadline - System.nanoTime();
      if (remaining <= 0L) return QuiescenceResult.TIMED_OUT;
      try {
        wait(Math.max(1L, remaining / 1_000_000L));
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return QuiescenceResult.INTERRUPTED;
      }
    }
    return QuiescenceResult.QUIESCENT;
  }

  /**
   * Unbounded, interrupt-tolerant quiescence wait for a dedicated daemon
   * cleanup thread. Never used on Android lifecycle or callback threads.
   */
  public synchronized void awaitQuiescenceIndefinitely() {
    boolean wasInterrupted = false;
    while (!activeExecutions.isEmpty()) {
      try {
        wait();
      } catch (InterruptedException e) {
        wasInterrupted = true;
      }
    }
    if (wasInterrupted) Thread.currentThread().interrupt();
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
