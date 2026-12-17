package com.nexttools.app.data.sensors

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.nexttools.app.domain.insights.HumanInsightsEngine
import com.nexttools.app.domain.model.SoundMeterSnapshot
import kotlin.coroutines.coroutineContext
import kotlin.math.log10
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive

/**
 * Repositorio de sonómetro (decibelímetro) 100% local en memoria RAM.
 *
 * Privacidad por diseño:
 * - Solo se activa bajo petición explícita del usuario tras otorgar RECORD_AUDIO.
 * - Procesa únicamente la amplitud RMS de bloques PCM cortos en RAM y los descarta de inmediato.
 * - Nunca graba archivos de audio ni envía muestras fuera del dispositivo.
 */
class AudioMeterRepository(private val context: Context) {

  fun hasAudioPermission(): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
      PackageManager.PERMISSION_GRANTED

  /**
   * Emite lecturas en vivo de decibelios estimados (dB SPL) mientras esté activo.
   * Garantiza la liberación determinista de AudioRecord en el bloque finally.
   */
  @SuppressLint("MissingPermission")
  fun observeSoundLevel(): Flow<SoundMeterSnapshot> =
    flow {
        if (!hasAudioPermission()) {
          emit(SoundMeterSnapshot(hasAudioPermission = false, isRunning = false))
          return@flow
        }

        val sampleRate = 16_000
        val minBufBytes =
          AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
          )
        if (minBufBytes <= 0) {
          emit(
            SoundMeterSnapshot(
              hasAudioPermission = true,
              isRunning = false,
              environmentLabel = "Micrófono no disponible",
            )
          )
          return@flow
        }

        val recorder =
          runCatching {
              AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBufBytes.coerceAtLeast(2048),
              )
            }
            .getOrNull()

        if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
          runCatching { recorder?.release() }
          emit(
            SoundMeterSnapshot(
              hasAudioPermission = true,
              isRunning = false,
              environmentLabel = "Micrófono ocupado por otra app",
            )
          )
          return@flow
        }

        val pcmBuffer = ShortArray(1024)
        var peakDb = 0f
        var smoothedDb = 35f
        var lastEmitElapsedMs = 0L

        try {
          recorder.startRecording()
          while (coroutineContext.isActive) {
            val readCount = recorder.read(pcmBuffer, 0, pcmBuffer.size)
            if (readCount < 0) {
              emit(
                SoundMeterSnapshot(
                  hasAudioPermission = true,
                  isRunning = false,
                  currentDb = smoothedDb,
                  peakDb = peakDb,
                  environmentLabel = "Micrófono interrumpido",
                )
              )
              break
            }
            if (readCount > 0) {
              val instantDb = calculateDbSplFromPcm(pcmBuffer, readCount)
              smoothedDb = smoothedDb * 0.65f + instantDb * 0.35f
              if (smoothedDb > peakDb) peakDb = smoothedDb
              val nowMs = SystemClock.elapsedRealtime()
              if (nowMs - lastEmitElapsedMs >= 120L) {
                lastEmitElapsedMs = nowMs
                emit(
                  SoundMeterSnapshot(
                    hasAudioPermission = true,
                    isRunning = true,
                    currentDb = smoothedDb,
                    peakDb = peakDb,
                    environmentLabel = HumanInsightsEngine.describeSoundEnvironment(smoothedDb),
                  )
                )
              }
            }
          }
        } finally {
          runCatching {
            if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
              recorder.stop()
            }
          }
          runCatching { recorder.release() }
        }
      }
      .flowOn(Dispatchers.IO)

  companion object {
    /**
     * Calcula una estimación calibrada de dB SPL (rango práctico 25..110 dB) a partir de muestras PCM 16-bit.
     */
    fun calculateDbSplFromPcm(samples: ShortArray, count: Int = samples.size): Float {
      val validCount = count.coerceIn(0, samples.size)
      if (validCount == 0) return 25f
      var sumSquares = 0.0
      for (i in 0 until validCount) {
        val sample = samples[i].toDouble()
        sumSquares += sample * sample
      }
      val rms = sqrt(sumSquares / validCount.toDouble()).coerceAtLeast(1.0)
      // Referencia calibrada aproximada para micrófonos MEMS de smartphone (PCM 16-bit -> dB SPL)
      val dbRelative = 20.0 * log10(rms / 32768.0)
      return (dbRelative + 108.0).toFloat().coerceIn(25f, 110f)
    }
  }
}
