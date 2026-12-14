package com.nexttools.app.core.cache

/**
 * Caché LRU en memoria RAM estrictamente acotada con caducidad TTL y sincronización segura.
 * Diseñada para evitar recálculos costosos (p. ej. SHA-256 de APKs o lecturas estáticas)
 * y vaciarse de inmediato cuando Android solicita liberar memoria (onTrimMemory).
 */
class TtlLruCache<K : Any, V : Any>(
  private val maxEntries: Int,
  private val defaultTtlMs: Long,
  private val clockMs: () -> Long = { System.currentTimeMillis() },
) {

  private data class Entry<V>(val value: V, val expiresAtMs: Long)

  private val lock = Any()
  private val map =
    object : LinkedHashMap<K, Entry<V>>(16, 0.75f, true) {
      override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, Entry<V>>?): Boolean =
        size > maxEntries
    }

  init {
    require(maxEntries > 0) { "maxEntries debe ser mayor a cero" }
    require(defaultTtlMs > 0L) { "defaultTtlMs debe ser mayor a cero" }
  }

  /**
   * Recupera un valor vigente o devuelve null si no existe o expiró su TTL.
   */
  fun get(key: K): V? =
    synchronized(lock) {
      val entry = map[key] ?: return null
      if (clockMs() > entry.expiresAtMs) {
        map.remove(key)
        return null
      }
      entry.value
    }

  /**
   * Guarda un valor en caché respetando el tope máximo LRU y el tiempo de vida configurado.
   */
  fun put(key: K, value: V, ttlMs: Long = defaultTtlMs) {
    val safeTtl = ttlMs.coerceAtLeast(1L)
    synchronized(lock) {
      map[key] = Entry(value = value, expiresAtMs = clockMs() + safeTtl)
    }
  }

  /**
   * Elimina todas las entradas expiradas para recuperar memoria sin vaciar datos recientes.
   */
  fun evictExpired() {
    val now = clockMs()
    synchronized(lock) {
      val iterator = map.entries.iterator()
      while (iterator.hasNext()) {
        if (now > iterator.next().value.expiresAtMs) {
          iterator.remove()
        }
      }
    }
  }

  /**
   * Limpia por completo la caché (usado en Application.onTrimMemory / onLowMemory).
   */
  fun clear() {
    synchronized(lock) { map.clear() }
  }

  fun size(): Int = synchronized(lock) { map.size }
}
