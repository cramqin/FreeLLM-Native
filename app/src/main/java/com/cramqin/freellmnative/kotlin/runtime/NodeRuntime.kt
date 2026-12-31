package com.cramqin.freellmnative.runtime

import android.content.Context
import android.os.Build
import android.util.Log
import com.cramqin.freellmnative.repo.RepositoryManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.ConcurrentHashMap

/**
 * Result of a completed or failed process execution.
 */
data class ProcessResult(
    val exitCode: Int,
    val output: String,
    val error: String? = null
)

/**
 * Embedded Node.js runtime and process execution engine for Android.
 * Runs completely standalone without external terminal applications or Termux.
 */
object NodeRuntime {

    private const val TAG = "NodeRuntime"

    private val activeProcesses = ConcurrentHashMap<String, Process>()
    private val processListeners = ConcurrentHashMap<String, (String) -> Unit>()

    @Volatile
    private var cachedSuBinary: String? = null
    @Volatile
    private var cachedSuMountMaster: Boolean = false

    /**
     * Exposed accessor for the CA bundle so [ProotRuntime] can wire up TLS certs
     * for the bundled userland without duplicating the cert-collection logic.
     */
    fun ensureCaBundleExposed(context: Context): File = ensureCaBundle(context)

    /**
     * Quick readiness check for the bundled self-contained userland: the Node binary
     * must exist AND the npm CLI tree must be unpacked in [filesDir]/runtime.
     * Returns `true` once the app has extracted its bundled runtime at least once.
     */
    fun isRuntimeReady(context: Context): Boolean {
        val node = findNodeBinary(context)
        if (node == null) return false
        if (!File(node).exists()) return false
        val npm = File(context.filesDir, "runtime/lib/node_modules/npm/bin/npm-cli.js")
        return npm.exists()
    }

    /**
     * Finds the bundled standalone Node binary (`libnode.so` in `nativeLibraryDir`).
     */
    fun findNodeBinary(context: Context): String? {
        val nativeLibNode = File(context.applicationInfo.nativeLibraryDir, "libnode.so")
        if (nativeLibNode.exists() && nativeLibNode.canExecute()) {
            return nativeLibNode.absolutePath
        }

        val candidates = listOf(
            File(context.filesDir, "usr/bin/node"),
            File("/system/bin/node"),
            File("/system/xbin/node"),
            File("/data/local/tmp/node")
        )

        for (candidate in candidates) {
            if (candidate.exists() && candidate.canExecute()) {
                return candidate.absolutePath
            }
        }
        return "node"
    }

    private val requiredRuntimeLibs = listOf(
        "libz.so.1",
        "libcares.so",
        "libsqlite3.so",
        "libffi.so",
        "libcrypto.so.3",
        "libssl.so.3",
        "libicui18n.so.79",
        "libicuuc.so.79",
        "libicudata.so.79",
        "libc++_shared.so"
    )

    /**
     * Extracts bundled runtime libraries and npm CLI from APK assets directly
     * into context.filesDir/runtime. Pure Java/Kotlin extraction without any external tools or root.
     */
    fun extractBundledRuntime(context: Context, onProgress: ((String) -> Unit)? = null): Boolean {
        return try {
            val runtimeDir = File(context.filesDir, "runtime")
            runtimeDir.mkdirs()
            onProgress?.invoke("[Runtime] Extracting standalone Node.js runtime and npm from APK assets...")
            context.assets.open("runtime.zip").use { input ->
                java.util.zip.ZipInputStream(input.buffered()).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        val outFile = File(runtimeDir, entry.name)
                        if (entry.isDirectory) {
                            outFile.mkdirs()
                        } else {
                            outFile.parentFile?.mkdirs()
                            outFile.outputStream().buffered().use { out ->
                                zip.copyTo(out)
                            }
                            if (outFile.name.endsWith(".so") || outFile.name.contains(".so.") || outFile.name.endsWith(".js") || outFile.parentFile?.name == "bin") {
                                outFile.setReadable(true, false)
                                outFile.setExecutable(true, false)
                            }
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                }
            }
            // Create aliases for required shared library names if missing
            val libDir = File(runtimeDir, "lib")
            val aliases = listOf(
                "libz.so.1" to "libz.so",
                "libcrypto.so.3" to "libcrypto.so",
                "libssl.so.3" to "libssl.so",
                "libsqlite3.so" to "libsqlite3.so.0",
                "libicui18n.so.79" to "libicui18n.so",
                "libicuuc.so.79" to "libicuuc.so"
            )
            for ((target, alias) in aliases) {
                val targetFile = File(libDir, target)
                val aliasFile = File(libDir, alias)
                if (targetFile.exists() && !aliasFile.exists()) {
                    try {
                        targetFile.copyTo(aliasFile, overwrite = true)
                        aliasFile.setReadable(true, false)
                        aliasFile.setExecutable(true, false)
                    } catch (_: Exception) {}
                }
            }
            onProgress?.invoke("[Runtime] Standalone runtime and npm extracted successfully from assets.")
            Log.i(TAG, "extractBundledRuntime successfully extracted runtime.zip")
            true
        } catch (e: Exception) {
            onProgress?.invoke("[Runtime Error] Asset extraction failed: ${e.message}")
            Log.e(TAG, "extractBundledRuntime failed: ${e.message}", e)
            false
        }
    }

    /**
     * Ensures that all essential runtime libraries (including libicudata.so.79, libicuuc.so.79,
     * libz.so.1, libcares.so, libsqlite3.so, OpenSSL, libc++_shared.so) and the npm CLI tree
     * are present in the app's internal filesDir/runtime via 100% standalone APK asset extraction.
     */
    fun ensureRuntimeLibraries(context: Context, onProgress: ((String) -> Unit)? = null) {
        val runtimeLib = File(context.filesDir, "runtime/lib")
        val npmCli = File(runtimeLib, "node_modules/npm/bin/npm-cli.js")
        val allLibsPresent = requiredRuntimeLibs.all { name ->
            val f = File(runtimeLib, name)
            f.exists() && f.length() > 0L
        }
        if (allLibsPresent && npmCli.exists()) return

        extractBundledRuntime(context, onProgress)
    }

    /**
     * Finds the npm CLI entry point script (`npm-cli.js`).
     */
    fun findNpmCli(context: Context, onProgress: ((String) -> Unit)? = null): String? {
        ensureRuntimeLibraries(context, onProgress)
        val candidates = listOf(
            File(context.filesDir, "runtime/lib/node_modules/npm/bin/npm-cli.js"),
            File(context.filesDir, "usr/lib/node_modules/npm/bin/npm-cli.js")
        )
        for (candidate in candidates) {
            if (candidate.exists()) {
                onProgress?.invoke("[Runtime] npm CLI ready: ${candidate.absolutePath}")
                return candidate.absolutePath
            }
        }
        return null
    }

    /**
     * Checks if Node.js is operational and verifies `node:sqlite` support.
     */
    suspend fun verifyNodeSqlite(context: Context): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        ensureRuntimeLibraries(context)
        val nodeBin = findNodeBinary(context) ?: return@withContext Pair(false, "Node.js binary not found")
        val script = "try { const { DatabaseSync } = require('node:sqlite'); console.log(typeof DatabaseSync === 'function' ? 'OK' : 'FAIL'); } catch (e) { console.log('ERROR: ' + e.message); }"

        val res = executeCommand(
            context = context,
            command = listOf(nodeBin, "-e", script),
            workingDir = context.filesDir
        )

        if (res.exitCode == 0 && res.output.trim() == "OK") {
            Pair(true, "node:sqlite verified successfully")
        } else {
            Pair(false, res.output.ifBlank { res.error ?: "Failed to load node:sqlite" })
        }
    }

    /**
     * Executes `npm install --no-audit --no-fund --ignore-scripts` inside the workspace.
     */
    suspend fun installDependencies(
        context: Context,
        workspaceDir: File,
        onOutput: (String) -> Unit
    ): ProcessResult = withContext(Dispatchers.IO) {
        val nodeBin = findNodeBinary(context) ?: "node"
        val npmCli = findNpmCli(context, onOutput)

        if (npmCli == null) {
            onOutput("[npm Error] npm CLI is not accessible. Node.js runtime environment is not initialized.")
            return@withContext ProcessResult(-1, "", "npm CLI not found")
        }

        val cmd = listOf(nodeBin, npmCli, "install", "--no-audit", "--no-fund", "--ignore-scripts")

        onOutput("Starting dependency installation: ${cmd.joinToString(" ")}")
        val result = runStreamingProcess(
            context = context,
            processId = "npm_install",
            command = cmd,
            workingDir = workspaceDir,
            extraEnv = mapOf(
                "npm_config_audit" to "false",
                "npm_config_fund" to "false",
                "npm_config_engine_strict" to "false",
                "npm_config_strict_ssl" to "false",
                "npm_config_ignore_scripts" to "true",
                "npm_config_loglevel" to "error",
                "SSL_CERT_DIR" to "/system/etc/security/cacerts",
                "SSL_CERT_FILE" to ensureCaBundle(context).absolutePath,
                "NODE_EXTRA_CA_CERTS" to ensureCaBundle(context).absolutePath
            ),
            onOutput = onOutput
        )
        // App-uid path: freshly-installed native platform binaries
        // (esbuild, swc) land without an exec bit and would fail node's child
        // spawn with EACCES. Set the owner exec bits so the server can start.
        if (result.exitCode == 0) {
            RepositoryManager.ensureBinariesExecutable(workspaceDir)
            onOutput("[npm] Executable permissions applied to native binaries.")
        }
        result
    }

    fun findTsxLoader(workspaceDir: File): File? {
        val candidates = listOf(
            File(workspaceDir, "node_modules/tsx/dist/loader.mjs"),
            File(workspaceDir, "server/node_modules/tsx/dist/loader.mjs"),
        )
        return candidates.firstOrNull { it.exists() }
    }

    fun findTsxCli(workspaceDir: File): File? {
        val candidates = listOf(
            File(workspaceDir, "node_modules/tsx/dist/cli.mjs"),
            File(workspaceDir, "server/node_modules/tsx/dist/cli.mjs"),
            File(workspaceDir, "node_modules/tsx/dist/cli.cjs"),
        )
        return candidates.firstOrNull { it.exists() }
    }

    fun findViteCli(workspaceDir: File): File? {
        val candidates = listOf(
            File(workspaceDir, "node_modules/vite/bin/vite.js"),
            File(workspaceDir, "client/node_modules/vite/bin/vite.js"),
        )
        return candidates.firstOrNull { it.exists() }
    }

    /**
     * Executes the FreeLLMAPI backend server and Vite dashboard processes.
     * Bypasses `concurrently` and shell shebangs by directly invoking `libnode.so`.
     */
    fun startServerProcess(
        context: Context,
        processId: String,
        workspaceDir: File,
        isLan: Boolean,
        onOutput: (String) -> Unit,
        onProcessExit: ((processId: String, exitCode: Int) -> Unit)? = null
    ): Boolean {
        // Ensure any lingering instances on 3001 / 5173 are stopped before launching fresh processes
        forceStopAll(context)
        ensureRuntimeLibraries(context)

        val nodeBin = findNodeBinary(context) ?: "node"
        val serverDir = File(workspaceDir, "server")
        val clientDir = File(workspaceDir, "client")
        val host = if (isLan) "0.0.0.0" else "127.0.0.1"

        val env = mutableMapOf(
            "HOST" to host,
            "PORT" to "3001",
            "NODE_ENV" to "development",
            "FREEAPI_DESKTOP" to "1",
            "FREEAPI_ALLOW_LAN_DESKTOP" to "1",
            "SERVE_STATIC_ASSETS" to "0"
        )

        // 1. Run idempotent database migrations if migration CLI is present
        RepositoryManager.patchAnthropicTracing(workspaceDir)
        RepositoryManager.patchForceNextSupport(workspaceDir)
        RepositoryManager.patchAuthForLan(workspaceDir)
        RepositoryManager.patchDisableStaticServing(workspaceDir)
        val tsxLoader = findTsxLoader(workspaceDir)
        val tsxCli = findTsxCli(workspaceDir)

        val migrateCli = File(serverDir, "src/db/migrate/cli.ts")
        if (tsxLoader != null && migrateCli.exists()) {
            val migrateCmd = listOf(nodeBin, "--import", tsxLoader.absolutePath, "src/db/migrate/cli.ts", "up")
            onOutput("[DB] Ensuring database schema is migrated...")
            try {
                val p = spawnProcess(context, migrateCmd, serverDir, env)
                val readerThread = Thread {
                    try {
                        BufferedReader(InputStreamReader(p.inputStream)).use { reader ->
                            var line: String?
                            while (reader.readLine().also { line = it } != null) {
                                line?.takeIf { it.isNotBlank() }?.let { onOutput("[DB] $it") }
                            }
                        }
                    } catch (_: Exception) {}
                }
                readerThread.start()
                val finished = p.waitFor(30, java.util.concurrent.TimeUnit.SECONDS)
                if (!finished) {
                    p.destroyForcibly()
                    onOutput("[DB] Migration timed out after 30s; continuing startup...")
                } else {
                    readerThread.join(2000)
                    val code = p.exitValue()
                    if (code != 0) {
                        onOutput("[DB] Migration exited with code $code")
                    }
                }
            } catch (e: Exception) {
                onOutput("[DB] Migration step skipped: ${e.message}")
            }
        }

        // 2. Launch FreeLLMAPI Backend API Server (:3001)
        val serverStarted = if (tsxLoader != null && File(serverDir, "src/index.ts").exists()) {
            val cmd = listOf(nodeBin, "--import", tsxLoader.absolutePath, "src/index.ts")
            onOutput("[Server] Launching backend via node --import: ${cmd.joinToString(" ")}")
            startAsyncProcess(
                context = context,
                processId = "${processId}_backend",
                command = cmd,
                workingDir = serverDir,
                extraEnv = env,
                onOutput = { line -> onOutput("[API] $line") },
                onProcessExit = onProcessExit
            )
            true
        } else if (tsxCli != null && File(serverDir, "src/index.ts").exists()) {
            val cmd = listOf(nodeBin, tsxCli.absolutePath, "watch", "src/index.ts")
            onOutput("[Server] Launching backend via node tsx cli: ${cmd.joinToString(" ")}")
            startAsyncProcess(
                context = context,
                processId = "${processId}_backend",
                command = cmd,
                workingDir = serverDir,
                extraEnv = env,
                onOutput = { line -> onOutput("[API] $line") },
                onProcessExit = onProcessExit
            )
            true
        } else if (File(serverDir, "dist/index.js").exists()) {
            val cmd = listOf(nodeBin, "dist/index.js")
            onOutput("[Server] Launching backend via node dist/index.js: ${cmd.joinToString(" ")}")
            startAsyncProcess(
                context = context,
                processId = "${processId}_backend",
                command = cmd,
                workingDir = serverDir,
                extraEnv = env,
                onOutput = { line -> onOutput("[API] $line") },
                onProcessExit = onProcessExit
            )
            true
        } else {
            val npmCli = findNpmCli(context)
            if (npmCli != null) {
                val cmd = listOf(nodeBin, npmCli, "run", "dev", "-w", "server")
                onOutput("[Server] Launching backend via npm workspace: ${cmd.joinToString(" ")}")
                startAsyncProcess(
                    context = context,
                    processId = "${processId}_backend",
                    command = cmd,
                    workingDir = workspaceDir,
                    extraEnv = env,
                    onOutput = { line -> onOutput("[API] $line") },
                    onProcessExit = onProcessExit
                )
                true
            } else {
                onOutput("[Server Error] Cannot start backend: neither tsx loader nor npm CLI is available in the workspace.")
                false
            }
        }

        // 2. Launch Vite Client Dashboard (:5173)
        RepositoryManager.patchViteConfigForLan(workspaceDir)
        val viteCli = findViteCli(workspaceDir)
        if (viteCli != null && clientDir.exists()) {
            val viteArgs = mutableListOf(nodeBin, viteCli.absolutePath)
            if (isLan) {
                viteArgs.add("--host")
            }
            onOutput("[Client] Launching dashboard via Vite: ${viteArgs.joinToString(" ")}")
            startAsyncProcess(
                context = context,
                processId = "${processId}_client",
                command = viteArgs,
                workingDir = clientDir,
                extraEnv = env,
                onOutput = { line -> onOutput("[Web] $line") },
                onProcessExit = onProcessExit
            )
        }

        return serverStarted
    }

    fun buildSuCommand(script: String): List<String> {
        val su = findSuBinary() ?: "su"
        return if (cachedSuMountMaster) {
            listOf(su, "-mm", "-c", script)
        } else {
            listOf(su, "-c", script)
        }
    }

    fun findSuBinary(): String? {
        cachedSuBinary?.let { return it }
        val candidates = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/data/adb/ksu/bin/su",
            "/data/adb/ap/bin/su",
            "/data/adb/magisk/su",
            "su"
        )
        for (candidate in candidates) {
            try {
                // First test -mm (mount master) to escape Android app mount namespace isolation
                val pMm = ProcessBuilder(candidate, "-mm", "-c", "id")
                    .redirectErrorStream(true)
                    .start()
                val textMm = pMm.inputStream.bufferedReader().readText()
                val finishedMm = pMm.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)
                if (finishedMm && pMm.exitValue() == 0 && (textMm.contains("uid=0") || textMm.contains("root"))) {
                    cachedSuBinary = candidate
                    cachedSuMountMaster = true
                    Log.i(TAG, "findSuBinary verified working root binary with mount master (-mm): $candidate")
                    return candidate
                } else if (!finishedMm) {
                    pMm.destroyForcibly()
                }

                val p = ProcessBuilder(candidate, "-c", "id")
                    .redirectErrorStream(true)
                    .start()
                val text = p.inputStream.bufferedReader().readText()
                val finished = p.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)
                if (finished && p.exitValue() == 0 && (text.contains("uid=0") || text.contains("root"))) {
                    cachedSuBinary = candidate
                    cachedSuMountMaster = false
                    Log.i(TAG, "findSuBinary verified working root binary: $candidate")
                    return candidate
                } else if (!finished) {
                    p.destroyForcibly()
                }
            } catch (_: Exception) {}
        }
        return null
    }

    private fun spawnProcess(
        context: Context,
        command: List<String>,
        workingDir: File,
        extraEnv: Map<String, String>
    ): Process {
        val env = mutableMapOf<String, String>()
        setupEnvironment(context, env, extraEnv)

        val suBinary = findSuBinary()
        if (suBinary != null) {
            try {
                val envStr = env.entries.joinToString(" ") { "export ${it.key}='${it.value.replace("'", "'\\''")}' &&" }
                val cmdStr = command.joinToString(" ") { "'${it.replace("'", "'\\''")}'" }
                val script = "cd '${workingDir.absolutePath}' && $envStr exec $cmdStr 2>&1"
                val suCmd = buildSuCommand(script)
                return ProcessBuilder(suCmd)
                    .directory(workingDir)
                    .redirectErrorStream(true)
                    .start()
            } catch (e: Exception) {
                Log.w(TAG, "su execution failed, falling back to ProcessBuilder: ${e.message}")
            }
        }

        val pb = ProcessBuilder(command)
            .directory(workingDir)
            .redirectErrorStream(true)
        val pbEnv = pb.environment()
        env.forEach { (k, v) -> pbEnv[k] = v }
        return pb.start()
    }

    /**
     * Terminates a managed process and its sub-processes.
     * When stopping the main server (`freellmapi_server`), delegates to [forceStopAll]
     * so root-spawned child processes (`uid=0`) are properly terminated via `su -c`.
     */
    fun stopProcess(processId: String): Boolean {
        if (processId == "freellmapi_server") {
            forceStopAll(null)
            return true
        }

        var anyStopped = false
        val toStop = if (processId.endsWith("_backend") || processId.endsWith("_client")) {
            listOf(processId)
        } else {
            listOf(processId, "${processId}_backend", "${processId}_client")
        }
        for (id in toStop) {
            val process = activeProcesses.remove(id) ?: continue
            processListeners.remove(id)
            try {
                process.destroy()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    process.destroyForcibly()
                }
                anyStopped = true
            } catch (e: Exception) {
                Log.e(TAG, "Error stopping process $id", e)
            }
        }

        return anyStopped
    }

    /**
     * Forcefully terminates all FreeLLMAPI processes (Node.js, tsx, Vite) via root shell
     * and frees ports 3001 and 5173.
     */
    fun forceStopAll(context: Context? = null, onOutput: ((String) -> Unit)? = null) {
        activeProcesses.values.forEach { process ->
            try {
                process.destroy()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    process.destroyForcibly()
                }
            } catch (_: Exception) {}
        }
        activeProcesses.clear()
        processListeners.clear()

        val su = findSuBinary()
        if (su != null) {
            try {
                val killScript = "pkill -9 -f 'libnode.so'; pkill -9 -f 'loader.mjs'; pkill -9 -f 'vite'; pkill -9 -f 'tsx'; pkill -9 -f 'src/index.ts'; kill -9 \$(lsof -t -i:3001 -i:5173 2>/dev/null) 2>/dev/null || fuser -k 3001/tcp 5173/tcp 2>/dev/null || true"
                val suCmd = buildSuCommand(killScript)
                ProcessBuilder(suCmd)
                    .redirectErrorStream(true)
                    .start()
                    .waitFor()
            } catch (e: Exception) {
                Log.w(TAG, "Error during forceStopAll: ${e.message}")
            }
        } else {
            // Orphans from prior runs (re-parented to init) survive because
            // the su-pkill above is unavailable. A non-root pkill can only signal
            // processes of our own uid, so this safely clears our own leaked node/
            // vite/esbuild processes without touching system processes. Without this,
            // a stale backend keeps port 3001 and the fresh start fails with EADDRINUSE.
            try {
                val killScript = "pkill -9 -f 'libnode.so' 2>/dev/null; " +
                    "pkill -9 -f 'loader.mjs' 2>/dev/null; " +
                    "pkill -9 -f 'vite/bin/vite.js' 2>/dev/null; " +
                    "pkill -9 -f '/tsx/' 2>/dev/null; " +
                    "pkill -9 -f 'src/index.ts' 2>/dev/null; true"
                ProcessBuilder("/system/bin/sh", "-c", killScript)
                    .redirectErrorStream(true)
                    .start()
                    .waitFor(5, java.util.concurrent.TimeUnit.SECONDS)
                Thread.sleep(300)
            } catch (e: Exception) {
                Log.w(TAG, "pkill failed: ${e.message}")
            }
        }
        onOutput?.invoke("[Server] Stopped all FreeLLMAPI instances. Ports 3001 and 5173 released.")
    }

    private fun startAsyncProcess(
        context: Context,
        processId: String,
        command: List<String>,
        workingDir: File,
        extraEnv: Map<String, String>,
        onOutput: (String) -> Unit,
        onProcessExit: ((processId: String, exitCode: Int) -> Unit)? = null
    ) {
        activeProcesses.remove(processId)?.let { existing ->
            try {
                existing.destroy()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    existing.destroyForcibly()
                }
            } catch (_: Exception) {}
        }

        val process = try {
            spawnProcess(context, command, workingDir, extraEnv)
        } catch (e: Exception) {
            onOutput("Failed to start process: ${e.message}")
            onProcessExit?.invoke(processId, -1)
            return
        }

        activeProcesses[processId] = process
        processListeners[processId] = onOutput

        Thread {
            try {
                BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        line?.let { onOutput(it) }
                    }
                }
            } catch (e: Exception) {
                onOutput("Process stream ended: ${e.message}")
            } finally {
                activeProcesses.remove(processId)
                processListeners.remove(processId)
                val exit = try { process.exitValue() } catch (_: Exception) { -1 }
                try {
                    onOutput("Process terminated with exit code $exit")
                } catch (_: Exception) {}
                onProcessExit?.invoke(processId, exit)
            }
        }.start()
    }

    /**
     * Runs a process synchronously while streaming output line-by-line.
     */
    suspend fun runStreamingProcess(
        context: Context,
        processId: String,
        command: List<String>,
        workingDir: File,
        extraEnv: Map<String, String> = emptyMap(),
        onOutput: (String) -> Unit
    ): ProcessResult = withContext(Dispatchers.IO) {
        stopProcess(processId)

        val sb = StringBuilder()

        try {
            val process = spawnProcess(context, command, workingDir, extraEnv)
            activeProcesses[processId] = process

            BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val l = line ?: break
                    sb.appendLine(l)
                    onOutput(l)
                }
            }

            val exitCode = process.waitFor()
            activeProcesses.remove(processId)
            ProcessResult(exitCode, sb.toString())
        } catch (e: Exception) {
            activeProcesses.remove(processId)
            if (e !is kotlinx.coroutines.CancellationException) {
                onOutput("Execution error: ${e.message}")
            }
            ProcessResult(-1, sb.toString(), e.message)
        } finally {
            stopProcess(processId)
        }
    }

    /**
     * Synchronous execution for short inspection commands.
     */
    suspend fun executeCommand(
        context: Context,
        command: List<String>,
        workingDir: File,
        extraEnv: Map<String, String> = emptyMap()
    ): ProcessResult = withContext(Dispatchers.IO) {
        try {
            val process = spawnProcess(context, command, workingDir, extraEnv)
            val text = process.inputStream.bufferedReader().use { it.readText() }
            val exitCode = process.waitFor()
            ProcessResult(exitCode, text)
        } catch (e: Exception) {
            ProcessResult(-1, "", e.message)
        }
    }

    /**
     * Builds and caches a consolidated PEM CA bundle from Android's system certificates
     * in /system/etc/security/cacerts so Node.js and OpenSSL can verify TLS connections
     * without Termux or external certificate bundles.
     */
    fun ensureCaBundle(context: Context): File {
        val tlsDir = File(context.filesDir, "etc/tls").apply { mkdirs() }
        val certFile = File(tlsDir, "cert.pem")
        if (!certFile.exists() || certFile.length() < 1024) {
            try {
                val systemCacerts = File("/system/etc/security/cacerts")
                val certFiles = systemCacerts.listFiles { f -> f.extension == "0" }
                if (!certFiles.isNullOrEmpty()) {
                    certFile.outputStream().buffered().use { out ->
                        for (cf in certFiles) {
                            try {
                                cf.inputStream().buffered().use { input ->
                                    input.copyTo(out)
                                }
                                out.write('\n'.code)
                            } catch (_: Exception) {}
                        }
                    }
                    certFile.setReadable(true, false)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to build system cert bundle: ${e.message}")
            }
        }
        return certFile
    }

    private fun setupEnvironment(
        context: Context,
        env: MutableMap<String, String>,
        extraEnv: Map<String, String>
    ) {
        val nativeLibDir = context.applicationInfo.nativeLibraryDir
        val runtimeBin = File(context.filesDir, "runtime/bin").absolutePath
        val usrBin = File(context.filesDir, "usr/bin").absolutePath
        val runtimeLib = File(context.filesDir, "runtime/lib").absolutePath
        val usrLib = File(context.filesDir, "usr/lib").absolutePath
        val existingPath = env["PATH"] ?: "/system/bin:/system/xbin"
        val existingLd = env["LD_LIBRARY_PATH"]

        env["PATH"] = "$nativeLibDir:$runtimeBin:$usrBin:$existingPath"
        env["LD_LIBRARY_PATH"] = if (!existingLd.isNullOrEmpty()) "$nativeLibDir:$runtimeLib:$usrLib:$existingLd" else "$nativeLibDir:$runtimeLib:$usrLib"
        env["OPENSSL_CONF"] = "/dev/null"
        env["SSL_CERT_DIR"] = "/system/etc/security/cacerts"

        // App-uid: filesDir binaries are not exec-permitted (SELinux W^X),
        // so node cannot spawn the esbuild binary it installs in node_modules. The
        // APK bundles a matching esbuild as libesbuild.so in nativeLibraryDir (which
        // IS exec-permitted); point esbuild at it so its native service starts.
        val esbuildBin = File(nativeLibDir, "libesbuild.so")
        if (esbuildBin.exists()) {
            env["ESBUILD_BINARY_PATH"] = esbuildBin.absolutePath
        }

        val caCertFile = ensureCaBundle(context)
        if (caCertFile.exists() && caCertFile.length() > 0) {
            env["SSL_CERT_FILE"] = caCertFile.absolutePath
            env["NODE_EXTRA_CA_CERTS"] = caCertFile.absolutePath
        }

        env["HOME"] = File(context.filesDir, "home").apply { mkdirs() }.absolutePath
        env["TMPDIR"] = File(context.cacheDir, "tmp").apply { mkdirs() }.absolutePath
        env["NODE_ENV"] = "development"

        extraEnv.forEach { (k, v) -> env[k] = v }
    }
}
