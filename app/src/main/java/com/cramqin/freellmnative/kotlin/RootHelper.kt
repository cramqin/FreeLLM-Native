package com.cramqin.freellmnative

import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Helper for normal rooted apps (`su`) and privileged system inspection.
 * Safely executes commands with a timeout so UI threads or coroutines never hang if root is denied.
 * Core root access and shell execution helpers.
 */
object RootHelper {

    /**
     * Checks whether a `su` binary exists on standard PATH locations.
     */
    fun isSuBinaryPresent(): Boolean {
        if (cachedRootAccess?.first == true) return true
        return com.cramqin.freellmnative.runtime.NodeRuntime.findSuBinary() != null
    }

    @Volatile
    private var cachedRootAccess: Pair<Boolean, String>? = null

    /**
     * Returns the currently cached root access result, or null if not yet verified in this session.
     */
    fun getCachedRootAccess(): Pair<Boolean, String>? = cachedRootAccess

    /**
     * Requests root shell (`su -c id`) and returns whether `uid=0` was granted.
     * Caches the result to avoid repeated su process spawns across tab switches.
     */
    fun checkRootAccess(forceRefresh: Boolean = false): Pair<Boolean, String> {
        if (!forceRefresh && cachedRootAccess != null) {
            return cachedRootAccess!!
        }
        val (ok, output) = runRootCommand("id")
        val result = if (ok && (output.contains("uid=0") || output.contains("root"))) {
            true to output
        } else {
            false to output
        }
        cachedRootAccess = result
        return result
    }

    /**
     * Executes an arbitrary command via `su -c <cmd>`.
     */
    fun runRootCommand(command: String, timeoutSeconds: Long = 6L): Pair<Boolean, String> {
        val suBin = com.cramqin.freellmnative.runtime.NodeRuntime.findSuBinary() ?: "su"
        return try {
            val process = ProcessBuilder(suBin, "-c", command)
                .redirectErrorStream(true)
                .start()
            val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                false to "Timed out waiting for su prompt (${timeoutSeconds}s)"
            } else {
                val output = process.inputStream.bufferedReader().readText().trim()
                val ok = process.exitValue() == 0
                ok to (output.ifEmpty { "Exit code ${process.exitValue()}" })
            }
        } catch (e: Exception) {
            false to (e.message ?: "su execution failed")
        }
    }
}
