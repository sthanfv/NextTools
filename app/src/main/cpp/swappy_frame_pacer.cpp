#include <jni.h>
#include <atomic>
#include <cstdint>
#include "swappy/swappy_common.h"

namespace {
// Nota de arquitectura Android: CameraX PreviewView administra internamente su propio Surface y
// contexto EGL, por lo que SwappyGL_* (diseñado para motores OpenGL ES / Vulkan propios) no debe
// interceptar su swapchain. El pacing real del visor se realiza mediante APIs oficiales de plataforma
// (Surface.setFrameRate API 30+/31+, Camera2Interop AE FPS y Choreographer VSYNC en Kotlin), mientras
// este puente NDK valida el intervalo objetivo en nanosegundos contra los límites de Swappy.
std::atomic<int64_t> gTargetSwapIntervalNs{8333333LL};
}  // namespace

extern "C" {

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

}  // extern "C"
