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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Created by pedro on 18/09/19.
 */
public abstract class BaseEncoder implements EncoderCallback {

  private static final int MAX_RESET_ATTEMPTS = 3;
  private static final long RESET_ATTEMPTS_WINDOW_MS = 30_000;
  /** Safety bound for draining admitted callbacks; correctness does NOT rely on join(500). */
  private static final long CALLBACK_QUIESCENCE_MS = CodecCallbackOwnership.DEFAULT_QUIESCENCE_MS;

  protected String TAG = "BaseEncoder";
  protected final G711Codec g711Codec = new G711Codec();
  private final MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();
  private HandlerThread handlerThread;
  private volatile ExecutorService executorService;
  protected BlockingQueue<Frame> queue = new ArrayBlockingQueue<>(80);
  protected volatile MediaCodec codec;
  /** Immutable per-codec ownership fence for async callbacks and synchronous drain. */
  private final CodecCallbackOwnership<MediaCodec> callbackOwnership = new CodecCallbackOwnership<>();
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

  public void setEncoderErrorCallback(CodecErrorCallback encoderErrorCallback) {
    this.encoderErrorCallback = encoderErrorCallback;
  }

  public void setTimestampMode(TimestampMode timestampMode) {
    if (isRunning()) return;
    this.timestampMode = timestampMode;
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

  protected void setCallback() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && type != AudioCodec.G711 && codec != null) {
      final long tokenGeneration = callbackOwnership.register(codec);
      handlerThread = new HandlerThread(TAG);
      handlerThread.start();
      handler = new Handler(handlerThread.getLooper());
      createAsyncCallback(tokenGeneration);
      codec.setCallback(callback, handler);
    }
  }

  private void initCodec() {
    final MediaCodec ownedCodec = codec;
    final long tokenGeneration = ownedCodec != null && type != AudioCodec.G711
        ? (callbackOwnership.currentInstance() == ownedCodec
            ? callbackOwnership.currentGeneration() : callbackOwnership.register(ownedCodec))
        : 0L;
    running = true;
    if (type != AudioCodec.G711) codec.start();
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || type == AudioCodec.G711) {
      executorService = Executors.newSingleThreadExecutor();
      executorService.submit(() -> {
        while (running) {
          try {
            getDataFromEncoder(ownedCodec, tokenGeneration);
          } catch (IllegalStateException e) {
            Log.i(TAG, "Encoding error", e);
            new Thread(() -> reloadCodec(e), TAG + " recovery").start();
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

  private void reloadCodec(IllegalStateException e) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
      if (e instanceof MediaCodec.CodecException) {
        if (((MediaCodec.CodecException) e).isTransient()) {
          return;
        }
        if (((MediaCodec.CodecException) e).isRecoverable()) {
          reset();
          return;
        }
      }
    }
    //Sometimes encoder crash, we will try recover it. Reset encoder a time if crash
    CodecErrorCallback callback = encoderErrorCallback;
    if (callback != null) shouldReset = callback.onEncodeError(typeError, e);
    if (shouldReset && canReset()) {
      Log.e(TAG, typeError.name() + ". Encoder crashed, trying to recover it", e);
      reset();
    } else {
      Log.e(TAG, typeError.name() + ". Encoder crashed, stopping it", e);
      stop();
    }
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
    if (resetTs) {
      presentTimeUs = 0;
    }
    // Phase 1: close callback admission at the very start of stopping, before
    // stopImp(), unblocking or any codec operation. No callback entering from
    // here on can pass the ownership check (Race A).
    final long retiredGeneration = callbackOwnership.beginRetirement(codec);
    running = false;
    stopImp();
    // Phase 2: unblock already-admitted callbacks so they can exit their
    // downstream processing before we wait for quiescence (no lock held here).
    final HandlerThread thread = handlerThread;
    if (thread != null) {
      if (thread.getLooper() != null) {
        thread.getLooper().getThread().interrupt();
        thread.getLooper().quit();
      }
      thread.quit();
    }
    final ExecutorService executor = executorService;
    if (executor != null) executor.shutdownNow();
    queue.clear();
    queue = new ArrayBlockingQueue<>(80);
    if (retiredGeneration > 0L) callbackOwnership.awaitQuiescence(CALLBACK_QUIESCENCE_MS);
    // Phase 3: legacy bounded joins are cleanup aids, never correctness proof.
    if (thread != null) {
      if (codec != null) {
        try {
          codec.flush();
        } catch (IllegalStateException ignored) { }
      }
      try {
        thread.getLooper().getThread().join(500);
      } catch (Exception ignored) { }
    }
    if (executor != null) {
      try {
        executor.awaitTermination(500, TimeUnit.MILLISECONDS);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }
    try {
      codec.stop();
      codec.release();
      codec = null;
    } catch (IllegalStateException | NullPointerException e) {
      codec = null;
    }
    prepared = false;
    oldTimeStamp = 0L;
  }

  protected abstract MediaCodecInfo chooseEncoder(String mime);

  protected void getDataFromEncoder() throws IllegalStateException {
    getDataFromEncoder(codec, callbackOwnership.currentGeneration());
  }

  protected void getDataFromEncoder(MediaCodec owned, long tokenGeneration) throws IllegalStateException {
    if (type == AudioCodec.G711) {
      processG711();
      return;
    }
    if (owned == null || !callbackOwnership.owns(owned, tokenGeneration)) return;
    if (isBufferMode) {
      int inBufferIndex = owned.dequeueInputBuffer(0);
      if (inBufferIndex >= 0) {
        long lease = callbackOwnership.beginExecution(owned, tokenGeneration);
        if (lease != 0L) {
          try {
            dispatchInput(owned, inBufferIndex, tokenGeneration, lease);
          } finally {
            callbackOwnership.endExecution(lease);
          }
        }
      }
    }
    while (running && callbackOwnership.owns(owned, tokenGeneration)) {
      int outBufferIndex = owned.dequeueOutputBuffer(bufferInfo, 0);
      if (!callbackOwnership.owns(owned, tokenGeneration)) break;
      long lease = callbackOwnership.beginExecution(owned, tokenGeneration);
      if (lease == 0L) break;
      try {
        if (outBufferIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
          MediaFormat mediaFormat = owned.getOutputFormat();
          dispatchFormat(owned, mediaFormat, tokenGeneration, lease);
        } else if (outBufferIndex >= 0) {
          dispatchOutput(owned, outBufferIndex, bufferInfo, tokenGeneration, lease);
        } else {
          break;
        }
      } finally {
        callbackOwnership.endExecution(lease);
      }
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
        if (failure != null && callbackOwnership.owns(mediaCodec, tokenGeneration)) {
          Log.i(TAG, "Encoding error", failure);
          reloadCodec(failure);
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
        if (failure != null && callbackOwnership.owns(mediaCodec, tokenGeneration)) {
          Log.i(TAG, "Encoding error", failure);
          reloadCodec(failure);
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
