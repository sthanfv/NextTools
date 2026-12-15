#include <jni.h>
#include <atomic>
#include <cstdint>
#include "swappy/swappy_common.h"

namespace {
// Intervalo objetivo actual de intercambio de fotogramas en nanosegundos (por defecto 120 FPS)
std::atomic<int64_t> gTargetSwapIntervalNs{8333333LL};
}  // namespace

extern "C" {

/**
 * Devuelve la versión empaquetada de la librería oficial Android Frame Pacing (Swappy).
 */
JNIEXPORT jint JNICALL
Java_com_nexttools_app_data_scanner_SwappyNativeBridge_nativeGetSwappyVersion(
    JNIEnv*,
    jobject) {
  return static_cast<jint>(SWAPPY_PACKED_VERSION);
}

/**
 * Configura y valida el intervalo de fotogramas objetivo (entre 16.67 ms a 60 Hz y 8.33 ms a 120 Hz).
 */
JNIEXPORT jboolean JNICALL
Java_com_nexttools_app_data_scanner_SwappyNativeBridge_nativeConfigureSwapInterval(
    JNIEnv*,
    jobject,
    jlong swapIntervalNs) {
  if (swapIntervalNs < 4000000LL || swapIntervalNs > SWAPPY_SWAP_20FPS) {
    return JNI_FALSE;
  }
  gTargetSwapIntervalNs.store(static_cast<int64_t>(swapIntervalNs), std::memory_order_relaxed);
  return JNI_TRUE;
}

/**
 * Lee el intervalo de intercambio vigente configurado en el puente nativo Swappy.
 */
JNIEXPORT jlong JNICALL
Java_com_nexttools_app_data_scanner_SwappyNativeBridge_nativeGetConfiguredSwapInterval(
    JNIEnv*,
    jobject) {
  return static_cast<jlong>(gTargetSwapIntervalNs.load(std::memory_order_relaxed));
}

}  // extern "C"
