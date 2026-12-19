package com.khader.statusbar

import rikka.shizuku.Shizuku

object Sh {
    /** Runs a shell command with shell (adb) privileges through Shizuku. Call from a background thread. */
    fun run(cmd: String, stdin: ByteArray? = null): Pair<Int, String> {
        return try {
            val m = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            )
            m.isAccessible = true
            val p = m.invoke(null, arrayOf("sh", "-c", cmd), null, null) as Process
            if (stdin != null) {
                p.outputStream.use { it.write(stdin) }
            } else {
                p.outputStream.close()
            }
            val out = p.inputStream.bufferedReader().readText()
            val err = p.errorStream.bufferedReader().readText()
            val code = p.waitFor()
            Pair(code, (out + err).trim())
        } catch (e: Throwable) {
            Pair(-1, e.cause?.message ?: e.message ?: "error")
        }
    }
}
