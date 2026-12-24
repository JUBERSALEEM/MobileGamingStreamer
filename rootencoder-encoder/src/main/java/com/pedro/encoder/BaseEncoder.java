/*
 * Copyright (C) 2024 pedroSG94.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.pedro.encoder;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;

import com.pedro.common.AudioCodec;
import com.pedro.common.Codec;
import com.pedro.common.TimeUtils;
import com.pedro.encoder.audio.G711Codec;
import com.pedro.encoder.utils.CodecUtil;

import java.nio.ByteBuffer;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Created by pedro on 18/09/19.
 */
public abstract class BaseEncoder implements EncoderCallback {

  private static final int MAX_RESET_ATTEMPTS = 3;
  private static final long RESET_ATTEMPTS_WINDOW_MS = 30_000;
  /** Bounded quiescence wait on lifecycle threads; deferred daemon cleanup handles non-quiescent cases. */
  private static final long CALLBACK_QUIESCENCE_MS = CodecCallbackOwnership.DEFAULT_QUIESCENCE_MS;
  private static final long DEFERRED_SETTLE_TIMEOUT_MS = 2_000L;

  protected String TAG = "BaseEncoder";
  protected final G711Codec g711Codec = new G711Codec();
  private final MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();
  private HandlerThread handlerThread;
  private volatile ExecutorService executorService;
  protected BlockingQueue<Frame> queue = new ArrayBlockingQueue<>(80);
  protected volatile MediaCodec codec;
  /** Per-codec callback/drain execution and retirement fence. */
  private final CodecCallbackOwnership<MediaCodec> callbackOwnership = new CodecCallbackOwnership<>();
  /**
   * Teardown/replacement serialization. NEVER held while waiting for callback
   * leases, quiescence, executor termination or another thread: reservations
   * and final state mutations are short critical sections only.
   */
  private final Object teardownLock = new Object();
  /** Guards recovery reservation; NEVER held while waiting for callback leases. */
  private final Object recoveryLock = new Object();
  private boolean teardownInProgress = false;
  private boolean teardownCompleted = false;
  private boolean teardownFinalizing = false;
  private CountDownLatch teardownFinalizationLatch = new CountDownLatch(0);
  private boolean teardownClaimedByRecovery = false;
  private boolean closed = false;
  /** Bumped when teardown ownership is reserved; used for finalization revalidation. */
  private long stopEpoch = 0L;
  /** Bumped on every external stop/release, including those returning early; invalidates recovery work. */
  private long recoveryEpoch = 0L;
  /** Highest codec generation ever reserved for recovery (monotonic: at most one recovery per generation). */
  private long recoveryReservedGeneration = 0L;
  private long activeRecoveryGeneration = 0L;
  /** Observed recoveryEpoch of the current Stage 2 reset, or -1 for manual resets. */
  private long activeRecoveryObservedEpoch = -1L;
  private int activeRecoveryTasks = 0;
  private ExecutorService recoveryExecutor;
  private Future<?> deferredTeardown;
  private ExecutorService cleanupExecutor;
  private volatile String lastTeardownResult = "NOT_STARTED";
  private volatile String lastRecoveryResult = "NOT_STARTED";
  protected volatile long presentTimeUs;
  protected volatile boolean running = false;
  protected boolean isBufferMode = true;
  protected CodecUtil.CodecType codecType = CodecUtil.CodecType.FIRST_COMPATIBLE_FOUND;
  private MediaCodec.Callback callback;
  private volatile long oldTimeStamp = 0L;
  protected boolean shouldReset = true;
  private long lastResetTimeMs = 0;
  private int resetAttempts = 0;
  protected boolean prepared = false;
  private Handler handler;
  private CodecErrorCallback encoderErrorCallback;
  public Codec type;
  protected CodecUtil.CodecTypeError typeError;
  protected TimestampMode timestampMode = TimestampMode.CLOCK;

  private enum RecoveryAction { RESET, STOP }

  public void setEncoderErrorCallback(CodecErrorCallback encoderErrorCallback) {
    this.encoderErrorCallback = encoderErrorCallback;
  }

  public void setTimestampMode(TimestampMode timestampMode) {
    if (isRunning()) return;
    this.timestampMode = timestampMode;
  }

  /** Honest teardown status: QUIESCENT, DEFERRED_*, STOP_IMP_FAILED_*, NOT_STARTED. */
  public String getLastTeardownResult() {
    return lastTeardownResult;
  }

  /** Honest recovery status: RECOVERED, IGNORED_*, ABORTED_*, RESET_FAILED_CLEANED, NOT_STARTED. */
  public String getLastRecoveryResult() {
    return lastRecoveryResult;
  }

  /** Exposes the exact production fence for deterministic lifecycle tests. */
  protected CodecCallbackOwnership<MediaCodec> getCallbackOwnership() {
    return callbackOwnership;
  }

  /** Deterministic retirement-start observation seam for lifecycle race tests. */
  protected void onRetirementStarted(long retiredGeneration) { }

  /** Deterministic recovery Stage 2 observation seam for lifecycle race tests. */
  protected void onRecoveryStarted(MediaCodec failingCodec, long failingGeneration, String action) { }

  /** Bounded quiescence timeout seam for deterministic fail-closed tests. */
  protected long callbackQuiescenceMs() {
    return CALLBACK_QUIESCENCE_MS;
  }

  /** Seam for deterministic executor-rejection/recreation tests; one owner per encoder by default. */
  protected ExecutorService createRecoveryExecutor() {
    return Executors.newSingleThreadExecutor(r -> {
      Thread thread = new Thread(r, TAG + "-recovery");
      thread.setDaemon(true);
      return thread;
    });
  }

  /** Observation seam for recovery executor lifecycle tests. */
  protected synchronized boolean isRecoveryExecutorShutdown() {
    return recoveryExecutor == null || recoveryExecutor.isShutdown();
  }

  /** True when a Stage 2 recovery reset was invalidated by a competing stop/release. */
  protected boolean isRecoveryInvalidated() {
    synchronized (teardownLock) {
      return activeRecoveryObservedEpoch >= 0L &&
          (closed || recoveryEpoch != activeRecoveryObservedEpoch);
    }
  }

  /** Observation seam for recovery executor lifecycle tests. */
  protected synchronized int activeRecoveryTaskCount() {
    return activeRecoveryTasks;
  }

  /** Atomically clear old teardown flags and register the replacement codec. */
  private long registerCodec(MediaCodec replacementCodec) {
    synchronized (teardownLock) {
      if (replacementCodec != null && callbackOwnership.currentInstance() == replacementCodec) {
        return callbackOwnership.currentGeneration();
      }
      teardownInProgress = false;
      teardownCompleted = false;
      teardownClaimedByRecovery = false;
      closed = false;
      lastTeardownResult = "NOT_STARTED";
      return replacementCodec != null && type != AudioCodec.G711
          ? callbackOwnership.register(replacementCodec) : 0L;
    }
  }

  public void restart() {
    start(false);
    initCodec();
  }

  public void start(long startTs) {
    if (!prepared) throw new IllegalStateException(TAG + " not prepared yet. You must call prepare method before start it");
    presentTimeUs = startTs;
    shouldReset = true;
    lastResetTimeMs = 0;
    resetAttempts = 0;
    start(true);
    initCodec();
  }

  public void start() {
    start(TimeUtils.getCurrentTimeMicro());
  }

  private void ensureRetirementSettled() {
    // Fail closed immediately when called re-entrantly from an admitted
    // callback: deferred cleanup waits for that very lease, so waiting here
    // would be a circular wait.
    if (callbackOwnership.hasActiveExecution(Thread.currentThread())) {
      throw new IllegalStateException(TAG + " cannot prepare replacement while current callback holds an execution lease");
    }
    final Future<?> pending;
    final CountDownLatch finalization;
    synchronized (teardownLock) {
      pending = deferredTeardown;
      finalization = teardownFinalizationLatch;
    }
    if (finalization.getCount() > 0L) {
      try {
        if (!finalization.await(DEFERRED_SETTLE_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
          throw new IllegalStateException(TAG + " teardown finalization incomplete");
        }
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new IllegalStateException(TAG + " teardown finalization interrupted", e);
      }
    }
    if (pending == null) return;
    try {
      pending.get(DEFERRED_SETTLE_TIMEOUT_MS, TimeUnit.MILLISECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(TAG + " previous codec retirement interrupted", e);
    } catch (Exception e) {
      throw new IllegalStateException(TAG + " previous codec retirement incomplete", e);
    } finally {
      synchronized (teardownLock) {
        if (pending.isDone()) deferredTeardown = null;
      }
    }
  }

  protected void setCallback() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && type != AudioCodec.G711 && codec != null) {
      ensureRetirementSettled();
      final long tokenGeneration = registerCodec(codec);
      handlerThread = new HandlerThread(TAG);
      handlerThread.start();
      handler = new Handler(handlerThread.getLooper());
      createAsyncCallback(tokenGeneration);
      codec.setCallback(callback, handler);
    }
  }

  private void initCodec() {
    ensureRetirementSettled();
    final MediaCodec ownedCodec = codec;
    final long tokenGeneration = registerCodec(ownedCodec);
    running = true;
    if (type != AudioCodec.G711 && ownedCodec != null) ownedCodec.start();
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || type == AudioCodec.G711) {
      executorService = Executors.newSingleThreadExecutor();
      executorService.submit(() -> {
        while (running) {
          try {
            getDataFromEncoder(ownedCodec, tokenGeneration);
          } catch (IllegalStateException e) {
            Log.i(TAG, "Encoding error", e);
            // No lease is held here: getDataFromEncoder released it in finally.
            // Run the bounded two-stage recovery on this existing drain thread.
            reloadCodec(e, ownedCodec, tokenGeneration);
            return;
          }
        }
      });
    }
  }

  public abstract boolean reset();

  public abstract void start(boolean resetTs);

  protected abstract void stopImp();

  protected boolean checkValidTimeStamp(MediaCodec.BufferInfo info) {
    boolean valid = oldTimeStamp <= info.presentationTimeUs;
    oldTimeStamp = info.presentationTimeUs;
    return valid;
  }

  /**
   * Two-stage, generation-bound recovery.
   *
   * Stage 1 (under a short-lived execution lease on the failing codec):
   * validate ownership, apply the codec-error policy, and reserve recovery
   * ownership for the exact failing generation (at most once per generation).
   *
   * Stage 2 (after the lease is released, on ONE bounded serialized daemon
   * lifecycle owner): revalidate codec/generation/recoveryEpoch and transfer
   * teardown ownership before calling reset()/stop(). No stage holds a lease
   * while waiting for quiescence or deferred cleanup.
   */
  private void reloadCodec(IllegalStateException e, MediaCodec ownedCodec, long tokenGeneration) {
    // Stage 1: validate and reserve recovery ownership while the lease is valid.
    long lease = callbackOwnership.beginExecution(ownedCodec, tokenGeneration);
    if (lease == 0L) {
      lastRecoveryResult = "IGNORED_RETIRED";
      return;
    }
    RecoveryAction action = null;
    try {
      if (!callbackOwnership.isActive(lease, ownedCodec, tokenGeneration)) {
        lastRecoveryResult = "IGNORED_RETIRED";
        return;
      }
      boolean isTransient = false;
      boolean isRecoverable = false;
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP
          && e instanceof MediaCodec.CodecException) {
        MediaCodec.CodecException codecException = (MediaCodec.CodecException) e;
        isTransient = codecException.isTransient();
        isRecoverable = codecException.isRecoverable();
      }
      if (isTransient) {
        // Transient errors are ignored by policy: no reset, no stop.
        lastRecoveryResult = "TRANSIENT_IGNORED";
        return;
      }
      if (isRecoverable) {
        action = RecoveryAction.RESET;
      } else {
        CodecErrorCallback listener = encoderErrorCallback;
        boolean allowReset = listener != null ? listener.onEncodeError(typeError, e) : shouldReset;
        if (!callbackOwnership.isActive(lease, ownedCodec, tokenGeneration)) {
          lastRecoveryResult = "IGNORED_RETIRED";
          return;
        }
        action = allowReset && canReset() ? RecoveryAction.RESET : RecoveryAction.STOP;
      }
      if (!tryReserveRecovery(ownedCodec, tokenGeneration)) {
        lastRecoveryResult = "ALREADY_RECOVERED_OR_STALE";
        return;
      }
    } finally {
      // The old execution lease MUST end before any teardown waits for quiescence.
      callbackOwnership.endExecution(lease);
    }
    // Stage 2: hand off to the single serialized recovery owner.
    dispatchRecovery(ownedCodec, tokenGeneration, action);
  }

  /** Reserve at most one recovery for any failing codec generation. */
  private boolean tryReserveRecovery(MediaCodec failing, long generation) {
    synchronized (recoveryLock) {
      if (generation <= recoveryReservedGeneration) return false;
      if (!callbackOwnership.owns(failing, generation)) return false;
      recoveryReservedGeneration = generation;
      return true;
    }
  }

  private void dispatchRecovery(final MediaCodec failing, final long generation,
      final RecoveryAction action) {
    final long observedEpoch;
    synchronized (teardownLock) {
      if (closed) {
        lastRecoveryResult = "IGNORED_CLOSED";
        return;
      }
      if (activeRecoveryTasks > 0) {
        // One recovery owner at a time: never queue unbounded tasks.
        lastRecoveryResult = "RECOVERY_ALREADY_ACTIVE";
        return;
      }
      observedEpoch = recoveryEpoch;
      ExecutorService executor = ensureRecoveryExecutorLocked();
      activeRecoveryTasks = 1;
      try {
        executor.execute(() -> runRecovery(failing, generation, action, observedEpoch));
      } catch (RuntimeException e) {
        activeRecoveryTasks = 0;
        lastRecoveryResult = "RECOVERY_EXECUTOR_REJECTED";
        shutdownRecoveryExecutorLocked();
        Log.e(TAG, "Unable to dispatch recovery", e);
      }
    }
  }

  private ExecutorService ensureRecoveryExecutorLocked() {
    if (recoveryExecutor == null || recoveryExecutor.isShutdown()) {
      recoveryExecutor = createRecoveryExecutor();
    }
    return recoveryExecutor;
  }

  /** Explicit recovery executor lifecycle: idle executors never outlive their task. */
  private void shutdownRecoveryExecutorLocked() {
    if (activeRecoveryTasks == 0 && recoveryExecutor != null) {
      recoveryExecutor.shutdown();
      recoveryExecutor = null;
    }
  }

  private void runRecovery(final MediaCodec failing, final long generation,
      final RecoveryAction action, final long observedEpoch) {
    try {
      synchronized (teardownLock) {
        if (closed || recoveryEpoch != observedEpoch || codec != failing
            || !callbackOwnership.owns(failing, generation)
            || teardownInProgress || teardownCompleted || teardownFinalizing
            || activeRecoveryGeneration != 0L) {
          lastRecoveryResult = "ABORTED_LIFECYCLE_CHANGED";
          return;
        }
        activeRecoveryGeneration = generation;
        activeRecoveryObservedEpoch = observedEpoch;
        if (action == RecoveryAction.RESET) {
          // Transfer teardown ownership to this serialized recovery task so an
          // application stop/release cannot interleave while reset prepares a
          // replacement. No execution lease is held by this thread and no lock
          // is held across the quiescence wait inside reset().
          teardownInProgress = true;
          teardownClaimedByRecovery = true;
        }
      }
      onRecoveryStarted(failing, generation, action.name());
      if (action == RecoveryAction.STOP) {
        stop(true);
        lastRecoveryResult = "STOPPED_BY_RECOVERY_POLICY";
        return;
      }
      boolean resetOk;
      try {
        resetOk = reset();
      } catch (RuntimeException error) {
        Log.e(TAG, "Recovery reset failed", error);
        cleanupAfterFailedRecovery("RECOVERY_EXCEPTION_" + error.getClass().getSimpleName());
        return;
      }
      if (!resetOk) {
        cleanupAfterFailedRecovery(isRecoveryInvalidated()
            ? "ABORTED_LIFECYCLE_CHANGED" : "RESET_FAILED_CLEANED");
        return;
      }
      boolean abortedByStop;
      synchronized (teardownLock) {
        abortedByStop = closed || recoveryEpoch != observedEpoch;
      }
      if (abortedByStop) {
        // Application stop/release arrived during recovery preparation: tear
        // down the freshly prepared replacement instead of resurrecting it.
        lastRecoveryResult = "ABORTED_STOP_AFTER_PREPARE";
        stopInternal(true, false, false, true);
      } else {
        lastRecoveryResult = "RECOVERED";
      }
    } finally {
      synchronized (teardownLock) {
        activeRecoveryGeneration = 0L;
        activeRecoveryObservedEpoch = -1L;
        teardownClaimedByRecovery = false;
        activeRecoveryTasks = 0;
        shutdownRecoveryExecutorLocked();
      }
    }
  }

  /** Leave a safe, observable stopped state after replacement preparation fails. */
  private void cleanupAfterFailedRecovery(String reason) {
    try {
      ensureRetirementSettled();
    } catch (IllegalStateException e) {
      Log.e(TAG, "Previous retirement still pending during recovery cleanup", e);
    }
    boolean alreadyTornDown;
    MediaCodec leftover;
    synchronized (teardownLock) {
      alreadyTornDown = teardownCompleted;
      leftover = codec;
      teardownInProgress = false;
      teardownCompleted = false;
      teardownClaimedByRecovery = false;
      activeRecoveryGeneration = 0L;
    }
    // Only run teardown if there is a codec still needing cleanup; avoid a
    // second stopImp() when the recovery stopForReset() already completed.
    if (!alreadyTornDown || leftover != null || callbackOwnership.currentInstance() != null) {
      stopInternal(false, false, false, true);
    }
    lastRecoveryResult = reason;
  }

  private boolean canReset() {
    long now = TimeUtils.getCurrentTimeMillis();
    if (now - lastResetTimeMs > RESET_ATTEMPTS_WINDOW_MS) resetAttempts = 0;
    lastResetTimeMs = now;
    resetAttempts++;
    return resetAttempts <= MAX_RESET_ATTEMPTS;
  }

  public void stop() {
    stop(true);
  }

  public void stop(boolean resetTs) {
    stopInternal(resetTs, false, true, false);
  }

  /**
   * Terminal lifecycle release: closes the encoder to future automatic
   * recovery and performs exactly-once teardown.
   */
  public void release() {
    synchronized (teardownLock) {
      closed = true;
      stopEpoch += 1L;
      recoveryEpoch += 1L;
      shutdownRecoveryExecutorLocked();
    }
    stopInternal(true, false, false, true);
  }

  /** Used by subclass reset() so a recovery reset does not invalidate its own recoveryEpoch. */
  protected void stopForReset() {
    // No teardownLock is held across beginRetirement/quiescence here.
    stopInternal(false, true, false, false);
  }

  /**
   * Reserve teardown under teardownLock, then perform admission close, thread
   * unblocking and bounded quiescence wait WITHOUT holding teardownLock, then
   * reacquire the lock only to finalize state.
   */
  private void stopInternal(boolean resetTs, boolean preferRecoveryClaim,
      boolean bumpRecoveryInvalidation, boolean allowWhenClosed) {
    final MediaCodec target;
    final long expectedEpoch;
    final long expectedPostGeneration;
    synchronized (teardownLock) {
      if (bumpRecoveryInvalidation) recoveryEpoch += 1L;
      if (preferRecoveryClaim && teardownClaimedByRecovery) {
        // runRecovery() pre-set teardownInProgress=true to block competing
        // stop/release while reset prepares a replacement. This claim IS that
        // teardown reservation: consume it exactly once and execute the full
        // retirement/quiescence/teardown below, never returning early merely
        // because teardownInProgress is already true.
        if (closed || teardownCompleted || teardownFinalizing) return;
        teardownClaimedByRecovery = false;
      } else {
        if (teardownCompleted || teardownInProgress || teardownFinalizing
            || (closed && !allowWhenClosed)) return;
      }
      target = codec;
      stopEpoch += 1L;
      expectedEpoch = stopEpoch;
      teardownInProgress = true;
      if (closed) shutdownRecoveryExecutorLocked();
    }
    if (resetTs) {
      presentTimeUs = 0;
    }
    // Phase 1: close admission at the very start of stopping, before stopImp()
    // or any codec resource teardown. No callback entering now can pass owns().
    final long retiredGeneration = callbackOwnership.beginRetirement(target);
    final long expectedPostGeneration = callbackOwnership.currentGeneration();
    if (retiredGeneration > 0L) onRetirementStarted(retiredGeneration);
    running = false;
    // Phase 2: unblock admitted operations WITHOUT destroying their resources.
    // Interrupting handler/executor threads unblocks queue.take(); quitting the
    // looper stops queued work; clearing the queue drops pending frames.
    final HandlerThread thread = handlerThread;
    if (thread != null) {
      final Looper looper = thread.getLooper();
      if (looper != null) {
        looper.getThread().interrupt();
        looper.quit();
      }
      thread.interrupt();
      thread.quit();
    }
    final ExecutorService executor = executorService;
    if (executor != null) executor.shutdownNow();
    queue.clear();
    queue = new ArrayBlockingQueue<>(80);

    if (retiredGeneration > 0L) {
      // A re-entrant stop from an admitted callback/drain must NEVER release
      // the codec underneath its own active lease.
      if (callbackOwnership.hasActiveExecution(Thread.currentThread())) {
        deferTeardown("REENTRANT_STOP_DEFERRED", target, expectedEpoch, expectedPostGeneration);
        return;
      }
      CodecCallbackOwnership.QuiescenceResult result =
          callbackOwnership.awaitQuiescence(callbackQuiescenceMs());
      if (result != CodecCallbackOwnership.QuiescenceResult.QUIESCENT) {
        // Fail closed: timeout or interruption is never treated as quiescence.
        deferTeardown(result.name(), target, expectedEpoch, expectedPostGeneration);
        return;
      }
    }
    completeTeardown(target, expectedEpoch, expectedPostGeneration, "QUIESCENT");
  }

  /** Single daemon cleanup owner for non-quiescent or re-entrant teardown. */
  private void deferTeardown(String reason, final MediaCodec target,
      final long expectedEpoch, final long expectedPostGeneration) {
    Log.e(TAG, "Callback quiescence did not complete (" + reason + "); codec release deferred");
    lastTeardownResult = reason;
    synchronized (teardownLock) {
      if (deferredTeardown != null && !deferredTeardown.isDone()) return;
      if (cleanupExecutor == null) {
        cleanupExecutor = Executors.newSingleThreadExecutor(r -> {
          Thread t = new Thread(r, TAG + "-deferred-teardown");
          t.setDaemon(true);
          return t;
        });
      }
      deferredTeardown = cleanupExecutor.submit(() -> {
        // Unbounded wait is confined to this daemon thread, never to Android
        // lifecycle or callback threads. No lock is held while waiting.
        callbackOwnership.awaitQuiescenceIndefinitely();
        completeTeardown(target, expectedEpoch, expectedPostGeneration, "DEFERRED_QUIESCENT");
        synchronized (teardownLock) {
          cleanupExecutor.shutdown();
          cleanupExecutor = null;
        }
      });
    }
  }

  /**
   * Destructive teardown; runs ONLY after all admitted operations have exited.
   * Destructive work (stopImp, flush, thread joins, executor termination,
   * codec release) executes OUTSIDE teardownLock; only the finalization state
   * mutation reacquires teardownLock after revalidating identity/generation/
   * stopEpoch/ownership.
   */
  private void completeTeardown(final MediaCodec target, final long expectedEpoch,
      final long expectedPostGeneration, String result) {
    synchronized (teardownLock) {
      if (teardownCompleted || teardownFinalizing) return;
      teardownFinalizing = true;
      teardownFinalizationLatch = new CountDownLatch(1);
    }
    String outcome = result;
    boolean destroyed = false;
    try {
      if (callbackOwnership.currentInstance() == null) {
        running = false;
        try {
          stopImp();
        } catch (RuntimeException error) {
          Log.e(TAG, "stopImp failed", error);
          outcome = "STOP_IMP_FAILED_" + error.getClass().getSimpleName();
        }
        final HandlerThread thread = handlerThread;
        if (thread != null) {
          if (target != null) {
            try {
              target.flush();
            } catch (IllegalStateException ignored) { }
          }
          final Looper looper = thread.getLooper();
          if (looper != null) {
            try {
              looper.getThread().join(500);
            } catch (Exception ignored) { }
          }
        }
        final ExecutorService executor = executorService;
        if (executor != null) {
          try {
            executor.awaitTermination(500, TimeUnit.MILLISECONDS);
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
        }
        queue.clear();
        queue = new ArrayBlockingQueue<>(80);
        releaseQuietly(target);
        destroyed = true;
      } else {
        // A replacement already owns encoder state: release ONLY the retired
        // MediaCodec instance, never stopImp or the new handler/queue.
        releaseQuietly(target);
        destroyed = true;
        Log.i(TAG, "Teardown released retired codec only; replacement already installed");
      }
    } finally {
      synchronized (teardownLock) {
        boolean validFinalization = codec == target
            && stopEpoch == expectedEpoch
            && callbackOwnership.currentInstance() == null
            && callbackOwnership.currentGeneration() == expectedPostGeneration;
        if (validFinalization && destroyed) {
          codec = null;
          prepared = false;
          oldTimeStamp = 0L;
          lastTeardownResult = outcome;
          teardownCompleted = true;
          teardownInProgress = false;
        } else if (destroyed) {
          Log.i(TAG, "Teardown finalization observed newer lifecycle state; replacement preserved");
        }
        teardownFinalizing = false;
        teardownFinalizationLatch.countDown();
      }
    }
  }

  /** Release a partially prepared, unregistered codec without touching teardown state. */
  protected void releaseUnpreparedCodec(MediaCodec partial) {
    if (partial != null && callbackOwnership.currentInstance() != partial) {
      releaseQuietly(partial);
      if (codec == partial) codec = null;
    }
  }

  private static void releaseQuietly(MediaCodec target) {
    try {
      if (target != null) {
        target.stop();
        target.release();
      }
    } catch (IllegalStateException | NullPointerException ignored) { }
  }

  protected abstract MediaCodecInfo chooseEncoder(String mime);

  protected void getDataFromEncoder() throws IllegalStateException {
    getDataFromEncoder(codec, callbackOwnership.currentGeneration());
  }

  /**
   * Synchronous drain. A single execution lease covers the ENTIRE codec access,
   * including both dequeues, so retirement always accounts for an in-progress
   * dequeue and can never release the codec underneath it.
   */
  protected void getDataFromEncoder(MediaCodec owned, long tokenGeneration) throws IllegalStateException {
    if (type == AudioCodec.G711) {
      processG711();
      return;
    }
    if (owned == null || !callbackOwnership.owns(owned, tokenGeneration)) return;
    long lease = callbackOwnership.beginExecution(owned, tokenGeneration);
    if (lease == 0L) return;
    try {
      if (isBufferMode) {
        int inBufferIndex = owned.dequeueInputBuffer(0);
        if (inBufferIndex >= 0 && callbackOwnership.isActive(lease, owned, tokenGeneration)) {
          dispatchInput(owned, inBufferIndex, tokenGeneration, lease);
        }
      }
      while (running && callbackOwnership.isActive(lease, owned, tokenGeneration)) {
        int outBufferIndex = owned.dequeueOutputBuffer(bufferInfo, 0);
        if (!callbackOwnership.isActive(lease, owned, tokenGeneration)) break;
        if (outBufferIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
          MediaFormat mediaFormat = owned.getOutputFormat();
          dispatchFormat(owned, mediaFormat, tokenGeneration, lease);
        } else if (outBufferIndex >= 0) {
          dispatchOutput(owned, outBufferIndex, bufferInfo, tokenGeneration, lease);
        } else {
          break;
        }
      }
    } finally {
      callbackOwnership.endExecution(lease);
    }
  }

  protected abstract Frame getInputFrame() throws InterruptedException;

  protected abstract long calculatePts(Frame frame, long presentTimeUs);

  /** Single admitted dispatch path for async callbacks and synchronous drain. */
  private void dispatchInput(@NonNull MediaCodec mediaCodec, int inBufferIndex,
      long tokenGeneration, long lease) throws IllegalStateException {
    if (!callbackOwnership.isActive(lease, mediaCodec, tokenGeneration)) return;
    inputAvailable(mediaCodec, inBufferIndex, tokenGeneration, lease);
  }

  private void dispatchOutput(@NonNull MediaCodec mediaCodec, int outBufferIndex,
      @NonNull MediaCodec.BufferInfo bufferInfo, long tokenGeneration, long lease) throws IllegalStateException {
    if (!callbackOwnership.isActive(lease, mediaCodec, tokenGeneration)) return;
    outputAvailable(mediaCodec, outBufferIndex, bufferInfo, tokenGeneration, lease);
  }

  private void dispatchFormat(@NonNull MediaCodec mediaCodec, @NonNull MediaFormat mediaFormat,
      long tokenGeneration, long lease) {
    if (!callbackOwnership.isActive(lease, mediaCodec, tokenGeneration)) return;
    formatChanged(mediaCodec, mediaFormat);
  }

  private void processInput(@NonNull ByteBuffer byteBuffer, @NonNull MediaCodec mediaCodec,
      int inBufferIndex, long tokenGeneration, long lease) throws IllegalStateException {
    try {
      Frame frame = getInputFrame();
      while (frame == null) frame = getInputFrame();
      // Retirement may have completed while getInputFrame() blocked.
      if (!callbackOwnership.isActive(lease, mediaCodec, tokenGeneration)) return;
      byteBuffer.clear();
      int size = Math.max(0, Math.min(frame.getSize(), byteBuffer.remaining()));
      byteBuffer.put(frame.getBuffer(), frame.getOffset(), size);
      long pts = calculatePts(frame, presentTimeUs);
      if (!callbackOwnership.isActive(lease, mediaCodec, tokenGeneration)) return;
      mediaCodec.queueInputBuffer(inBufferIndex, 0, size, pts, 0);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } catch (NullPointerException | IndexOutOfBoundsException e) {
      Log.i(TAG, "Encoding error", e);
    }
  }

  protected abstract boolean checkBuffer(@NonNull ByteBuffer byteBuffer,
      @NonNull MediaCodec.BufferInfo bufferInfo);

  protected abstract void sendBuffer(@NonNull ByteBuffer byteBuffer,
      @NonNull MediaCodec.BufferInfo bufferInfo);

  private void processOutput(@NonNull ByteBuffer byteBuffer, @NonNull MediaCodec mediaCodec,
      int outBufferIndex, @NonNull MediaCodec.BufferInfo bufferInfo,
      long tokenGeneration, long lease) throws IllegalStateException {
    // Final downstream admission check: a callback already inside getOutputBuffer
    // when retirement began must never forward a frame or format afterwards.
    boolean active = callbackOwnership.isActive(lease, mediaCodec, tokenGeneration);
    if (active && checkBuffer(byteBuffer, bufferInfo)) {
      if (callbackOwnership.isActive(lease, mediaCodec, tokenGeneration)) {
        sendBuffer(byteBuffer, bufferInfo);
      }
    }
    try {
      mediaCodec.releaseOutputBuffer(outBufferIndex, false);
    } catch (IllegalStateException e) {
      if (callbackOwnership.isActive(lease, mediaCodec, tokenGeneration)) throw e;
    }
  }

  public void forceCodecType(CodecUtil.CodecType codecType) {
    this.codecType = codecType;
  }

  public boolean isRunning() {
    return running;
  }

  @Override
  public void inputAvailable(@NonNull MediaCodec mediaCodec, int inBufferIndex)
      throws IllegalStateException {
    inputAvailable(mediaCodec, inBufferIndex, 0L, 0L);
  }

  private void inputAvailable(@NonNull MediaCodec mediaCodec, int inBufferIndex,
      long tokenGeneration, long lease) throws IllegalStateException {
    if (lease != 0L && !callbackOwnership.isActive(lease, mediaCodec, tokenGeneration)) return;
    ByteBuffer byteBuffer;
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
      byteBuffer = mediaCodec.getInputBuffer(inBufferIndex);
    } else {
      byteBuffer = mediaCodec.getInputBuffers()[inBufferIndex];
    }
    processInput(byteBuffer, mediaCodec, inBufferIndex, tokenGeneration, lease);
  }

  @Override
  public void outputAvailable(@NonNull MediaCodec mediaCodec, int outBufferIndex,
      @NonNull MediaCodec.BufferInfo bufferInfo) throws IllegalStateException {
    outputAvailable(mediaCodec, outBufferIndex, bufferInfo, 0L, 0L);
  }

  private void outputAvailable(@NonNull MediaCodec mediaCodec, int outBufferIndex,
      @NonNull MediaCodec.BufferInfo bufferInfo, long tokenGeneration, long lease) throws IllegalStateException {
    if (lease != 0L && !callbackOwnership.isActive(lease, mediaCodec, tokenGeneration)) return;
    ByteBuffer byteBuffer;
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
      byteBuffer = mediaCodec.getOutputBuffer(outBufferIndex);
    } else {
      byteBuffer = mediaCodec.getOutputBuffers()[outBufferIndex];
    }
    processOutput(byteBuffer, mediaCodec, outBufferIndex, bufferInfo, tokenGeneration, lease);
  }

  @RequiresApi(api = Build.VERSION_CODES.M)
  private void createAsyncCallback(long tokenGeneration) {
    callback = new MediaCodec.Callback() {
      @Override
      public void onInputBufferAvailable(@NonNull MediaCodec mediaCodec, int inBufferIndex) {
        long lease = callbackOwnership.beginExecution(mediaCodec, tokenGeneration);
        if (lease == 0L) return;
        IllegalStateException failure = null;
        try {
          dispatchInput(mediaCodec, inBufferIndex, tokenGeneration, lease);
        } catch (IllegalStateException e) {
          failure = e;
        } finally {
          callbackOwnership.endExecution(lease);
        }
        if (failure != null) {
          Log.i(TAG, "Encoding error", failure);
          reloadCodec(failure, mediaCodec, tokenGeneration);
        }
      }

      @Override
      public void onOutputBufferAvailable(@NonNull MediaCodec mediaCodec, int outBufferIndex,
          @NonNull MediaCodec.BufferInfo bufferInfo) {
        long lease = callbackOwnership.beginExecution(mediaCodec, tokenGeneration);
        if (lease == 0L) return;
        IllegalStateException failure = null;
        try {
          dispatchOutput(mediaCodec, outBufferIndex, bufferInfo, tokenGeneration, lease);
        } catch (IllegalStateException e) {
          failure = e;
        } finally {
          callbackOwnership.endExecution(lease);
        }
        if (failure != null) {
          Log.i(TAG, "Encoding error", failure);
          reloadCodec(failure, mediaCodec, tokenGeneration);
        }
      }

      @Override
      public void onError(@NonNull MediaCodec mediaCodec, @NonNull MediaCodec.CodecException e) {
        long lease = callbackOwnership.beginExecution(mediaCodec, tokenGeneration);
        if (lease == 0L) return;
        try {
          if (callbackOwnership.isActive(lease, mediaCodec, tokenGeneration)) {
            Log.e(TAG, "Error", e);
            CodecErrorCallback listener = encoderErrorCallback;
            if (listener != null && callbackOwnership.isActive(lease, mediaCodec, tokenGeneration)) {
              listener.onCodecError(typeError, e);
            }
          }
        } finally {
          callbackOwnership.endExecution(lease);
        }
      }

      @Override
      public void onOutputFormatChanged(@NonNull MediaCodec mediaCodec,
          @NonNull MediaFormat mediaFormat) {
        long lease = callbackOwnership.beginExecution(mediaCodec, tokenGeneration);
        if (lease == 0L) return;
        try {
          dispatchFormat(mediaCodec, mediaFormat, tokenGeneration, lease);
        } finally {
          callbackOwnership.endExecution(lease);
        }
      }
    };
  }

  private void processG711() {
    try {
      Frame frame = getInputFrame();
      while (frame == null) frame = getInputFrame();
      byte[] data = g711Codec.encode(frame.getBuffer(), frame.getOffset(), frame.getSize());
      ByteBuffer buffer = ByteBuffer.wrap(data, 0, data.length);
      bufferInfo.presentationTimeUs = calculatePts(frame, presentTimeUs);
      bufferInfo.size = data.length;
      bufferInfo.offset = 0;
      sendBuffer(buffer, bufferInfo);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } catch (NullPointerException | IndexOutOfBoundsException e) {
      Log.i(TAG, "Encoding error", e);
    }
  }
}
