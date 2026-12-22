package com.nexttools.app.data.governance

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.nexttools.app.core.resilience.LivenessWatchdogPolicy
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

  /**
   * Ejecuta patrones SOS / Estrobo con disyuntor de protección: si el LED falla 3 veces seguidas
   * (ej. cámara ocupada o sobrecalentamiento) o supera 10 min, detiene el bucle y devuelve el motivo.
   */
  suspend fun runFlashlightPattern(mode: FlashlightMode): String? =
    withContext(Dispatchers.Default) {
      if (mode != FlashlightMode.SOS && mode != FlashlightMode.ESTROBO) return@withContext null
      var consecutiveFailures = 0
      val startedAtMs = SystemClock.elapsedRealtime()
      try {
        while (isActive) {
          if (SystemClock.elapsedRealtime() - startedAtMs >= LivenessWatchdogPolicy.FLASH_MAX_PATTERN_MS) {
            return@withContext "Linterna apagada automáticamente tras 10 minutos para evitar sobrecalentamiento."
          }
          if (mode == FlashlightMode.ESTROBO) {
            if (!setFlashlightState(true)) consecutiveFailures++ else consecutiveFailures = 0
            if (LivenessWatchdogPolicy.shouldTripFlashlightBreaker(consecutiveFailures)) {
              return@withContext "La linterna se detuvo porque el flash dejó de responder o está ocupado por otra app."
            }
            delay(110L)
            setFlashlightState(false)
            delay(110L)
          } else {
            val pattern = listOf(180L, 180L, 180L, 520L, 520L, 520L, 180L, 180L, 180L)
            for (onDuration in pattern) {
              if (!isActive) break
              if (!setFlashlightState(true)) consecutiveFailures++ else consecutiveFailures = 0
              if (LivenessWatchdogPolicy.shouldTripFlashlightBreaker(consecutiveFailures)) {
                return@withContext "La linterna SOS se detuvo porque el flash dejó de responder o está protegido por temperatura."
              }
              delay(onDuration)
              setFlashlightState(false)
              delay(180L)
            }
            delay(750L)
          }
        }
        null
      } finally {
        setFlashlightState(false)
      }
    }

  suspend fun runSpeakerWaterEjection(durationSeconds: Int = 6): String =
    withContext(Dispatchers.IO) {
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
          if (track.state != AudioTrack.STATE_INITIALIZED) {
            return@withLock "No se pudo iniciar la salida de audio; mantén NextTools en primer plano."
          }
          track.play()
          var writeFailed = false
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
            if (written < 0) {
              writeFailed = true
              break
            }
            sampleCursor += chunkSamples
          }
          when {
            writeFailed -> "La salida de audio fue interrumpida por el sistema; mantén NextTools en primer plano."
            playbackGeneration.get() != myGen || !isActive -> "Limpieza acústica detenida al cambiar de pantalla o cancelar."
            else -> "Limpieza acústica del altavoz finalizada."
          }
        } finally {
          releaseOwnedTrackSafely(track)
          if (adjusted) restoreVolume(originalVol)
        }
      }
    }

  suspend fun runStereoSpeakerTest(): String =
    withContext(Dispatchers.IO) {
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

        var writeFailed = false
        suspend fun playChannelTone(left: Boolean, right: Boolean, freqHz: Double, chunks: Int) {
          var cursor = 0L
          repeat(chunks) {
            if (!isActive || playbackGeneration.get() != myGen || writeFailed) return
            for (i in 0 until framesPerChunk) {
              val t = (cursor + i).toDouble() / sampleRate.toDouble()
              val sample = (sin(2.0 * PI * freqHz * t) * Short.MAX_VALUE * 0.65).toInt().toShort()
              stereoChunk[i * 2] = if (left) sample else 0
              stereoChunk[i * 2 + 1] = if (right) sample else 0
            }
            val written = runCatching { track.write(stereoChunk, 0, stereoChunk.size) }.getOrDefault(-1)
            if (written < 0) {
              writeFailed = true
              return
            }
            cursor += framesPerChunk
          }
        }

        try {
          if (track.state != AudioTrack.STATE_INITIALIZED) {
            return@withLock "No se pudo iniciar la prueba estéreo; mantén NextTools en primer plano."
          }
          track.play()
          playChannelTone(left = true, right = false, freqHz = 440.0, chunks = 16)
          if (!writeFailed && isActive && playbackGeneration.get() == myGen) {
            delay(250L)
            playChannelTone(left = false, right = true, freqHz = 587.33, chunks = 16)
          }
          when {
            writeFailed -> "La salida de audio fue restringida por el sistema; mantén NextTools en primer plano."
            playbackGeneration.get() != myGen || !isActive -> "Prueba estéreo detenida al pasar a segundo plano o cancelar."
            else -> "Prueba estéreo enviada (Izquierdo → Derecho). Confirma abajo si escuchaste ambos lados."
          }
        } finally {
          releaseOwnedTrackSafely(track)
          if (adjusted) restoreVolume(originalVol)
        }
      }
    }

  /**
   * Prueba real y suave del auricular superior de llamadas (earpiece), enrutando el tono
   * al canal de voz para que puedas acercar el teléfono al oído y verificar si funciona.
   */
  suspend fun runEarpieceCallTest(): String =
    withContext(Dispatchers.IO) {
      stopSpeakerAudio()
      audioPlaybackMutex.withLock {
        val myGen = playbackGeneration.incrementAndGet()
        val am = audioManager ?: return@withLock "No se pudo acceder al sistema de audio."
        val hasEarpiece =
          runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE } }
            .getOrDefault(true)
        if (!hasEarpiece) {
          return@withLock "Este equipo no reporta auricular superior de llamadas independiente."
        }
        val prevMode = runCatching { am.mode }.getOrDefault(AudioManager.MODE_NORMAL)
        @Suppress("DEPRECATION")
        val prevSpeaker = runCatching { am.isSpeakerphoneOn }.getOrDefault(false)
        val sampleRate = 16_000
        val chunkSamples = sampleRate / 10
        val minBufBytes =
          AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            .coerceAtLeast(chunkSamples * 2)

        val track =
          AudioTrack.Builder()
            .setAudioAttributes(
              AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            )
            .setAudioFormat(
              AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()
            )
            .setBufferSizeInBytes(minBufBytes)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        synchronized(audioStateLock) { activeAudioTrack = track }
        val chunk = ShortArray(chunkSamples)

        try {
          if (track.state != AudioTrack.STATE_INITIALIZED) {
            return@withLock "No se pudo iniciar la prueba del auricular; mantén NextTools en primer plano."
          }
          runCatching { am.mode = AudioManager.MODE_IN_COMMUNICATION }
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
              val earpiece = am.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
              if (earpiece != null) am.setCommunicationDevice(earpiece)
            }
          } else {
            @Suppress("DEPRECATION")
            runCatching { am.isSpeakerphoneOn = false }
          }
          track.play()
          var writeFailed = false
          for ((freqHz, chunks) in listOf(523.25 to 12, 659.25 to 12)) {
            if (writeFailed || !isActive || playbackGeneration.get() != myGen) break
            var cursor = 0L
            repeat(chunks) {
              if (writeFailed || !isActive || playbackGeneration.get() != myGen) return@repeat
              for (i in 0 until chunkSamples) {
                val t = (cursor + i).toDouble() / sampleRate.toDouble()
                chunk[i] = (sin(2.0 * PI * freqHz * t) * Short.MAX_VALUE * 0.42).toInt().toShort()
              }
              if (runCatching { track.write(chunk, 0, chunkSamples) }.getOrDefault(-1) < 0) {
                writeFailed = true
                return@repeat
              }
              cursor += chunkSamples
            }
            if (!writeFailed) delay(140L)
          }
          when {
            writeFailed -> "La salida del auricular fue restringida por el sistema; mantén NextTools en primer plano."
            playbackGeneration.get() != myGen || !isActive -> "Prueba de auricular detenida al pasar a segundo plano o cancelar."
            else -> "Prueba de auricular de llamada finalizada. Confirma abajo si escuchaste el tono al acercarlo al oído."
          }
        } finally {
          releaseOwnedTrackSafely(track)
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) runCatching { am.clearCommunicationDevice() }
          @Suppress("DEPRECATION")
          runCatching { am.isSpeakerphoneOn = prevSpeaker }
          runCatching { am.mode = prevMode }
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
    val target = (max * ratio).toInt().coerceAtLeast(1)
    val changed =
      runCatching {
          am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
          // Android 17 ignora silenciosamente cambios de volumen fuera de primer plano: verificar efecto real
          am.getStreamVolume(AudioManager.STREAM_MUSIC) > original
        }
        .getOrDefault(false)
    return original to changed
  }

  private fun restoreVolume(originalVol: Int) {
    runCatching { audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, originalVol, 0) }
  }

  /**
   * Ejecuta 3 pulsos de prueba en el motor de vibración distinguiendo si el equipo carece de motor físico (`null`).
   * Devuelve `Pair(resultado, mensajeUsuario)` donde resultado es `true` (enviado), `false` (error) o `null` (no incluido).
   */
  fun runVibrationTest(): Pair<Boolean?, String> =
    runCatching {
      val vibrator =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
          @Suppress("DEPRECATION")
          context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
      if (vibrator == null || !vibrator.hasVibrator()) {
        return@runCatching null to "Este dispositivo no incluye motor físico de vibración."
      }
      val timings = longArrayOf(0L, 180L, 90L, 180L, 90L, 260L)
      val effect =
        if (vibrator.hasAmplitudeControl()) VibrationEffect.createWaveform(timings, intArrayOf(0, 255, 0, 255, 0, 255), -1)
        else VibrationEffect.createWaveform(timings, -1)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
      } else {
        @Suppress("DEPRECATION")
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
          .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        @Suppress("DEPRECATION")
        vibrator.vibrate(effect, attrs)
      }
      true to "Prueba de motor háptico enviada a máxima potencia (3 pulsos)."
    }.getOrElse { false to "No fue posible activar el motor de vibración." }
}
