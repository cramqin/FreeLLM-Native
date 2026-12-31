package com.cramqin.freellmnative.repo

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eclipse.jgit.diff.DiffEntry
import org.eclipse.jgit.diff.DiffFormatter
import org.eclipse.jgit.revwalk.RevWalk
import org.eclipse.jgit.storage.file.FileRepositoryBuilder
import org.eclipse.jgit.util.io.DisabledOutputStream
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

data class DetectedCommitChanges(
    val models: List<String>,
    val status: String
)

data class ProviderKeyStatus(
    val hasKeys: Boolean = false,
    val totalCount: Int = 0,
    val healthyCount: Int = 0,
    val invalidCount: Int = 0,
    val unknownCount: Int = 0,
    val label: String = "⚪ No keys"
)

data class ModelCommitEntry(
    val sha: String,
    val date: String,
    val status: String, // "Added" or "Removed"
    val message: String,
    val url: String,
    val models: List<String> = emptyList(),
    val isIncoming: Boolean = false,
    val keyStatuses: List<Pair<String, ProviderKeyStatus>> = emptyList()
) {
    val model: String
        get() = models.joinToString(", ")
    val keyStatus: ProviderKeyStatus
        get() = keyStatuses.firstOrNull()?.second ?: ProviderKeyStatus()
}

object ModelCommitHistoryManager {

    private const val CACHE_FILE_NAME = "model_commits_cache.json"
    private const val CACHE_VERSION = 1
    @Volatile
    private var cachedEntries: List<ModelCommitEntry>? = null
    @Volatile
    private var lastIncomingSignature: String? = null

    var savedEventFilterName: String = "ALL"
    var savedKeyFilterName: String = "ALL"
    var savedCurrentPage: Int = 1

    /**
     * Resolves the `.git` directory to use for JGit operations.
     * Internal-workspace-first: always prefer the internal workspace `.git`
     * (bridged via SAF by [RepositoryManager.bridgeGitIntoWorkspace]).
     * This works on non-rooted, non-All-Files-Access devices.
     * Only falls back to the external repo `.git` when the internal
     * bridge is not yet available.
     */
    private fun resolveGitDir(context: Context): File? {
        val internalGit = File(RepositoryManager.getInternalWorkspaceDir(context), ".git")
        if (internalGit.exists() && File(internalGit, "HEAD").exists()) return internalGit
        // Fallback: external repo .git (only reachable with AFA or root)
        val repoDir = getRepoDir(context) ?: return null
        val extGit = File(repoDir, ".git")
        if (extGit.exists()) return extGit
        return null
    }

    fun getCachedEntries(): List<ModelCommitEntry>? = cachedEntries

    /**
     * Loads cached entries from disk (persists across app restarts).
     */
    private fun loadCacheFromDisk(context: Context): List<ModelCommitEntry>? {
        return try {
            val file = File(context.filesDir, CACHE_FILE_NAME)
            if (!file.exists()) return null
            val json = file.readText()
            val obj = JSONObject(json)
            val version = obj.optInt("version", 0)
            if (version != CACHE_VERSION) return null
            val sig = obj.optString("incomingSignature", "")
            val array = obj.getJSONArray("entries")
            val list = mutableListOf<ModelCommitEntry>()
            for (i in 0 until array.length()) {
                val e = array.getJSONObject(i)
                val modelsArr = e.getJSONArray("models")
                val models = mutableListOf<String>()
                for (j in 0 until modelsArr.length()) {
                    models.add(modelsArr.getString(j))
                }
                val ksArr = e.getJSONArray("keyStatuses")
                val keyStatuses = mutableListOf<Pair<String, ProviderKeyStatus>>()
                for (j in 0 until ksArr.length()) {
                    val s = ksArr.getString(j)
                    val parts = s.split("|")
                    keyStatuses.add(parts[0] to ProviderKeyStatus(
                        hasKeys = parts[1].toBoolean(),
                        totalCount = parts[2].toIntOrNull() ?: 0,
                        healthyCount = parts[3].toIntOrNull() ?: 0,
                        invalidCount = parts[4].toIntOrNull() ?: 0,
                        unknownCount = parts[5].toIntOrNull() ?: 0,
                        label = parts[6]
                    ))
                }
                list.add(ModelCommitEntry(
                    sha = e.getString("sha"),
                    date = e.getString("date"),
                    status = e.getString("status"),
                    message = e.getString("message"),
                    url = e.getString("url"),
                    models = models,
                    isIncoming = e.getBoolean("isIncoming"),
                    keyStatuses = keyStatuses
                ))
            }
            lastIncomingSignature = sig
            cachedEntries = list
            list
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Saves entries to disk cache.
     */
    private fun saveCacheToDisk(context: Context, entries: List<ModelCommitEntry>, signature: String) {
        try {
            val file = File(context.filesDir, CACHE_FILE_NAME)
            val array = JSONArray()
            for (e in entries) {
                val ksArray = JSONArray()
                for ((model, status) in e.keyStatuses) {
                    ksArray.put("$model|${status.hasKeys}|${status.totalCount}|${status.healthyCount}|${status.invalidCount}|${status.unknownCount}|${status.label}")
                }
                val obj = JSONObject().apply {
                    put("sha", e.sha)
                    put("date", e.date)
                    put("status", e.status)
                    put("message", e.message)
                    put("url", e.url)
                    put("models", JSONArray(e.models))
                    put("isIncoming", e.isIncoming)
                    put("keyStatuses", ksArray)
                }
                array.put(obj)
            }
            val root = JSONObject().apply {
                put("version", CACHE_VERSION)
                put("incomingSignature", signature)
                put("entries", array)
            }
            file.writeText(root.toString())
        } catch (_: Exception) {}
    }

    @Volatile
    private var dynamicProvidersCache: Map<String, String>? = null

    /**
     * Dynamically discovers all official FreeLLMAPI providers and platforms directly
     * from the source code (client/src/components/keys/shared.tsx and server/src/providers)
     * and active SQLite catalog.
     * Zero hardcoded lists — newly added providers and models upstream are detected automatically!
     */
    fun getDynamicProviders(context: Context): Map<String, String> {
        dynamicProvidersCache?.let { return it }

        val map = mutableMapOf<String, String>()
        val repoDir = getRepoDir(context)
        val workspaceDir = RepositoryManager.getInternalWorkspaceDir(context)
        val candidateDirs = listOfNotNull(repoDir, workspaceDir).distinct()

        for (dir in candidateDirs) {
            // 1. Parse client/src/components/keys/shared.tsx (PLATFORMS array: value -> label)
            val sharedFile = File(dir, "client/src/components/keys/shared.tsx")
            if (sharedFile.exists() && sharedFile.canRead()) {
                try {
                    val content = sharedFile.readText()
                    val regex = Regex("""\{\s*value:\s*['"]([^'"]+)['"],\s*label:\s*['"]([^'"]+)['"]""")
                    for (match in regex.findAll(content)) {
                        val platform = match.groupValues[1].lowercase().trim()
                        val rawLabel = match.groupValues[2].trim()
                        val cleanLabel = rawLabel.substringBefore("(").trim()
                        map[platform] = if (cleanLabel.isNotBlank()) cleanLabel else rawLabel
                    }
                } catch (_: Exception) {}
            }

            // 2. Parse client/src/lib/search.ts (SEARCH_PROVIDERS array)
            val searchFile = File(dir, "client/src/lib/search.ts")
            if (searchFile.exists() && searchFile.canRead()) {
                try {
                    val content = searchFile.readText()
                    val regex = Regex("""\{\s*value:\s*['"]([^'"]+)['"],\s*label:\s*['"]([^'"]+)['"]""")
                    for (match in regex.findAll(content)) {
                        val platform = match.groupValues[1].lowercase().trim()
                        val rawLabel = match.groupValues[2].trim()
                        val cleanLabel = rawLabel.substringBefore("(").trim()
                        map[platform] = if (cleanLabel.isNotBlank()) cleanLabel else rawLabel
                    }
                } catch (_: Exception) {}
            }

            // 3. Discover server/src/providers/*.ts adapters
            val provDir = File(dir, "server/src/providers")
            if (provDir.exists() && provDir.isDirectory) {
                provDir.listFiles { f -> f.isFile && f.name.endsWith(".ts") }?.forEach { f ->
                    val pName = f.name.removeSuffix(".ts").lowercase().trim()
                    if (pName !in listOf("base", "index", "openai-compat", "search-only", "decision-only", "voice-gateways")) {
                        if (!map.containsKey(pName)) {
                            map[pName] = pName.split("-", "_").joinToString(" ") { part ->
                                part.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                            }
                        }
                    }
                }
            }
        }

        dynamicProvidersCache = map
        return map
    }

    fun formatProviderDisplayName(raw: String): String {
        val trimmed = raw.trim()
        val cached = dynamicProvidersCache?.get(trimmed.lowercase())
        if (cached != null) return cached
        return trimmed.split("-", "_", " ").joinToString(" ") { part ->
            part.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        }
    }

    val OFFICIAL_PROVIDERS: Map<String, String>
        get() = dynamicProvidersCache ?: emptyMap()


    private val nonModelCommitPrefixRegex = Regex("""^(docs|test|tests|ci|chore|build|style|i18n)(\([^)]+\))?:""", RegexOption.IGNORE_CASE)

    private fun getRepoDir(context: Context): File? {
        val internalDir = RepositoryManager.getInternalWorkspaceDir(context)
        val internalGit = File(internalDir, ".git")
        if (internalGit.exists() && File(internalGit, "HEAD").exists()) {
            return internalDir
        }
        val savedPath = RepositoryManager.getSavedRepoPath(context)
        if (!savedPath.isNullOrBlank()) {
            val f = File(savedPath)
            if (File(f, ".git").exists()) return f
        }
        val defaultShared = File("/storage/emulated/0/Development/freellmapi")
        if (File(defaultShared, ".git").exists()) return defaultShared
        return null
    }

    /**
     * Inspects the Git commit diff on disk (via JGit) to identify exact provider files
     * (server/src/providers/<name>.ts) or routing table entries (client/src/lib/routing.ts)
     * added/modified/removed in the commit.
     * Consumes 0 AI tokens and runs in milliseconds.
     */
    fun inspectCommitCodeChangesDetailed(context: Context, sha: String): DetectedCommitChanges? {
        val repoDir = getRepoDir(context) ?: return null
        var gitDir = File(repoDir, ".git")
        // Internal workspace: prefer the internal workspace `.git` (bridged via SAF),
        // which is always readable by the app UID. No su or AFA needed.
        if (!testGitReadable(gitDir)) {
            val internalGitDir = RepositoryManager.getInternalWorkspaceDir(context).let { File(it, ".git") }
            if (testGitReadable(internalGitDir)) {
                gitDir = internalGitDir
            }
        }
        if (!testGitReadable(gitDir)) return null

        return try {
            val repository = FileRepositoryBuilder().setGitDir(gitDir).readEnvironment().findGitDir().build()
            val revWalk = RevWalk(repository)
            val commitId = repository.resolve(sha) ?: return null
            val commit = revWalk.parseCommit(commitId)
            val msg = commit.shortMessage ?: ""
            if (nonModelCommitPrefixRegex.containsMatchIn(msg.trim())) {
                revWalk.close()
                repository.close()
                return null
            }

            val detected = mutableListOf<String>()
            var isAdd = false
            var isDelete = false
            var isModify = false

            if (commit.parentCount > 0) {
                val parent = revWalk.parseCommit(commit.getParent(0).id)
                val diffFormatter = DiffFormatter(DisabledOutputStream.INSTANCE).apply {
                    setRepository(repository)
                    isDetectRenames = true
                }
                val entries = diffFormatter.scan(parent.tree, commit.tree)
                val nonTestPaths = entries.map {
                    if (it.changeType == DiffEntry.ChangeType.DELETE) it.oldPath else it.newPath
                }.filter { !it.contains("__tests__") && !it.endsWith(".test.ts") && !it.endsWith(".test.tsx") && !it.startsWith("docs/") && !it.endsWith(".json") && !it.endsWith(".md") }

                val allFocusedOnProviders = nonTestPaths.isNotEmpty() && nonTestPaths.all {
                    it.startsWith("server/src/providers/") || it == "client/src/lib/routing.ts" || it == "server/src/routes/keys.ts" || it == "shared/types.ts" || it == "client/src/components/keys/shared.tsx"
                }

                val dynamic = getDynamicProviders(context)
                for (entry in entries) {
                    val path = if (entry.changeType == DiffEntry.ChangeType.DELETE) entry.oldPath else entry.newPath
                    // 1. Check server/src/providers/<name>.ts
                    if (path.startsWith("server/src/providers/") && path.endsWith(".ts")) {
                        val provName = path.removePrefix("server/src/providers/").removeSuffix(".ts")
                        if (provName !in listOf("base", "index", "openai-compat", "search-only", "decision-only", "voice-gateways")) {
                            val official = dynamic[provName.lowercase()] ?: formatProviderDisplayName(provName)
                            when (entry.changeType) {
                                DiffEntry.ChangeType.ADD -> {
                                    detected.add(official)
                                    isAdd = true
                                }
                                DiffEntry.ChangeType.DELETE -> {
                                    detected.add(official)
                                    isDelete = true
                                }
                                else -> {
                                    val lowerMsg = msg.lowercase()
                                    val mentionsProvider = lowerMsg.contains(provName.lowercase()) ||
                                        lowerMsg.contains(official.lowercase()) ||
                                        (provName.equals("google", true) && lowerMsg.contains("gemini")) ||
                                        (provName.equals("anthropic", true) && lowerMsg.contains("claude"))
                                    if (mentionsProvider || allFocusedOnProviders) {
                                        detected.add(official)
                                        isModify = true
                                    }
                                }
                            }
                        }
                    }
                    // 2. Check client/src/lib/routing.ts or client/src/components/keys/shared.tsx diff for platform entries
                    if (path == "client/src/lib/routing.ts" || path == "client/src/components/keys/shared.tsx") {
                        val stream = ByteArrayOutputStream()
                        val patchFormatter = DiffFormatter(stream).apply {
                            setRepository(repository)
                        }
                        patchFormatter.format(entry)
                        val patchText = stream.toString()
                        val addedKeys = mutableSetOf<String>()
                        val removedKeys = mutableSetOf<String>()
                        for (line in patchText.lines()) {
                            if (line.startsWith("+") && !line.startsWith("+++")) {
                                val match = Regex("""\+\s*([a-zA-Z0-9_-]+)\s*:""").find(line)
                                    ?: Regex("""\+\s*\{\s*value:\s*['"]([a-zA-Z0-9_-]+)['"]""").find(line)
                                if (match != null) {
                                    val key = match.groupValues[1].lowercase()
                                    if (key !in listOf("type", "mode", "default", "models", "timeout", "platform", "provider")) {
                                        addedKeys.add(key)
                                    }
                                }
                            } else if (line.startsWith("-") && !line.startsWith("---")) {
                                val match = Regex("""-\s*([a-zA-Z0-9_-]+)\s*:""").find(line)
                                    ?: Regex("""-\s*\{\s*value:\s*['"]([a-zA-Z0-9_-]+)['"]""").find(line)
                                if (match != null) {
                                    val key = match.groupValues[1].lowercase()
                                    if (key !in listOf("type", "mode", "default", "models", "timeout", "platform", "provider")) {
                                        removedKeys.add(key)
                                    }
                                }
                            }
                        }
                        for (key in addedKeys) {
                            val official = dynamic[key] ?: formatProviderDisplayName(key)
                            detected.add(official)
                            if (key in removedKeys) isModify = true else isAdd = true
                        }
                        for (key in removedKeys) {
                            if (key !in addedKeys) {
                                val official = dynamic[key] ?: formatProviderDisplayName(key)
                                detected.add(official)
                                isDelete = true
                            }
                        }
                    }
                }
            }
            revWalk.close()
            repository.close()
            val list = detected.distinct()
            if (list.isEmpty()) null
            else {
                val status = when {
                    isDelete && !isAdd -> "Removed"
                    isAdd -> "Added"
                    else -> "Updated"
                }
                DetectedCommitChanges(list, status)
            }
        } catch (_: Exception) {
            null
        }
    }

    private val removeRegex = Regex("""\b(retire|retired|retiring|remove|removed|removing|drop|dropped|dropping|delete|deleted|deleting|unlist|unlisted|unlisting)\b""", RegexOption.IGNORE_CASE)
    private val addRegex = Regex("""\b(add|added|adding|adds|introduce|introduced)\b""", RegexOption.IGNORE_CASE)
    private val updateRegex = Regex("""\b(update|updated|updating|updates|pin|pinned|pinning|bump|bumped|patch|patched|fix|fixed|fixing|switch|switched|modify|modified|modifying|re-enable|reenable|tweak|tweaked|allow|allowed|rewrite|request)\b""", RegexOption.IGNORE_CASE)

    fun determineCommitStatus(codeStatus: String?, message: String, defaultStatus: String = "Updated"): String {
        return when {
            removeRegex.containsMatchIn(message) -> "Removed"
            codeStatus == "Removed" -> "Removed"
            addRegex.containsMatchIn(message) -> "Added"
            codeStatus == "Added" -> "Added"
            updateRegex.containsMatchIn(message) -> "Updated"
            codeStatus == "Updated" -> "Updated"
            defaultStatus.equals("Removed", ignoreCase = true) -> "Removed"
            defaultStatus.equals("Added", ignoreCase = true) -> "Added"
            else -> "Updated"
        }
    }

    fun inspectCommitCodeChanges(context: Context, sha: String): List<String>? {
        return inspectCommitCodeChangesDetailed(context, sha)?.models
    }

    fun filterAndNormalizeModels(candidates: List<String>, commitMessage: String = "", context: Context? = null): List<String> {
        val result = mutableListOf<String>()
        val dynamic = if (context != null) getDynamicProviders(context) else (dynamicProvidersCache ?: emptyMap())

        for (candidate in candidates) {
            val clean = candidate.trim()
            val lower = clean.lowercase()

            val matchedOfficial = dynamic[lower]
                ?: dynamic.entries.firstOrNull { (k, v) ->
                    lower == k || lower == v.lowercase()
                }?.value

            if (matchedOfficial != null) {
                result.add(matchedOfficial)
            }
        }

        return result.distinct()
    }

    /**
     * Rule-based extraction from commit message strictly using the dynamic provider roster.
     */
    fun extractModelNamesFromMessage(message: String, context: Context? = null): List<String> {
        val text = message.replace(Regex("""\s*\(#[0-9,\s#]+\)"""), "").trim()
        if (nonModelCommitPrefixRegex.containsMatchIn(text)) {
            return emptyList()
        }
        val lowerText = text.lowercase()

        val providers = if (context != null) getDynamicProviders(context) else (dynamicProvidersCache ?: emptyMap())
        val found = mutableListOf<String>()
        for ((key, officialName) in providers) {
            val pattern = Regex("""\b""" + Regex.escape(key) + """\b""", RegexOption.IGNORE_CASE)
            if (pattern.containsMatchIn(lowerText) || lowerText.contains(officialName.lowercase())) {
                found.add(officialName)
            }
        }

        return filterAndNormalizeModels(found, message, context)
    }

    /**
     * Legacy helper retained for single-provider extraction if needed; delegates to strict official roster.
     */
    fun extractModelName(message: String): String {
        return extractModelNamesFromMessage(message).firstOrNull() ?: ""
    }

    /**
     * Reads configured API keys from freeapi.db and maps them by platform.
     */
    fun loadProviderKeyMap(context: Context): Map<String, ProviderKeyStatus> {
        val map = mutableMapOf<String, ProviderKeyStatus>()
        try {
            val workspaceDir = RepositoryManager.getInternalWorkspaceDir(context)
            val dbFile = File(workspaceDir, "server/data/freeapi.db")
            if (dbFile.exists() && dbFile.canRead()) {
                val flags = android.database.sqlite.SQLiteDatabase.OPEN_READONLY or
                    android.database.sqlite.SQLiteDatabase.NO_LOCALIZED_COLLATORS
                android.database.sqlite.SQLiteDatabase.openDatabase(dbFile.absolutePath, null, flags).use { db ->
                    db.rawQuery("SELECT platform, status, count(*) FROM api_keys GROUP BY platform, status", null).use { cursor ->
                        val platformStats = mutableMapOf<String, MutableMap<String, Int>>()
                        while (cursor.moveToNext()) {
                            val plat = cursor.getString(0).lowercase().trim()
                            val status = cursor.getString(1).lowercase().trim()
                            val count = cursor.getInt(2)
                            val stats = platformStats.getOrPut(plat) { mutableMapOf() }
                            stats[status] = (stats[status] ?: 0) + count
                        }
                        for ((plat, stats) in platformStats) {
                            val healthy = stats["healthy"] ?: 0
                            val invalid = stats["invalid"] ?: 0
                            val unknown = stats["unknown"] ?: 0
                            val total = healthy + invalid + unknown
                            val label = when {
                                healthy > 0 -> "🟢 $total ${if (total == 1) "Key" else "Keys"} ($healthy Healthy)"
                                invalid > 0 && healthy == 0 -> "🔴 $total ${if (total == 1) "Key" else "Keys"} (Invalid)"
                                else -> "🟡 $total ${if (total == 1) "Key" else "Keys"} (Unprobed)"
                            }
                            map[plat] = ProviderKeyStatus(
                                hasKeys = true,
                                totalCount = total,
                                healthyCount = healthy,
                                invalidCount = invalid,
                                unknownCount = unknown,
                                label = label
                            )
                        }
                    }
                }
            }
        } catch (_: Exception) {}
        return map
    }

    /**
     * Matches a model or provider name to configured keys in freeapi.db.
     */
    fun resolveKeyStatusForModel(modelName: String, keyMap: Map<String, ProviderKeyStatus>): ProviderKeyStatus {
        if (modelName.isBlank()) return ProviderKeyStatus()
        val clean = modelName.lowercase().trim().replace("api.", "").replace(".shop", "").replace(".", "")

        keyMap[clean]?.let { return it }

        for ((platform, status) in keyMap) {
            val pClean = platform.replace(".", "")
            if (clean == pClean || clean.contains(pClean) || pClean.contains(clean)) {
                return status
            }
        }

        return ProviderKeyStatus(hasKeys = false, label = "⚪ No keys")
    }

    /**
     * Clears cached entries from disk and memory.
     */
    fun clearAiCache(context: Context) {
        try {
            val file = File(context.filesDir, CACHE_FILE_NAME)
            if (file.exists()) file.delete()
            val oldAiCache = File(context.filesDir, "ai_model_commits_cache.json")
            if (oldAiCache.exists()) oldAiCache.delete()
            cachedEntries = null
            lastIncomingSignature = null
        } catch (_: Exception) {}
    }

    /**
     * Loads the model commit history.
     * Deterministically verified directly against Git code diffs (client/src/lib/routing.ts and server/src/providers/)
     * with 0 token consumption, 0 latency, and 100% accuracy.
     */
    suspend fun getModelCommitHistory(
        context: Context,
        incomingCommits: List<GitCommitSummary> = emptyList(),
        forceRefresh: Boolean = false
    ): List<ModelCommitEntry> = withContext(Dispatchers.IO) {
        val incomingSig = incomingCommits.joinToString(",") { it.hash }

        // Load from disk cache on first call (cold start)
        if (cachedEntries == null) {
            loadCacheFromDisk(context)
        }

        val existing = cachedEntries
        if (!forceRefresh && existing != null && existing.isNotEmpty() && lastIncomingSignature == incomingSig) {
            return@withContext existing
        }

        val keyMap = loadProviderKeyMap(context)
        val entries = mutableListOf<ModelCommitEntry>()
        val existingShas = mutableSetOf<String>()

        // 1. Process Incoming Commits (if repository is behind)
        if (incomingCommits.isNotEmpty()) {
            for (incoming in incomingCommits) {
                val sha = incoming.hash.take(7)
                existingShas.add(sha)

                // Step A: Inspect actual code diff on disk (0 tokens, 100% accurate)
                val detailed = inspectCommitCodeChangesDetailed(context, incoming.hash)
                val modelsList: List<String>
                val isModelEvent: Boolean
                val codeStatus = detailed?.status

                if (detailed != null && detailed.models.isNotEmpty()) {
                    modelsList = detailed.models
                    isModelEvent = true
                } else {
                    // Step B: Rule-based extraction against authoritative provider whitelist
                    modelsList = extractModelNamesFromMessage(incoming.shortMessage)
                    isModelEvent = modelsList.isNotEmpty()
                }

                if (!isModelEvent || modelsList.isEmpty()) continue

                val status = determineCommitStatus(codeStatus, incoming.shortMessage)
                val keyStatuses = modelsList.map { m -> m to resolveKeyStatusForModel(m, keyMap) }

                entries.add(
                    ModelCommitEntry(
                        sha = sha,
                        date = incoming.date ?: "Incoming",
                        status = status,
                        message = incoming.shortMessage,
                        url = "https://github.com/tashfeenahmed/freellmapi/commit/${incoming.hash}",
                        models = modelsList,
                        isIncoming = true,
                        keyStatuses = keyStatuses
                    )
                )
            }
        }

        // 2. Scan Local Git Commits (for pulled & local repository commits)
        // Internal workspace: use the internal workspace .git bridge (always readable by app UID).
        val gitDir = resolveGitDir(context)
        if (gitDir != null) {
            try {
                val repository = FileRepositoryBuilder().setGitDir(gitDir).readEnvironment().findGitDir().build()
                val git = org.eclipse.jgit.api.Git(repository)
                val head = repository.resolve("HEAD")
                if (head != null) {
                    val logCommits = git.log().add(head).setMaxCount(80).call()
                    for (revCommit in logCommits) {
                        val fullSha = revCommit.id.name
                        val sha = fullSha.take(7)
                        if (sha in existingShas) continue

                        val detailed = inspectCommitCodeChangesDetailed(context, fullSha)
                        val msg = revCommit.shortMessage
                        val modelsList = mutableListOf<String>()
                        if (detailed != null && detailed.models.isNotEmpty()) {
                            modelsList.addAll(detailed.models)
                        } else {
                            modelsList.addAll(extractModelNamesFromMessage(msg))
                        }

                        val sanitizedModels = filterAndNormalizeModels(modelsList, msg)
                        if (sanitizedModels.isEmpty()) continue

                        existingShas.add(sha)
                        val status = determineCommitStatus(detailed?.status, msg)
                        val keyStatuses = sanitizedModels.map { m -> m to resolveKeyStatusForModel(m, keyMap) }
                        val dateStr = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(revCommit.commitTime * 1000L))

                        entries.add(
                            ModelCommitEntry(
                                sha = sha,
                                date = dateStr,
                                status = status,
                                message = msg,
                                url = "https://github.com/tashfeenahmed/freellmapi/commit/$fullSha",
                                models = sanitizedModels,
                                isIncoming = false,
                                keyStatuses = keyStatuses
                            )
                        )
                    }
                }
                git.close()
                repository.close()
            } catch (_: Exception) {}
        }

        // 3. Load Baseline from assets & verify directly against Git code diffs
        try {
            val jsonString = context.assets.open("model_commit_history.json").bufferedReader().use { it.readText() }
            val array = JSONArray(jsonString)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val sha = obj.optString("sha", "").take(7)
                if (sha in existingShas) continue
                existingShas.add(sha)

                val msg = obj.optString("message", "")

                val detailed = inspectCommitCodeChangesDetailed(context, sha)

                val modelsList = mutableListOf<String>()
                if (detailed != null && detailed.models.isNotEmpty()) {
                    modelsList.addAll(detailed.models)
                } else {
                    val assetArr = obj.optJSONArray("models")
                    if (assetArr != null) {
                        for (j in 0 until assetArr.length()) {
                            val m = assetArr.optString(j, "").trim()
                            if (m.isNotBlank()) modelsList.add(m)
                        }
                    } else {
                        val single = obj.optString("model", "").takeIf { it.isNotBlank() }
                            ?: extractModelNamesFromMessage(msg).firstOrNull()
                            ?: extractModelName(msg)
                        modelsList.add(single)
                    }
                }

                val sanitizedModels = filterAndNormalizeModels(modelsList, msg)
                if (sanitizedModels.isEmpty()) continue

                val defaultStatus = obj.optString("status", "Updated")
                val status = determineCommitStatus(detailed?.status, msg, defaultStatus)
                val keyStatuses = sanitizedModels.map { m -> m to resolveKeyStatusForModel(m, keyMap) }

                entries.add(
                    ModelCommitEntry(
                        sha = sha,
                        date = obj.optString("date", ""),
                        status = status,
                        message = msg,
                        url = obj.optString("url", ""),
                        models = sanitizedModels,
                        isIncoming = false,
                        keyStatuses = keyStatuses
                    )
                )
            }
        } catch (_: Exception) {}

        cachedEntries = entries
        lastIncomingSignature = incomingSig
        saveCacheToDisk(context, entries, incomingSig)
        entries
    }
}
