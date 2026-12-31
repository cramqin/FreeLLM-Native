package com.cramqin.freellmnative.runtime

import android.content.Context
import android.util.Log
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/**
 * Status of the built-in self-contained Node.js userland (bundled libnode.so + npm).
 */
data class ProotRuntimeStatus(
    val available: Boolean,
    val rootAvailable: Boolean,
    val nodeBinary: String? = null,
    val npmCli: String? = null,
    val detail: String = ""
)

/**
 * Self-contained execution engine for the FreeLLMAPI server.
 *
 * Runs the bundled [libnode.so] userland directly as the app uid — no su, no
 * Termux, no external runtime. An optional root enhancement path is retained
 * for devices that provide it (network-namespace sharing via mount-master).
 *
 * This is the "ship Termux in the app" design: a complete, self-contained
 * Node.js + npm userland with no dependencies outside the APK.
 */
object ProotRuntime {

    private const val TAG = "ProotRuntime"

    @Volatile
    private var lastStatus: ProotRuntimeStatus? = null

    /**
     * Returns a cached runtime status snapshot, or [refresh] = true to force a
     * re-scan of the bundled binaries and root availability.
     */
    fun status(context: Context, refresh: Boolean = false): ProotRuntimeStatus {
        if (!refresh) lastStatus?.let { return it }
        return refreshStatus(context).also { lastStatus = it }
    }

    /**
     * Re-scans the bundled runtime and root availability. Always re-runs.
     */
    fun refreshStatus(context: Context): ProotRuntimeStatus {
        val nodeBinary = NodeRuntime.findNodeBinary(context)
        val npmCli = try {
            NodeRuntime.findNpmCli(context, onProgress = null)
        } catch (_: Exception) {
            null
        }

        val available = (nodeBinary != null) && File(nodeBinary).exists()
        val root = NodeRuntime.findSuBinary() != null

        val detail = when {
            !available -> "Bundled Node.js runtime not found. Reinstall the app to restore it."
            root -> "Runtime ready. Root enhancement available on this device."
            else -> "Runtime ready. Runs fully self-contained (no root)."
        }

        val result = ProotRuntimeStatus(
            available = available,
            rootAvailable = root,
            nodeBinary = nodeBinary,
            npmCli = npmCli,
            detail = detail
        )
        lastStatus = result
        val stateWord = if (result.available) "ready" else "missing"
        Log.i(TAG, "status=$stateWord root=${result.rootAvailable}")
        return result
    }

    /**
     * Runs a shell command inside the self-contained userland as the app uid.
     * Returns exit code + combined stdout/stderr.
     */
    fun runShell(context: Context, script: String, timeoutSeconds: Long = 15L): ProcessResult {
        val sh = "/system/bin/sh"
        val pb = ProcessBuilder(sh, "-c", script)
            .redirectErrorStream(true)
        setupRuntimeEnv(context, pb)
        val p = pb.start()
        val output = try {
            BufferedReader(InputStreamReader(p.inputStream)).readText()
        } catch (_: Exception) {
            ""
        }
        val finished = p.waitFor(timeoutSeconds, TimeUnit.SECONDS)
        if (!finished) {
            p.destroyForcibly()
            return ProcessResult(-1, output, "timed out after ${timeoutSeconds}s")
        }
        val code = p.exitValue()
        return ProcessResult(code, output, if (code != 0) "exit $code" else null)
    }

    /**
     * Spawns a long-lived process (e.g. the Node server) as the app uid,
     * streaming output to [onOutput]. Returns the live [Process].
     */
    fun spawnStreaming(
        context: Context,
        command: List<String>,
        workingDir: File,
        onOutput: (String) -> Unit
    ): Process {
        val pb = ProcessBuilder(command)
            .directory(workingDir)
            .redirectErrorStream(true)
        setupRuntimeEnv(context, pb)
        return pb.start().also { p ->
            Thread {
                try {
                    BufferedReader(InputStreamReader(p.inputStream)).use { reader ->
                        var line: String?
                        while (reader.readLine().also { line = it } != null) {
                            line?.let { onOutput(it) }
                        }
                    }
                } catch (_: Exception) {}
            }.start()
        }
    }

    /**
     * Applies the userland environment (PATH, LD_LIBRARY_PATH, SSL certs, HOME)
     * to a [ProcessBuilder] so that bundled `libnode.so` + npm resolve correctly.
     */
    private fun setupRuntimeEnv(context: Context, pb: ProcessBuilder) {
        val nativeLibDir = context.applicationInfo.nativeLibraryDir
        val runtimeLib = File(context.filesDir, "runtime/lib")
        val runtimeBin = File(context.filesDir, "runtime/bin")
        val env = pb.environment()

        val path = listOfNotNull(
            nativeLibDir, runtimeBin.absolutePath,
            "/system/bin", "/system/xbin",
            env["PATH"]
        ).joinToString(":")

        val ldPath = listOfNotNull(
            nativeLibDir, runtimeLib.absolutePath,
            env["LD_LIBRARY_PATH"]
        ).joinToString(":")

        env["PATH"] = path
        env["LD_LIBRARY_PATH"] = ldPath
        env["HOME"] = File(context.filesDir, "home").apply { mkdirs() }.absolutePath
        env["TMPDIR"] = File(context.cacheDir, "tmp").apply { mkdirs() }.absolutePath
        env["OPENSSL_CONF"] = "/dev/null"

        val caFile = try {
            com.cramqin.freellmnative.runtime.NodeRuntime.ensureCaBundleExposed(context)
        } catch (_: Exception) {
            null
        }
        if (caFile != null && caFile.exists()) {
            env["SSL_CERT_FILE"] = caFile.absolutePath
            env["NODE_EXTRA_CA_CERTS"] = caFile.absolutePath
        }
        env["SSL_CERT_DIR"] = "/system/etc/security/cacerts"
    }
}
