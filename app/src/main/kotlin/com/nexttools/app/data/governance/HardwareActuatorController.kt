package com.nexttools.app.data.governance

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import com.nexttools.app.domain.model.FlashlightMode
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Controlador dedicado de actuadores físicos del equipo:
 * - Linterna trasera LED (Fija, SOS Morse, Estrobo) sin permiso de cámara.
 * - Limpieza acústica del altavoz (165 Hz + armónicos) con restauración de volumen original.
 * - Prueba de altavoz estéreo (canal izquierdo y derecho independientes) segura para hilos.
 */
class HardwareActuatorController(private val context: Context) {

  private val cameraManager by lazy {
    context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
  }
  private val audioManager by lazy {
    context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
  }

  private val audioPlaybackMutex = Mutex()
  private val audioStateLock = Any()
  private val playbackGeneration = AtomicLong(0L)

  @Volatile private var torchCameraId: String? = null
  @Volatile private var activeAudioTrack: AudioTrack? = null

  fun detectBackFlashCameraId(): String? =
    try {
      val cm = cameraManager ?: return null
      cm.cameraIdList
        .firstOrNull { id ->
          val chars = cm.getCameraCharacteristics(id)
          val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
          val lensFacing = chars.get(CameraCharacteristics.LENS_FACING)
          hasFlash && lensFacing == CameraCharacteristics.LENS_FACING_BACK
        }
        ?.also { torchCameraId = it }
    } catch (_: Exception) {
      null
    }

  fun setFlashlightState(enabled: Boolean): Boolean {
    val cm = cameraManager ?: return false
    val id = torchCameraId ?: detectBackFlashCameraId() ?: return false
    return try {
      cm.setTorchMode(id, enabled)
      true
    } catch (_: Exception) {
      false
    }
  }

  suspend fun runFlashlightPattern(mode: FlashlightMode) =
    withContext(Dispatchers.Default) {
      if (mode != FlashlightMode.SOS && mode != FlashlightMode.ESTROBO) return@withContext
      try {
        while (isActive) {
          if (mode == FlashlightMode.ESTROBO) {
            setFlashlightState(true)
            delay(110L)
            setFlashlightState(false)
            delay(110L)
          } else {
            val pattern = listOf(180L, 180L, 180L, 520L, 520L, 520L, 180L, 180L, 180L)
            for (onDuration in pattern) {
              if (!isActive) break
              setFlashlightState(true)
              delay(onDuration)
              setFlashlightState(false)
              delay(180L)
            }
            delay(750L)
          }
        }
      } finally {
        setFlashlightState(false)
      }
    }

  suspend fun runSpeakerWaterEjection(durationSeconds: Int = 6): String =
    withContext(Dispatchers.Default) {
      stopSpeakerAudio()
      audioPlaybackMutex.withLock {
        val myGen = playbackGeneration.incrementAndGet()
        val (originalVol, adjusted) = ensureAudibleVolume(0.6)

        val sampleRate = 44100
        val chunkSamples = sampleRate / 10
        val minBufBytes =
          AudioTrack.getMinBufferSize(
              sampleRate,
              AudioFormat.CHANNEL_OUT_MONO,
              AudioFormat.ENCODING_PCM_16BIT,
            )
            .coerceAtLeast(chunkSamples * 2)

        val track = buildStreamTrack(sampleRate, AudioFormat.CHANNEL_OUT_MONO, minBufBytes)
        synchronized(audioStateLock) { activeAudioTrack = track }
        val chunk = ShortArray(chunkSamples)
        var sampleCursor = 0L
        val totalSamples = sampleRate.toLong() * durationSeconds.toLong()

        try {
          track.play()
          while (isActive && playbackGeneration.get() == myGen && sampleCursor < totalSamples) {
            for (i in 0 until chunkSamples) {
              val t = (sampleCursor + i).toDouble() / sampleRate.toDouble()
              val pulse = 0.65 + 0.35 * sin(2.0 * PI * 4.0 * t)
              val composite =
                0.55 * sin(2.0 * PI * 165.0 * t) +
                  0.30 * sin(2.0 * PI * 330.0 * t) +
                  0.15 * sin(2.0 * PI * 495.0 * t)
              chunk[i] = (composite * pulse * Short.MAX_VALUE * 0.92).toInt().toShort()
            }
            val written = runCatching { track.write(chunk, 0, chunkSamples) }.getOrDefault(-1)
            if (written < 0) break
            sampleCursor += chunkSamples
          }
          "Limpieza acústica del altavoz finalizada."
        } finally {
          releaseOwnedTrackSafely(track)
          if (adjusted) restoreVolume(originalVol)
        }
      }
    }

  suspend fun runStereoSpeakerTest(): String =
    withContext(Dispatchers.Default) {
      stopSpeakerAudio()
      audioPlaybackMutex.withLock {
        val myGen = playbackGeneration.incrementAndGet()
        val (originalVol, adjusted) = ensureAudibleVolume(0.5)

        val sampleRate = 44100
        val framesPerChunk = sampleRate / 10
        val minBufBytes =
          AudioTrack.getMinBufferSize(
              sampleRate,
              AudioFormat.CHANNEL_OUT_STEREO,
              AudioFormat.ENCODING_PCM_16BIT,
            )
            .coerceAtLeast(framesPerChunk * 4)

        val track = buildStreamTrack(sampleRate, AudioFormat.CHANNEL_OUT_STEREO, minBufBytes)
        synchronized(audioStateLock) { activeAudioTrack = track }
        val stereoChunk = ShortArray(framesPerChunk * 2)

        suspend fun playChannelTone(left: Boolean, right: Boolean, freqHz: Double, chunks: Int) {
          var cursor = 0L
          repeat(chunks) {
            if (!isActive || playbackGeneration.get() != myGen) return
            for (i in 0 until framesPerChunk) {
              val t = (cursor + i).toDouble() / sampleRate.toDouble()
              val sample = (sin(2.0 * PI * freqHz * t) * Short.MAX_VALUE * 0.65).toInt().toShort()
              stereoChunk[i * 2] = if (left) sample else 0
              stereoChunk[i * 2 + 1] = if (right) sample else 0
            }
            val written = runCatching { track.write(stereoChunk, 0, stereoChunk.size) }.getOrDefault(-1)
            if (written < 0) return
            cursor += framesPerChunk
          }
        }

        try {
          track.play()
          playChannelTone(left = true, right = false, freqHz = 440.0, chunks = 16)
          if (isActive && playbackGeneration.get() == myGen) {
            delay(250L)
            playChannelTone(left = false, right = true, freqHz = 587.33, chunks = 16)
          }
          "Prueba estéreo completada (Izquierdo → Derecho)."
        } finally {
          releaseOwnedTrackSafely(track)
          if (adjusted) restoreVolume(originalVol)
        }
      }
    }

  /**
   * Señaliza detención inmediata y pausa/vacía el buffer de forma segura para hilos.
   * Nunca invoca release() desde otro hilo mientras write() podría estar activo; la liberación
   * definitiva ocurre exclusivamente en el bloque finally del hilo propietario.
   */
  fun stopSpeakerAudio() {
    playbackGeneration.incrementAndGet()
    synchronized(audioStateLock) {
      val track = activeAudioTrack ?: return
      runCatching {
        if (track.state == AudioTrack.STATE_INITIALIZED) {
          track.pause()
          track.flush()
        }
      }
    }
  }

  private fun releaseOwnedTrackSafely(track: AudioTrack) {
    synchronized(audioStateLock) {
      if (activeAudioTrack === track) {
        activeAudioTrack = null
      }
      runCatching {
        if (track.state == AudioTrack.STATE_INITIALIZED) {
          track.pause()
          track.flush()
        }
        track.release()
      }
    }
  }

  private fun buildStreamTrack(sampleRate: Int, channelMask: Int, bufferBytes: Int): AudioTrack =
    AudioTrack.Builder()
      .setAudioAttributes(
        AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_MEDIA)
          .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
          .build()
      )
      .setAudioFormat(
        AudioFormat.Builder()
          .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
          .setSampleRate(sampleRate)
          .setChannelMask(channelMask)
          .build()
      )
      .setBufferSizeInBytes(bufferBytes)
      .setTransferMode(AudioTrack.MODE_STREAM)
      .build()

  private fun ensureAudibleVolume(ratio: Double): Pair<Int, Boolean> {
    val am = audioManager ?: return 0 to false
    val original = am.getStreamVolume(AudioManager.STREAM_MUSIC)
    val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    if (original > 0) return original to false
    val changed =
      runCatching {
          am.setStreamVolume(AudioManager.STREAM_MUSIC, (max * ratio).toInt().coerceAtLeast(1), 0)
          true
        }
        .getOrDefault(false)
    return original to changed
  }

  private fun restoreVolume(originalVol: Int) {
    runCatching { audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, originalVol, 0) }
  }
}
