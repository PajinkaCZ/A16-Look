package cz.pajinka.a16look

import rikka.shizuku.Shizuku

/** Spustí příkaz s shell oprávněním přes Shizuku. newProcess je v API 13 private, proto reflexe. */
object Shell {
    private val newProcess by lazy {
        Shizuku::class.java.getDeclaredMethod(
            "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java
        ).apply { isAccessible = true }
    }

    fun ready() = runCatching { Shizuku.pingBinder() && Shizuku.checkSelfPermission() == 0 }.getOrDefault(false)

    fun run(cmd: String): String = runCatching {
        val p = newProcess.invoke(null, arrayOf("sh", "-c", "$cmd 2>&1"), null, null) as Process
        val out = p.inputStream.bufferedReader().readText().trim()
        p.waitFor()
        out
    }.getOrElse { "Chyba: ${it.cause?.message ?: it.message}" }
}
