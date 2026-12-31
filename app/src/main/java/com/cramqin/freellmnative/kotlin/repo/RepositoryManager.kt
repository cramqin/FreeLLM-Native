package com.cramqin.freellmnative.repo

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.cramqin.freellmnative.runtime.NodeRuntime
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import java.io.File

/**
 * Validated status of a selected FreeLLMAPI repository directory.
 */
data class RepoValidationResult(
    val isValid: Boolean,
    val path: String,
    val uriString: String? = null,
    val name: String? = null,
    val version: String? = null,
    val hasServerWorkspace: Boolean = false,
    val hasClientWorkspace: Boolean = false,
    val hasSharedWorkspace: Boolean = false,
    val hasGit: Boolean = false,
    val nodeModulesInstalled: Boolean = false,
    val errorMessage: String? = null
)

/**
 * Manages FreeLLMAPI repository selection, SAF persistence, validation, and working tree synchronization.
 */
object RepositoryManager {

    private const val PREFS_NAME = "freellmapi_repo_prefs"
    private const val KEY_REPO_URI = "selected_repo_uri"
    private const val KEY_REPO_PATH = "selected_repo_path"

    fun getSavedRepoUri(context: Context): Uri? {
        val uriStr = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_REPO_URI, null)
        return uriStr?.let { Uri.parse(it) }
    }

    fun getSavedRepoPath(context: Context): String? {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_REPO_PATH, null)
    }

    fun saveRepoSelection(context: Context, uri: Uri?, path: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_REPO_URI, uri?.toString())
            .putString(KEY_REPO_PATH, path)
            .apply()
    }

    fun clearSavedRepo(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_REPO_URI)
            .remove(KEY_REPO_PATH)
            .apply()
    }

    /**
     * Persists URI permission across device reboots when selected via SAF.
     */
    fun takePersistablePermissions(context: Context, uri: Uri) {
        try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
        } catch (_: SecurityException) {
            // Some URIs or devices may ignore takePersistableUriPermission
        }
    }

    /**
     * Resolves an actual filesystem path from a SAF Document tree URI or direct path.
     */
    fun resolvePathFromUri(uri: Uri): String {
        val path = uri.path ?: return uri.toString()
        if (path.startsWith("/storage/")) return path

        // Parse tree uri like /tree/primary:FreeLLMAPI
        val docId = when {
            uri.authority == "com.android.externalstorage.documents" -> {
                val segments = path.split(":")
                if (segments.size > 1) {
                    val relPath = segments[1]
                    if (path.contains("primary")) {
                        "/storage/emulated/0/$relPath"
                    } else {
                        "/storage/$relPath"
                    }
                } else path
            }
            else -> path
        }
        return docId.replace("//", "/")
    }

    /**
     * Validates whether the given directory contains a valid FreeLLMAPI repository.
     */
    fun validateDirectory(context: Context, dirPath: String, uri: Uri? = null): RepoValidationResult {
        val dir = File(dirPath)
        if (!dir.exists() || !dir.isDirectory) {
            // Check SAF fallback if direct File access is blocked
            if (uri != null) {
                return validateSafDocument(context, uri)
            }
            return RepoValidationResult(
                isValid = false,
                path = dirPath,
                errorMessage = "Directory does not exist or is not accessible."
            )
        }

        try {
            val pkgJsonFile = File(dir, "package.json")
            if (!pkgJsonFile.exists()) {
                if (uri != null) return validateSafDocument(context, uri)
                return RepoValidationResult(
                    isValid = false,
                    path = dirPath,
                    errorMessage = "package.json not found in selected directory. Please select the root of FreeLLMAPI."
                )
            }

            val pkgContent = pkgJsonFile.readText()
            val json = JSONObject(pkgContent)
            val name = json.optString("name", "freellmapi")

            val serverDir = File(dir, "server")
            val clientDir = File(dir, "client")
            val sharedDir = File(dir, "shared")
            val gitDir = File(dir, ".git")
            val nodeModulesDir = File(dir, "node_modules")

            val hasServer = serverDir.exists() && File(serverDir, "package.json").exists()
            val hasClient = clientDir.exists() && File(clientDir, "package.json").exists()
            val hasShared = sharedDir.exists() && File(sharedDir, "package.json").exists()
            val hasGit = gitDir.exists() && gitDir.isDirectory
            val hasModules = nodeModulesDir.exists() && nodeModulesDir.isDirectory

            if (!hasServer || !hasClient) {
                return RepoValidationResult(
                    isValid = false,
                    path = dirPath,
                    name = name,
                    hasServerWorkspace = hasServer,
                    hasClientWorkspace = hasClient,
                    hasSharedWorkspace = hasShared,
                    hasGit = hasGit,
                    errorMessage = "Directory is missing server/ or client/ workspaces expected by FreeLLMAPI."
                )
            }

            return RepoValidationResult(
                isValid = true,
                path = dirPath,
                uriString = uri?.toString(),
                name = name,
                hasServerWorkspace = hasServer,
                hasClientWorkspace = hasClient,
                hasSharedWorkspace = hasShared,
                hasGit = hasGit,
                nodeModulesInstalled = hasModules
            )
        } catch (e: Exception) {
            if (uri != null) {
                return validateSafDocument(context, uri)
            }
            return RepoValidationResult(
                isValid = false,
                path = dirPath,
                errorMessage = "Failed to parse package.json: ${e.message}"
            )
        }
    }

    private fun validateSafDocument(context: Context, treeUri: Uri): RepoValidationResult {
        val docFile = DocumentFile.fromTreeUri(context, treeUri)
            ?: return RepoValidationResult(
                isValid = false,
                path = treeUri.toString(),
                errorMessage = "Unable to access document tree."
            )

        val pkgJsonDoc = docFile.findFile("package.json")
            ?: return RepoValidationResult(
                isValid = false,
                path = treeUri.toString(),
                errorMessage = "package.json not found in selected storage tree."
            )

        return try {
            val content = context.contentResolver.openInputStream(pkgJsonDoc.uri)?.use {
                it.bufferedReader().readText()
            } ?: ""
            val json = JSONObject(content)
            val name = json.optString("name", "freellmapi")
            val hasServer = docFile.findFile("server")?.isDirectory == true
            val hasClient = docFile.findFile("client")?.isDirectory == true
            val hasShared = docFile.findFile("shared")?.isDirectory == true
            val hasGit = docFile.findFile(".git")?.isDirectory == true
            val hasModules = docFile.findFile("node_modules")?.isDirectory == true

            RepoValidationResult(
                isValid = hasServer && hasClient,
                path = resolvePathFromUri(treeUri),
                uriString = treeUri.toString(),
                name = name,
                hasServerWorkspace = hasServer,
                hasClientWorkspace = hasClient,
                hasSharedWorkspace = hasShared,
                hasGit = hasGit,
                nodeModulesInstalled = hasModules,
                errorMessage = if (!hasServer || !hasClient) "Missing server/ or client/ workspaces." else null
            )
        } catch (e: Exception) {
            RepoValidationResult(
                isValid = false,
                path = treeUri.toString(),
                errorMessage = "Failed to read package.json via SAF: ${e.message}"
            )
        }
    }

    /**
     * Provides the path to the internal execution workspace in app-private storage.
     */
    fun getInternalWorkspaceDir(context: Context): File {
        val workspace = File(context.filesDir, "workspace")
        if (!workspace.exists()) {
            workspace.mkdirs()
        }
        return workspace
    }

    val isSyncing = MutableStateFlow(false)

    /**
     * Synchronizes source files from external storage into the internal execution workspace.
     * Preserves node_modules in internal storage for native symlink support.
     */
    fun syncToInternalWorkspace(context: Context, sourceDir: File, onProgress: ((String) -> Unit)? = null): Boolean {
        if (isSyncing.value) return true
        isSyncing.value = true
        val targetDir = getInternalWorkspaceDir(context)
        return try {
            val uid = context.applicationInfo.uid
            val filesDir = context.filesDir.absolutePath
            try {
                val su = NodeRuntime.findSuBinary()
                if (su != null) {
                    val script = "mkdir -p '${targetDir.absolutePath}' && chown -R $uid:$uid '$filesDir' && chmod -R 775 '$filesDir'"
                    val suCmd = NodeRuntime.buildSuCommand(script)
                    ProcessBuilder(suCmd).redirectErrorStream(true).start().waitFor()
                }
            } catch (_: Exception) {}
            if (!targetDir.exists()) targetDir.mkdirs()

            onProgress?.invoke("Initializing and verifying runtime libraries...")
            NodeRuntime.ensureRuntimeLibraries(context, onProgress)
            onProgress?.invoke("Syncing repository source to execution workspace...")

            val canReadDirectly = File(sourceDir, "package.json").canRead()
            if (canReadDirectly) {
                copyDirectoryExceptModules(sourceDir, targetDir)
            } else {
                var synced = false
                if (NodeRuntime.findSuBinary() != null) {
                    onProgress?.invoke("Direct storage read restricted; syncing repository via root...")
                    synced = syncViaRoot(context, sourceDir, targetDir, onProgress)
                }
                if (!synced || !File(targetDir, "package.json").exists()) {
                    val savedUri = getSavedRepoUri(context)
                    if (savedUri != null) {
                        onProgress?.invoke("Syncing repository via Storage Access Framework (SAF)...")
                        syncViaSaf(context, savedUri, targetDir)
                    }
                }
            }

            if (!File(targetDir, "package.json").exists() || !File(targetDir, "server/package.json").exists()) {
                onProgress?.invoke("Sync error: package.json could not be read from ${sourceDir.absolutePath}. Please grant All Files Access or re-select the repository.")
                return false
            }

            syncDatabaseDirectory(sourceDir, targetDir, onProgress)
            bridgeGitIntoWorkspace(context, sourceDir, onProgress)
            patchViteConfigForLan(targetDir)
            patchAuthForLan(targetDir)
            patchAnthropicTracing(targetDir)
            patchForceNextSupport(targetDir)
            patchEsbuildOverride(targetDir)
            patchDisableStaticServing(targetDir)

            val targetModules = File(targetDir, "node_modules")
            val sourceModules = File(sourceDir, "node_modules")
            val isTargetComplete = targetModules.exists() && File(targetModules, "tsx").exists()
            if (!isTargetComplete && sourceModules.exists()) {
                onProgress?.invoke("Restoring node_modules from repository...")
                copyModules(context, sourceModules, targetModules, onProgress)
            }
            ensureBinariesExecutable(targetDir)
            onProgress?.invoke("Sync complete.")
            true
        } catch (e: Exception) {
            onProgress?.invoke("Sync error: ${e.message}")
            false
        } finally {
            isSyncing.value = false
        }
    }

    private fun isDatabaseHealthy(dbFile: File): Boolean {
        if (!dbFile.exists() || dbFile.length() == 0L) return false
        // 1. Fast structural check: a real SQLite file always starts with the
        // magic header. A file that lacks it is definitely garbage.
        val headerBytes = ByteArray(15)
        java.io.RandomAccessFile(dbFile, "r").use { raf ->
            raf.seek(0)
            raf.readFully(headerBytes)
        }
        if (String(headerBytes) != "SQLite format 3") {
            return false
        }
        // 2. Deeper check only when the file looks writable/quiet. While the
        // server holds the DB open (WAL active), openDatabase can fail or
        // quick_check can stall on locks — a live, locked DB is NOT corrupt,
        // so a lock/IO error here means "leave it alone".
        return try {
            val flags = android.database.sqlite.SQLiteDatabase.OPEN_READONLY or
                android.database.sqlite.SQLiteDatabase.NO_LOCALIZED_COLLATORS
            android.database.sqlite.SQLiteDatabase.openDatabase(dbFile.absolutePath, null, flags).use { db ->
                db.rawQuery("PRAGMA quick_check;", null).use { cursor ->
                    cursor.moveToFirst() && cursor.getString(0).equals("ok", ignoreCase = true)
                }
            }
        } catch (e: Exception) {
            // Locked / in-use by the running server: treat as healthy rather
            // than triggering a destructive re-seed of the repo copy.
            true
        }
    }

    /**
     * Atomically synchronizes server/data/ so SQLite main database (.db) and its WAL/SHM files
     * are never mismatched by per-file timestamp comparisons. Also self-heals if the workspace
     * database ever fails PRAGMA quick_check.
     */
    private fun syncDatabaseDirectory(sourceDir: File, targetDir: File, onProgress: ((String) -> Unit)? = null) {
        val sourceDataDir = File(sourceDir, "server/data")
        val targetDataDir = File(targetDir, "server/data")

        // 1. Copy .encryption-key and backups if absent in target (never overwrite existing)
        val sourceKey = File(sourceDataDir, ".encryption-key")
        val targetKey = File(targetDataDir, ".encryption-key")
        if (sourceKey.exists() && !targetKey.exists()) {
            if (!targetDataDir.exists()) targetDataDir.mkdirs()
            sourceKey.copyTo(targetKey, overwrite = false)
        }
        val sourceBackups = File(sourceDataDir, "backups")
        val targetBackups = File(targetDataDir, "backups")
        if (sourceBackups.exists() && sourceBackups.isDirectory) {
            if (!targetBackups.exists()) targetBackups.mkdirs()
            sourceBackups.listFiles()?.forEach { bf ->
                val tf = File(targetBackups, bf.name)
                if (!tf.exists()) {
                    bf.copyTo(tf, overwrite = false)
                }
            }
        }

        // 2. The internal workspace DB is the authoritative source of truth.
        // Only seed from the external repo when the internal DB does not
        // yet exist (first import). A healthy internal DB is never touched.
        val targetDb = File(targetDataDir, "freeapi.db")
        when {
            targetDb.exists() -> {
                if (isDatabaseHealthy(targetDb)) return
                // Corrupted internal DB: back it up aside and re-seed from
                // the external repo so the next import starts clean instead
                // of re-attempting a broken file forever.
                val backup = File(targetDataDir, "freeapi.db.corrupt-${System.currentTimeMillis()}")
                targetDb.copyTo(backup, overwrite = false)
                onProgress?.invoke("Internal database was corrupted; re-seeding from repository (broken copy backed up).")
                listOf("-wal", "-shm").forEach { suffix ->
                    File(targetDataDir, "freeapi.db$suffix").delete()
                }
                targetDb.delete()
            }
            File(targetDataDir, "freeapi.db-wal").exists() || File(targetDataDir, "freeapi.db-shm").exists() -> {
                // WAL/SHM exist without the main DB — stale crash leftovers; drop them
                File(targetDataDir, "freeapi.db-wal").delete()
                File(targetDataDir, "freeapi.db-shm").delete()
            }
        }

        val sourceDb = File(sourceDataDir, "freeapi.db")
        if (!sourceDb.exists()) return

        onProgress?.invoke("Seeding database from repository (first import)...")
        if (!targetDataDir.exists()) targetDataDir.mkdirs()
        sourceDb.copyTo(targetDb, overwrite = false)
        targetDb.setReadable(true, false)
        targetDb.setWritable(true, false)
        listOf("-wal", "-shm").forEach { suffix ->
            val sf = File(sourceDataDir, "freeapi.db$suffix")
            val tf = File(targetDataDir, "freeapi.db$suffix")
            if (sf.exists() && !tf.exists()) {
                sf.copyTo(tf, overwrite = false)
                tf.setReadable(true, false)
                tf.setWritable(true, false)
            }
        }
    }

    private fun copyModules(context: Context, source: File, target: File, onProgress: ((String) -> Unit)? = null) {
        val su = NodeRuntime.findSuBinary() ?: "su"
        try {
            target.parentFile?.mkdirs()
            val uid = context.applicationInfo.uid
            val script = "mkdir -p '${target.parentFile?.absolutePath}' && rm -rf '${target.absolutePath}' && cp -r '${source.absolutePath}' '${target.absolutePath}' && chown -R $uid:$uid '${target.absolutePath}' && chmod -R 775 '${target.absolutePath}'"
            val suCmd = NodeRuntime.buildSuCommand(script)
            val p = ProcessBuilder(suCmd)
                .redirectErrorStream(true)
                .start()
            val exit = p.waitFor()
            if (exit == 0 && target.exists()) {
                onProgress?.invoke("Restored node_modules successfully via root.")
                return
            } else {
                onProgress?.invoke("Root module copy returned exit code $exit, falling back to file copy...")
            }
        } catch (e: Exception) {
            onProgress?.invoke("Root module copy failed (${e.message}), falling back to file copy...")
        }
        source.copyRecursively(target, overwrite = true)
        onProgress?.invoke("Restored node_modules successfully via standard copy.")
    }

    internal fun ensureBinariesExecutable(workspaceDir: File) {
        try {
            val nm = File(workspaceDir, "node_modules")
            // npm .bin shims
            val binDir = File(nm, ".bin")
            if (binDir.exists() && binDir.isDirectory) {
                binDir.listFiles()?.forEach { file ->
                    file.setExecutable(true, false)
                    file.setReadable(true, false)
                }
            }
            // tsx dist
            val tsxDist = File(nm, "tsx/dist")
            if (tsxDist.exists() && tsxDist.isDirectory) {
                tsxDist.listFiles()?.forEach { file ->
                    file.setExecutable(true, false)
                    file.setReadable(true, false)
                }
            }
            // Native platform binaries that node EXECVEs as child processes.
            // Root (uid 0) bypasses the DAC exec-bit check, but the internal
            // app-uid path cannot: these files must carry an exec bit or
            // node's child spawn fails with EACCES.
            val esbuildDir = File(nm, "@esbuild")
            if (esbuildDir.exists() && esbuildDir.isDirectory) {
                esbuildDir.listFiles { f -> f.isDirectory }?.forEach { platDir ->
                    File(platDir, "bin").listFiles()?.forEach { f ->
                        if (f.isFile) { f.setExecutable(true, false); f.setReadable(true, false) }
                    }
                }
            }
            val esMainBin = File(nm, "esbuild/bin")
            esMainBin.listFiles()?.forEach { f ->
                if (f.isFile) { f.setExecutable(true, false); f.setReadable(true, false) }
            }
            val swcDir = File(nm, "@swc")
            if (swcDir.exists() && swcDir.isDirectory) {
                swcDir.listFiles { f -> f.isDirectory }?.forEach { platDir ->
                    File(platDir, "bin").listFiles()?.forEach { f ->
                        if (f.isFile) { f.setExecutable(true, false); f.setReadable(true, false) }
                    }
                }
            }
            ensureHighlightJsLanguages(workspaceDir)
        } catch (_: Exception) {}
    }

    /**
     * Self-heals missing ES language modules in highlight.js if an interrupted
     * shared storage copy truncated es/languages. Generates ES export wrappers
     * from intact lib/languages sources so Vite never fails to import languages.
     */
    private fun ensureHighlightJsLanguages(workspaceDir: File) {
        try {
            val hljsDir = File(workspaceDir, "node_modules/highlight.js")
            val libDir = File(hljsDir, "lib/languages")
            val esDir = File(hljsDir, "es/languages")
            if (libDir.exists() && esDir.exists()) {
                val libFiles = libDir.listFiles { _, name -> name.endsWith(".js") } ?: return
                for (libFile in libFiles) {
                    val esFile = File(esDir, libFile.name)
                    if (!esFile.exists() || esFile.length() == 0L) {
                        val content = libFile.readText(Charsets.UTF_8)
                        val esContent = content.replace(
                            Regex("""module\.exports\s*=\s*([a-zA-Z0-9_$]+)\s*;"""),
                            "export { $1 as default };"
                        )
                        esFile.writeText(esContent, Charsets.UTF_8)
                    }
                }
            }
        } catch (_: Exception) {}
    }

    private fun copyDirectoryExceptModules(source: File, target: File) {
        if (!source.exists()) return
        if (source.name == "node_modules" || source.name == ".git") return
        if (source.name == "data" && source.parentFile?.name == "server") return

        if (source.isDirectory) {
            if (!target.exists()) target.mkdirs()
            val files = source.listFiles() ?: return
            for (file in files) {
                if (file.name == "node_modules") continue
                if (file.name == "data" && source.name == "server") continue
                copyDirectoryExceptModules(file, File(target, file.name))
            }
        } else {
            // Copy if absent, modified, or different size (e.g. replaces empty/dummy lockfiles)
            if (!target.exists() || target.lastModified() < source.lastModified() || target.length() != source.length()) {
                try {
                    target.parentFile?.mkdirs()
                    source.copyTo(target, overwrite = true)
                } catch (_: Exception) {}
            }
        }
    }

    /**
     * Copies repository source files into the internal workspace via root shell when
     * Android Scoped Storage blocks direct java.io.File reads on external storage.
     * Preserves node_modules, .git, and server/data.
     */
    private fun syncViaRoot(
        context: Context,
        sourceDir: File,
        targetDir: File,
        onProgress: ((String) -> Unit)? = null
    ): Boolean {
        return try {
            val uid = context.applicationInfo.uid
            val src = sourceDir.absolutePath.replace("'", "'\\''")
            val dst = targetDir.absolutePath.replace("'", "'\\''")
            val script = "src='$src'; dst='$dst'; mkdir -p \"\$dst\" && " +
                "for item in \"\$src\"/* \"\$src\"/.[!.]* \"\$src\"/..?*; do " +
                "[ -e \"\$item\" ] || continue; " +
                "base=\"\$(basename \"\$item\")\"; " +
                "[ \"\$base\" = \"node_modules\" ] || [ \"\$base\" = \".git\" ] && continue; " +
                "if [ \"\$base\" = \"server\" ] && [ -d \"\$item\" ]; then " +
                "mkdir -p \"\$dst/server\"; " +
                "for sitem in \"\$item\"/* \"\$item\"/.[!.]* \"\$item\"/..?*; do " +
                "[ -e \"\$sitem\" ] || continue; " +
                "sbase=\"\$(basename \"\$sitem\")\"; " +
                "[ \"\$sbase\" = \"node_modules\" ] || [ \"\$sbase\" = \"data\" ] && continue; " +
                "cp -rf \"\$sitem\" \"\$dst/server/\"; " +
                "done; " +
                "elif [ \"\$base\" = \"client\" ] && [ -d \"\$item\" ]; then " +
                "mkdir -p \"\$dst/client\"; " +
                "for citem in \"\$item\"/* \"\$item\"/.[!.]* \"\$item\"/..?*; do " +
                "[ -e \"\$citem\" ] || continue; " +
                "cbase=\"\$(basename \"\$citem\")\"; " +
                "[ \"\$cbase\" = \"node_modules\" ] && continue; " +
                "cp -rf \"\$citem\" \"\$dst/client/\"; " +
                "done; " +
                "else " +
                "cp -rf \"\$item\" \"\$dst/\"; " +
                "fi; " +
                "done && chown -R $uid:$uid \"\$dst\" && chmod -R 775 \"\$dst\""

            val suCmd = NodeRuntime.buildSuCommand(script)
            val p = ProcessBuilder(suCmd).redirectErrorStream(true).start()
            val output = p.inputStream.bufferedReader().readText().trim()
            val exit = p.waitFor()
            if (exit != 0 && output.isNotEmpty()) {
                onProgress?.invoke("Root sync warning (code $exit): $output")
            }
            exit == 0 && File(targetDir, "package.json").exists()
        } catch (e: Exception) {
            onProgress?.invoke("Root sync failed (${e.message}), trying SAF fallback...")
            false
        }
    }

    /**
     * Copies repository source files into the internal workspace via Storage Access Framework (SAF).
     * Works on unrooted devices without MANAGE_EXTERNAL_STORAGE.
     */
    private fun syncViaSaf(context: Context, treeUri: Uri, targetDir: File) {
        val rootDoc = DocumentFile.fromTreeUri(context, treeUri) ?: return
        copySafDocumentExceptModules(context, rootDoc, targetDir, parentName = null)
    }

    private fun copySafDocumentExceptModules(
        context: Context,
        sourceDoc: DocumentFile,
        target: File,
        parentName: String?
    ) {
        val name = sourceDoc.name
        if (name == "node_modules" || name == ".git") return
        if (name == "data" && parentName == "server") return

        if (sourceDoc.isDirectory) {
            if (!target.exists()) target.mkdirs()
            for (child in sourceDoc.listFiles()) {
                val childName = child.name ?: continue
                if (childName == "node_modules" || childName == ".git") continue
                if (childName == "data" && name == "server") continue
                copySafDocumentExceptModules(context, child, File(target, childName), parentName = name)
            }
        } else if (sourceDoc.isFile) {
            val docModified = sourceDoc.lastModified()
            val docLength = sourceDoc.length()
            if (!target.exists() || target.lastModified() < docModified || (docLength > 0L && target.length() != docLength)) {
                try {
                    target.parentFile?.mkdirs()
                    context.contentResolver.openInputStream(sourceDoc.uri)?.buffered()?.use { input ->
                        target.outputStream().buffered().use { output ->
                            input.copyTo(output)
                        }
                    }
                } catch (_: Exception) {}
            }
        }
    }

    /**
     * Internal git bridge: the internal workspace has no `.git` (sync skips it) and,
     * without root or All Files Access, JGit cannot read the external `.git` directly.
     * Seed the internal `.git` from the external repository — via direct file copy
     * when readable, otherwise via the persisted SAF tree — so JGit-based operations
     * (update checks, commit history, rollback) work as the app uid. Idempotent.
     */
    internal fun bridgeGitIntoWorkspace(context: Context, sourceDir: File, onProgress: ((String) -> Unit)? = null) {
        val internalGit = File(getInternalWorkspaceDir(context), ".git")
        if (File(internalGit, "HEAD").exists()) return // already seeded
        onProgress?.invoke("Bridging .git into the workspace…")

        // 1. Direct file copy (All Files Access granted, or readable path).
        val srcGit = File(sourceDir, ".git")
        if (srcGit.exists() && srcGit.canRead()) {
            copyFileTree(srcGit, internalGit)
            if (File(internalGit, "HEAD").exists()) {
                onProgress?.invoke(".git available in workspace.")
                return
            }
        }

        // 2. SAF stream of the external .git into the internal workspace.
        val treeUri = getSavedRepoUri(context) ?: run {
            onProgress?.invoke("No SAF tree grant available to bridge .git.")
            return
        }
        try {
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri) ?: return
            val gitDoc = rootDoc.findFile(".git") ?: run {
                onProgress?.invoke(".git not found in the selected folder.")
                return
            }
            internalGit.deleteRecursively()
            copyDocumentFileToDisk(context, gitDoc, internalGit)
            if (File(internalGit, "HEAD").exists()) {
                onProgress?.invoke(".git bridged via SAF into the workspace.")
            } else {
                onProgress?.invoke(".git bridge produced an incomplete directory.")
            }
        } catch (e: Exception) {
            onProgress?.invoke(".git bridge failed: ${e.message}")
        }
    }

    /** Returns the internal workspace `.git` directory if it has been bridged and is usable. */
    fun getInternalGitDir(context: Context): File? {
        val g = File(getInternalWorkspaceDir(context), ".git")
        return if (g.exists() && File(g, "HEAD").exists()) g else null
    }

    /**
     * Best-effort: overwrite the external repository's `.git` with the internal one,
     * keeping the user's external clone's refs in sync after a internal pull/rollback.
     * Fails silently (SAF overwrite of an existing file) if the grant is unavailable.
     */
    internal fun writeGitBackToExternal(context: Context, onProgress: ((String) -> Unit)? = null) {
        val src = getInternalGitDir(context) ?: return
        val treeUri = getSavedRepoUri(context) ?: return
        try {
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri) ?: return
            var gitDoc = rootDoc.findFile(".git") ?: rootDoc.createDirectory(".git") ?: return
            onProgress?.invoke("Syncing .git back to the external repository…")
            writeLocalToDocumentFile(context, gitDoc, src)
        } catch (_: Exception) {
            // Best-effort; the app runs from the internal workspace regardless.
        }
    }

    /** Recursively copy a local directory tree into another local directory. */
    private fun copyFileTree(srcDir: File, targetDir: File) {
        if (!srcDir.exists()) return
        targetDir.mkdirs()
        for (f in srcDir.listFiles() ?: return) {
            val t = File(targetDir, f.name)
            if (f.isDirectory) {
                copyFileTree(f, t)
            } else {
                try { f.copyTo(t, overwrite = true) } catch (_: Exception) {}
            }
        }
    }

    /** Recursively stream a SAF DocumentFile subtree into a local directory. */
    private fun copyDocumentFileToDisk(context: Context, doc: DocumentFile, target: File) {
        if (doc.isFile) {
            target.parentFile?.mkdirs()
            try {
                context.contentResolver.openInputStream(doc.uri)?.buffered()?.use { input ->
                    target.outputStream().buffered().use { output -> input.copyTo(output) }
                }
            } catch (_: Exception) {}
            return
        }
        target.mkdirs()
        for (child in doc.listFiles()) {
            val cn = child.name ?: continue
            copyDocumentFileToDisk(context, child, File(target, cn))
        }
    }

    /** Overwrite-or-create files in a SAF DocumentFile from a local directory (best-effort). */
    private fun writeLocalToDocumentFile(context: Context, doc: DocumentFile, srcDir: File) {
        for (f in srcDir.listFiles() ?: return) {
            if (f.isDirectory) {
                val d = doc.findFile(f.name) ?: doc.createDirectory(f.name) ?: continue
                writeLocalToDocumentFile(context, d, f)
            } else {
                val dest = doc.findFile(f.name) ?: doc.createFile("application/octet", f.name) ?: continue
                try {
                    context.contentResolver.openOutputStream(dest.uri)?.buffered()?.use { output ->
                        f.inputStream().buffered().use { input -> input.copyTo(output) }
                    }
                } catch (_: Exception) {}
            }
        }
    }

    /**
     * After a internal JGit pull has moved the internal workspace's working tree to the
     * new commit, re-apply the app's source patches and make native binaries executable.
     * Unlike [syncToInternalWorkspace], it does NOT re-copy source from the external repo
     * (which is stale under internal and would revert the just-pulled files).
     */
    internal fun refreshInternalWorkspaceAfterUpdate(context: Context, onProgress: ((String) -> Unit)? = null) {
        val target = getInternalWorkspaceDir(context)
        onProgress?.invoke("Re-applying source patches after update…")
        patchViteConfigForLan(target)
        patchAuthForLan(target)
        patchAnthropicTracing(target)
        patchForceNextSupport(target)
        patchEsbuildOverride(target)
        patchDisableStaticServing(target)
        ensureBinariesExecutable(target)
        onProgress?.invoke("Post-update refresh complete.")
    }

    /**
     * Patches client/vite.config.ts proxy configuration so that Vite forwards
     * loopback Origin and Host headers to Express. This enables seamless LAN authentication
     * on mobile and remote LAN browser clients without 403 Forbidden desktop-session errors.
     */
    /**
     * Patches server/src/app.ts so static serving of the client build is disabled.
     * In the internal runtime the dashboard is served by the Vite dev server on :5173,
     * while the Express backend only needs to handle the API. Without this patch the
     * backend mounts `express.static(client/dist)` and SPA-fallbacks every non-API GET
     * to `client/dist/index.html` — a path that is never built in dev mode — which
     * throws `ENOENT: no such file or directory, stat …/client/dist/index.html` on
     * the first request.
     *
     * The patch is idempotent and re-applied after every git pull via
     * [refreshInternalWorkspaceAfterUpdate].
     */
    fun patchDisableStaticServing(workspaceDir: File) {
        try {
            val appFile = File(workspaceDir, "server/src/app.ts")
            if (!appFile.exists()) return
            var content = appFile.readText()
            if (content.contains("SERVE_STATIC_ASSETS")) return
            val target = "if (cfg.serveStaticAssets) {"
            val replacement = """if (cfg.serveStaticAssets && process.env.SERVE_STATIC_ASSETS !== "0") {"""
            if (content.contains(target)) {
                content = content.replace(target, replacement)
                appFile.writeText(content)
                android.util.Log.i("RepositoryManager", "Patched app.ts to honour SERVE_STATIC_ASSETS=0 (internal Vite dev mode).")
            }
        } catch (e: Exception) {
            android.util.Log.w("RepositoryManager", "Static-serving patch failed: ${e.message}")
        }
    }

    fun patchViteConfigForLan(workspaceDir: File) {
        try {
            val viteConfigFile = File(workspaceDir, "client/vite.config.ts")
            if (!viteConfigFile.exists()) return
            var content = viteConfigFile.readText()
            if (content.contains("origin: `http://127.0.0.1:\${serverPort}`")) return

            val oldProxyStringPattern = Regex("'/api':\\s*`http://(?:127\\.0\\.0\\.1|localhost):\\$\\{serverPort\\}`")
            if (oldProxyStringPattern.containsMatchIn(content)) {
                val replacement = """
        '/api': {
          target: `http://127.0.0.1:${'$'}{serverPort}`,
          changeOrigin: true,
          headers: {
            origin: `http://127.0.0.1:${'$'}{serverPort}`,
          },
        }
                """.trimIndent()
                content = oldProxyStringPattern.replace(content, replacement)
                viteConfigFile.writeText(content)
            }
        } catch (_: Exception) {}
    }

    /**
     * Patches server/src/routes/auth.ts and server/src/routes/keys.ts so that when
     * FREEAPI_ALLOW_LAN_DESKTOP=1 is passed, desktop sign-in and key revealing/exporting
     * succeed seamlessly for mobile and remote LAN browsers without blocking on loopback
     * or demanding the hidden machine account's password.
     */
    /**
     * Internal execution fix: the APK bundles a specific esbuild native binary
     * (libesbuild.so in nativeLibraryDir, selected because filesDir binaries are
     * not exec-permitted by SELinux). esbuild's JS verifies the spawned binary's
     * version matches its own package version; if the monorepo resolves a
     * different esbuild, the bundled binary would be rejected. Pin esbuild to the
     * bundled version via an `overrides` entry in the root package.json so every
     * `npm install` stays in sync with the shipped binary.
     */
    private const val BUNDLED_ESBUILD_VERSION = "0.28.2"

    fun patchEsbuildOverride(workspaceDir: File) {
        try {
            val pkg = File(workspaceDir, "package.json")
            if (!pkg.exists()) return
            val obj = JSONObject(pkg.readText())
            val overrides = obj.optJSONObject("overrides") ?: JSONObject()
            if (overrides.optString("esbuild", "").isEmpty()) {
                overrides.put("esbuild", BUNDLED_ESBUILD_VERSION)
                obj.put("overrides", overrides)
                pkg.writeText(obj.toString(2))
                android.util.Log.i("RepositoryManager", "Pinned esbuild to $BUNDLED_ESBUILD_VERSION in package.json overrides")
            }
        } catch (e: Exception) {
            android.util.Log.w("RepositoryManager", "esbuild override pin failed: ${e.message}")
        }
    }

    fun patchAuthForLan(workspaceDir: File) {
        try {
            // 1. Patch server/src/routes/auth.ts
            val authFile = File(workspaceDir, "server/src/routes/auth.ts")
            if (authFile.exists()) {
                var content = authFile.readText()
                var modified = false
                val desktopTarget = "if (!isLoopbackRemote(req)) return false;\n  const host = hostnameOf(req.headers.host);"
                val desktopReplacement = "if (process.env.FREEAPI_ALLOW_LAN_DESKTOP === '1') return true;\n  if (!isLoopbackRemote(req)) return false;\n  const host = hostnameOf(req.headers.host);"
                if (!content.contains("FREEAPI_ALLOW_LAN_DESKTOP === '1'") && content.contains(desktopTarget)) {
                    content = content.replace(desktopTarget, desktopReplacement)
                    modified = true
                }
                val setupTarget = "if (!isLoopbackRemote(req) && !setupCodeMatches((req.body ?? {}).setupCode)) {"
                val setupReplacement = "if (process.env.FREEAPI_ALLOW_LAN_DESKTOP !== '1' && !isLoopbackRemote(req) && !setupCodeMatches((req.body ?? {}).setupCode)) {"
                if (content.contains(setupTarget)) {
                    content = content.replace(setupTarget, setupReplacement)
                    modified = true
                }
                if (modified) {
                    authFile.writeText(content)
                }
            }

            // 2. Patch server/src/routes/keys.ts
            val keysFile = File(workspaceDir, "server/src/routes/keys.ts")
            if (keysFile.exists()) {
                var content = keysFile.readText()
                val keysTarget = "function skipsReauth(req: Request): boolean {\n  return process.env.FREEAPI_DESKTOP === '1' && isLoopbackRemote(req);\n}"
                val keysReplacement = "function skipsReauth(req: Request): boolean {\n  if (process.env.FREEAPI_ALLOW_LAN_DESKTOP === '1') return true;\n  return process.env.FREEAPI_DESKTOP === '1' && isLoopbackRemote(req);\n}"
                if (!content.contains("FREEAPI_ALLOW_LAN_DESKTOP === '1'") && content.contains(keysTarget)) {
                    content = content.replace(keysTarget, keysReplacement)
                    keysFile.writeText(content)
                }
            }
        } catch (_: Exception) {}
    }

    /**
     * Injects traceRouteEvent calls into server/src/routes/anthropic.ts so that calls to
     * /v1/messages emit real-time hopping, in-progress, and completion telemetry to the Android manager.
     */
    fun patchAnthropicTracing(workspaceDir: File) {
        try {
            val anthropicFile = File(workspaceDir, "server/src/routes/anthropic.ts")
            if (!anthropicFile.exists()) return
            var content = anthropicFile.readText()
            if (content.contains("traceRouteEvent")) return

            // 1. Add traceRouteEvent import
            val oldImport = "sessionIdentityMessages } from './proxy.js';"
            val newImport = "sessionIdentityMessages, traceRouteEvent } from './proxy.js';"
            if (content.contains(oldImport)) {
                content = content.replace(oldImport, newImport)
            } else if (content.contains("from './proxy.js';")) {
                content = content.replace("from './proxy.js';", ", traceRouteEvent } from './proxy.js';")
                    .replace("{,", "{")
            }

            // 2. Inject dispatch start/next
            val dispatchPattern = "dispatch: async (route, attempt, dispatchCtx) => {"
            val dispatchReplacement = """dispatch: async (route, attempt, dispatchCtx) => {
      traceRouteEvent('Proxy', {
        event: attempt === 0 ? 'start' : 'next',
        requestId: "msg",
        attempt,
        platform: route.platform,
        model: route.modelId,
        requestedModel: attempt === 0 ? (pinnedModelId ?? requestedModel) : undefined,
      });"""
            if (content.contains(dispatchPattern)) {
                content = content.replace(dispatchPattern, dispatchReplacement)
            }

            // 3. Inject non-streaming ok
            val nonStreamOkTarget = "res.json(anthropicResponse);"
            val nonStreamOkReplacement = """traceRouteEvent('Proxy', {
        event: 'ok',
        requestId: "msg",
        attempt,
        platform: route.platform,
        model: route.modelId,
        latencyMs: Date.now() - start,
        outputTokens: completionTokens,
      });
      res.json(anthropicResponse);"""
            if (content.contains(nonStreamOkTarget)) {
                content = content.replace(nonStreamOkTarget, nonStreamOkReplacement)
            }

            // 4. Inject non-streaming logFailure
            val logFailureTarget = "logFailure: (route, err) => {"
            val logFailureReplacement = """logFailure: (route, err) => {
      traceRouteEvent('Proxy', {
        event: 'fail',
        requestId: "msg",
        attempt: attemptLog.length,
        platform: route.platform,
        model: route.modelId,
        error: sanitizeProviderErrorMessage(err.message),
      });"""
            if (content.contains(logFailureTarget)) {
                content = content.replace(logFailureTarget, logFailureReplacement)
            }

            // 5. Inject streamCompletion ok
            val streamOkTarget = "logRequest(route.platform, route.modelId, route.keyId, 'success', inputTokens, outputTokens, Date.now() - ctx.start, null, null, ctx.pinnedModelId, null, 'http');"
            val streamOkReplacement = """logRequest(route.platform, route.modelId, route.keyId, 'success', inputTokens, outputTokens, Date.now() - ctx.start, null, null, ctx.pinnedModelId, null, 'http');
    traceRouteEvent('Proxy', {
      event: 'ok',
      requestId: "msg",
      attempt: ctx.attempt,
      platform: route.platform,
      model: route.modelId,
      latencyMs: Date.now() - ctx.start,
      outputTokens,
    });"""
            if (content.contains(streamOkTarget)) {
                content = content.replace(streamOkTarget, streamOkReplacement)
            }

            // 6. Inject streamCompletion fail
            val streamFailTarget = "if (messageStarted || headersSentEarly) {"
            val streamFailReplacement = """traceRouteEvent('Proxy', {
      event: 'fail',
      requestId: "msg",
      attempt: ctx.attempt,
      platform: route.platform,
      model: route.modelId,
      error: sanitizeProviderErrorMessage(err.message),
    });
    if (messageStarted || headersSentEarly) {"""
            val catchIdx = content.indexOf("async function streamCompletion")
            if (catchIdx >= 0) {
                val sub = content.substring(catchIdx)
                val replacedSub = sub.replaceFirst(streamFailTarget, streamFailReplacement)
                content = content.substring(0, catchIdx) + replacedSub
            }

            anthropicFile.writeText(content)
        } catch (_: Exception) {}
    }

    /**
     * Injects forceNextInFlight support into server/src/lib/fallback-loop.ts and server/src/app.ts
     * to allow mobile clients to skip/force-hop in-flight LLM requests via POST /api/runtime/force-next.
     */
    fun patchForceNextSupport(workspaceDir: File) {
        try {
            val loopFile = File(workspaceDir, "server/src/lib/fallback-loop.ts")
            if (loopFile.exists()) {
                var content = loopFile.readText()
                if (!content.contains("forceNextInFlight")) {
                    val forceDef = """let activeForceNextFn: (() => void) | null = null;
let forceNextTriggered = false;

export function forceNextInFlight(): boolean {
  if (activeForceNextFn) {
    try {
      forceNextTriggered = true;
      activeForceNextFn();
      return true;
    } catch (e) {
      console.error('[FallbackLoop] Error triggering force-next:', e);
    }
  }
  return false;
}
"""
                    content = forceDef + "\n" + content

                    val oldTry = "outcome = await withKeyProxy("
                    val newTry = "activeForceNextFn = () => hooks.abortInFlight?.();\n      outcome = await withKeyProxy("
                    content = content.replace(oldTry, newTry)

                    val oldCatch = "if (isClientAbortError(err)) {"
                    val newCatch = """if (forceNextTriggered) {
        forceNextTriggered = false;
        console.log("[FallbackLoop] User requested force-next on " + route.platform + "/" + route.modelId + " - hopping to next model in chain");
        hooks.logFailure(route, err, attempt);
        attempts.push({ platform: route.platform, modelId: route.modelId, keyOrdinal: keyOrdinal(route), errorClass: 'skipped' });
        traceAttempt('skipped', err);
        lastError = err;
        continue;
      }
      if (isClientAbortError(err)) {"""
                    content = content.replace(oldCatch, newCatch)

                    val oldFinally = "route.release?.();"
                    val newFinally = "route.release?.();\n      activeForceNextFn = null;"
                    content = content.replace(oldFinally, newFinally)

                    loopFile.writeText(content)
                }
            }

            val appFile = File(workspaceDir, "server/src/app.ts")
            if (appFile.exists()) {
                var content = appFile.readText()
                if (!content.contains("/api/runtime/force-next")) {
                    content = "import { forceNextInFlight } from './lib/fallback-loop.js';\n" + content
                    val pingTarget = "  // Health check — no auth required."
                    val routeBlock = """  // Force-skip / next attempt for current in-flight LLM request
  app.post('/api/runtime/force-next', (_req, res) => {
    const success = forceNextInFlight();
    res.json({ success, message: success ? 'Hopped to next model' : 'No in-progress model to skip' });
  });

"""
                    content = content.replace(pingTarget, routeBlock + pingTarget)
                    appFile.writeText(content)
                }
            }
        } catch (_: Exception) {}
    }
}
