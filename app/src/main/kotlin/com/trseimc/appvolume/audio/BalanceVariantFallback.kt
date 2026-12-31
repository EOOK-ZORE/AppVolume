package com.trseimc.appvolume.audio

/** 由引擎在同一把锁内调用。只有创建并启用成功的变体才会被记住。 */
internal class BalanceVariantFallback(private val preferred: Int, private val alternate: Int) {
    var activeVariant: Int? = null
        private set

    fun <T : Any> create(log: (String) -> Unit, createEnabled: (Int) -> T): T {
        val first = activeVariant ?: preferred
        val second = if (first == preferred) alternate else preferred
        val failures = mutableListOf<String>()
        for (variant in intArrayOf(first, second)) {
            val effect = try {
                createEnabled(variant)
            } catch (e: Exception) {
                activeVariant = null
                failures += "variant=$variant $e"
                continue
            }
            if (activeVariant == null) {
                activeVariant = variant
                val action = if (failures.isEmpty()) "探测命中" else "${failures.first()}，回退命中"
                log("$action variant=$variant")
            }
            return effect
        }
        throw IllegalStateException(failures.joinToString("；"))
    }
}

/** AudioEffect.setEnabled 成功返回 0。失败时即使 release 也抛异常，仍保留启用失败的原因。 */
internal inline fun <T : Any> enableOrRelease(effect: T, enable: (T) -> Int, release: (T) -> Unit): T {
    try {
        val status = enable(effect)
        check(status == 0) { "setEnabled(true) 返回 $status" }
        return effect
    } catch (t: Throwable) {
        runCatching { release(effect) }
        throw t
    }
}
