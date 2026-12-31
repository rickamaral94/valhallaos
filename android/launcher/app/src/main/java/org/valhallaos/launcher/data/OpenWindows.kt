package org.valhallaos.launcher.data

import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * The apps with a page still open, even behind this one. An app taken out of
 * the recent ones may keep its process, and then nothing says that it ended
 * (Eden, 31/12/2026). The window list needs only DUMP, which the launcher has.
 */
object OpenWindows {
    private val PAGE = Regex("""ActivityRecord\{\S+ u\d+ ([\w.]+)/""")

    /** Null when the list could not be read: [self] is always in it. */
    fun parse(dump: String, self: String): Set<String>? =
        PAGE.findAll(dump).map { it.groupValues[1] }.toSet().takeIf { self in it }

    /** Takes some 30 ms on the Odin; never on the main thread. */
    fun read(self: String): Set<String>? = try {
        val process = ProcessBuilder("/system/bin/dumpsys", "-t", "2", "window", "displays").redirectErrorStream(true).start()
        val text = process.inputStream.bufferedReader().use { it.readText() }
        process.waitFor(1, TimeUnit.SECONDS)
        parse(text, self)
    } catch (e: IOException) {
        null
    }
}
