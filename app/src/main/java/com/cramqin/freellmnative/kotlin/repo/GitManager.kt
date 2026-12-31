package com.cramqin.freellmnative.repo

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.api.MergeCommand
import org.eclipse.jgit.lib.ProgressMonitor
import org.eclipse.jgit.lib.NullProgressMonitor
import org.eclipse.jgit.lib.Repository
import org.eclipse.jgit.storage.file.FileRepositoryBuilder
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Result of a Git pull or status check.
 */
data class GitOperationResult(
    val success: Boolean,
    val currentCommit: String? = null,
    val branch: String? = null,
    val message: String
)

/**
 * Summary of a Git commit for display in changelog.
 */
data class GitCommitSummary(
    val hash: String,
    val shortMessage: String,
    val author: String? = null,
    val date: String? = null
)

/**
 * Result of checking remote repository for available updates.
 */
data class GitUpdateCheckResult(
    val hasUpdate: Boolean,
    val localCommit: String? = null,
    val remoteCommit: String? = null,
    val branch: String? = null,
    val message: String = "",
    val remoteUrl: String? = null,
    val compareUrl: String? = null,
    val commits: List<GitCommitSummary> = emptyList()
)

/**
 * Embedded pure-Java Git operations using JGit.
 * Runs completely standalone without external git binaries or Termux.
 */
object GitManager {

    /**
     * Internal workspace git directory: the app-private `.git` that [RepositoryManager]
     * bridges from the external repo via SAF. Persistent (shared with
     * ModelCommitHistoryManager), so it must never be deleted by an operation.
     */
    private fun internalGitDir(context: android.content.Context): File? =
        RepositoryManager.getInternalGitDir(context)?.takeIf { testGitReadable(it) }

    /**
     * Checks Git repository status (current branch, HEAD commit hash).
     */
    suspend fun getRepoStatus(
        repoDir: File,
        context: android.content.Context? = null
    ): GitOperationResult = withContext(Dispatchers.IO) {
        var gitDir = File(repoDir, ".git")
        if (!testGitReadable(gitDir) && context != null) {
            internalGitDir(context)?.let { gitDir = it }
        }
        if (!testGitReadable(gitDir)) {
            return@withContext GitOperationResult(
                success = false,
                message = "Not a git repository (or inaccessible under scoped storage)."
            )
        }

        try {
            val repository: Repository = FileRepositoryBuilder()
                .setGitDir(gitDir)
                .readEnvironment()
                .findGitDir()
                .build()

            val git = Git(repository)
            val branch = repository.branch
            val commitId = resolveHeadCommit(repository, branch)

            git.close()
            repository.close()

            GitOperationResult(
                success = true,
                currentCommit = commitId,
                branch = branch,
                message = "Branch: $branch @ $commitId"
            )
        } catch (e: Exception) {
            GitOperationResult(
                success = false,
                message = "Failed to inspect Git status: ${e.message}"
            )
        }
    }

    /**
     * Executes `git pull --ff-only` on the selected repository.
     *
     * Under Android scoped storage, raw [File] access to external storage may be blocked.
     * If direct JGit access fails, falls back to running `git pull --ff-only` via `su`
     * directly on the external storage directory.
     */
    suspend fun pullFastForwardOnly(
        repoDir: File,
        context: android.content.Context? = null,
        onProgress: ((String) -> Unit)? = null
    ): GitOperationResult = withContext(Dispatchers.IO) {
        val gitDir = File(repoDir, ".git")
        if (!gitDir.exists()) {
            return@withContext GitOperationResult(
                success = false,
                message = "Not a git repository."
            )
        }

        // Try direct JGit access first
        if (testGitReadable(gitDir)) {
            return@withContext pullViaJGit(gitDir, onProgress)
        }

        val hasSu = com.cramqin.freellmnative.runtime.NodeRuntime.findSuBinary() != null

        // Pull on the internal workspace .git (SAF-bridged), then write back.
        if (context != null && !hasSu) {
            internalGitDir(context)?.let { internalGit ->
                onProgress?.invoke("Pulling via JGit on the workspace…")
                val res = pullViaJGit(internalGit, onProgress)
                if (res.success) RepositoryManager.writeGitBackToExternal(context, onProgress)
                return@withContext res
            }
        }

        // Fall back to root-assisted .git copy + JGit pull
        if (context != null && hasSu) {
            onProgress?.invoke("Direct git access blocked by scoped storage, using root copy…")
            return@withContext pullViaRootCopy(repoDir, context, onProgress)
        }

        // Last resort: try direct JGit anyway (will likely fail with EACCES)
        return@withContext pullViaJGit(gitDir, onProgress)
    }

    /**
     * True when [indexFile] parses as a DirCache that JGit can actually read.
     * A git index whose extension ids or section sizes fall outside the known set
     * (corruption, or a mid-write copy of a live index) makes every JGit reset
     * fail with "DIRC extension ... not supported". Cheap pre-check so the pull
     * path can drop the file before JGit trips on it.
     */
    private fun indexIsUsable(indexFile: File): Boolean {
        if (!indexFile.exists() || indexFile.length() < 12L) return true // no index: JGit starts empty
        return try {
            java.io.RandomAccessFile(indexFile, "r").use { raf ->
                raf.seek(0)
                val magic = ByteArray(4)
                raf.readFully(magic)
                if (!magic.contentEquals("DIRC".toByteArray())) return false
                val version = raf.readInt()
                val count = raf.readInt()
                if (version < 2 || version > 4 || count < 0) return false
                // v2 entries are fixed 62 bytes; v3 uses a variable-length format
                // that JGit 6.10 still parses, so only pre-validate v2 exactly.
                if (version == 2) {
                    val entryBytes = 62L
                    raf.seek(12L + entryBytes * count)
                    val known = setOf(
                        "TREE".toByteArray(), "UNTR".toByteArray(), "REUC".toByteArray(),
                        "FSAM".toByteArray(), "SPLT".toByteArray(), "CELT".toByteArray(),
                        "BIDX".toByteArray(), "FNV1".toByteArray(), "FNV2".toByteArray()
                    )
                    val ext = ByteArray(4)
                    while (true) {
                        val pos = raf.channel.position()
                        if (pos + 8L > raf.length()) break
                        raf.readFully(ext, 0, 4)
                        val extLen = raf.readInt().toLong()
                        if (extLen < 0 || pos + 8L + extLen > raf.length()) return false
                        if (!known.any { it.contentEquals(ext) }) return false
                        raf.skipBytes(extLen.toInt())
                    }
                }
                // v3/v4: trust JGit's own reader (it supports them); only the
                // extension-id problem was observed in the wild.
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Runs git pull --ff-only via JGit on an already-accessible [gitDir].
     *
     * If the index file contains extensions JGit does not understand (written
     * by a newer system git), the index is deleted and JGit rewrites it from
     * the tree, which fixes the "DIRC extension not supported" class of errors.
     */
    private suspend fun pullViaJGit(
        gitDir: File,
        onProgress: ((String) -> Unit)? = null
    ): GitOperationResult = withContext(Dispatchers.IO) {
        try {
            onProgress?.invoke("Opening Git repository...")
            val repository: Repository = FileRepositoryBuilder()
                .setGitDir(gitDir)
                .readEnvironment()
                .findGitDir()
                .build()

            val git = Git(repository)

            // Drop an index JGit cannot parse (unknown extension ids, e.g. a
            // corrupted copy of a live index) so reset/merge don't fail on it.
            val indexFile = File(gitDir, "index")
            if (indexFile.exists() && !indexIsUsable(indexFile)) {
                onProgress?.invoke("Dropping unreadable git index; JGit will rebuild it…")
                indexFile.delete()
            }

            // Discard local working-tree modifications (the app's sync-time patches:
            // package.json overrides, fallback-loop, anthropic tracing) so the
            // fast-forward merge applies onto a clean tree. JGit's ff-merge otherwise
            // aborts with a checkout conflict on the modified files. The post-pull
            // re-sync (syncToInternalWorkspace) re-applies the patches on the fresh tree.
            onProgress?.invoke("Cleaning local modifications before pull…")
            git.reset()
                .setMode(org.eclipse.jgit.api.ResetCommand.ResetType.HARD)
                .call()

            onProgress?.invoke("Executing git pull --ff-only...")

            val pullResult = git.pull()
                .setFastForward(MergeCommand.FastForwardMode.FF_ONLY)
                .call()

            val mergeResult = pullResult.mergeResult
            val isSuccess = pullResult.isSuccessful
            val status = mergeResult?.mergeStatus?.name ?: if (isSuccess) "UP_TO_DATE" else "FAILED"

            val commitId = repository.resolve("HEAD")?.name?.take(7) ?: "unknown"
            val branch = repository.branch

            git.close()
            repository.close()

            onProgress?.invoke("Pull status: $status (commit $commitId)")
            GitOperationResult(
                success = isSuccess,
                currentCommit = commitId,
                branch = branch,
                message = "Pull completed with status: $status"
            )
        } catch (e: Exception) {
            onProgress?.invoke("Git error: ${e.message}")
            GitOperationResult(
                success = false,
                message = "Git pull failed: ${e.message}"
            )
        }
    }

    /**
     * Runs `git fetch` via JGit on an already-accessible [gitDir].
     * Returns the remote commit hash and branch name.
     */
    private suspend fun fetchViaJGit(
        gitDir: File,
        onProgress: ((String) -> Unit)? = null
    ): GitOperationResult = withContext(Dispatchers.IO) {
        try {
            onProgress?.invoke("Fetching remote refs...")
            val repository: Repository = FileRepositoryBuilder()
                .setGitDir(gitDir)
                .readEnvironment()
                .findGitDir()
                .build()

            val git = Git(repository)
            val branch = repository.branch ?: "main"
            val fetchResult = git.fetch().setRemote("origin").call()

            val remoteRef = repository.findRef("refs/remotes/origin/$branch")
                ?: repository.findRef("refs/remotes/origin/main")
                ?: repository.findRef("refs/remotes/origin/master")
                ?: repository.findRef("refs/remotes/origin/HEAD")

            val remoteCommit = remoteRef?.objectId?.name?.take(7) ?: "unknown"

            git.close()
            repository.close()

            onProgress?.invoke("Fetch complete: remote commit $remoteCommit on $branch")
            GitOperationResult(
                success = true,
                currentCommit = remoteCommit,
                branch = branch,
                message = "Fetch completed: $remoteCommit"
            )
        } catch (e: Exception) {
            onProgress?.invoke("Git fetch error: ${e.message}")
            GitOperationResult(
                success = false,
                message = "Git fetch failed: ${e.message}"
            )
        }
    }

    /**
     * Runs `git pull --ff-only` via JGit on a root-copied `.git` directory,
     * then copies the updated `.git` back to external storage and resets
     * the working tree via `su` to avoid checkout conflicts.
     * This avoids the missing git-remote-https helper in the harness git binary.
     */
    private suspend fun pullViaRootCopy(
        repoDir: File,
        context: android.content.Context,
        onProgress: ((String) -> Unit)? = null
    ): GitOperationResult = withContext(Dispatchers.IO) {
        var tempGitCopy: File? = null
        try {
            val su = com.cramqin.freellmnative.runtime.NodeRuntime.findSuBinary()
            if (su == null) {
                return@withContext GitOperationResult(
                    success = false,
                    message = "Root binary not found for git pull fallback."
                )
            }
            val gitBin = "/data/local/tmp/androidharness/com.androidharness.app/linux/bin/git"
            val libPath = "/data/local/tmp/androidharness/com.androidharness.app/linux/lib"
            val safeDirConfig = "-c safe.directory='${repoDir.absolutePath}'"

            // 1. Copy .git to app-private storage via root
            val rootCopy = tryCopyGitViaRoot(repoDir, context)
            if (rootCopy == null || !testGitReadable(rootCopy)) {
                rootCopy?.deleteRecursively()
                return@withContext GitOperationResult(
                    success = false,
                    message = "Failed to copy .git via root for pull fallback."
                )
            }
            tempGitCopy = rootCopy
            onProgress?.invoke("Copied .git to app storage, fetching via JGit...")

            // 2. Use JGit to fetch (handles HTTPS natively)
            val fetchResult = fetchViaJGit(tempGitCopy, onProgress)
            if (!fetchResult.success) {
                return@withContext fetchResult
            }

            // 3. Copy the updated .git back to external storage
            copyGitBackToExternal(repoDir, tempGitCopy, context)

            // 4. Use external git to reset --hard to the fetched remote commit
            val remoteCommit = fetchResult.currentCommit ?: "origin/main"
            onProgress?.invoke("Resetting working tree to $remoteCommit...")
            val resetScript = "LD_LIBRARY_PATH=$libPath $gitBin $safeDirConfig -C '${repoDir.absolutePath}' reset --hard $remoteCommit"
            val resetCmd = com.cramqin.freellmnative.runtime.NodeRuntime.buildSuCommand(resetScript)
            val resetP = ProcessBuilder(resetCmd).redirectErrorStream(true).start()
            val resetOutput = resetP.inputStream.bufferedReader().readText()
            val resetExit = resetP.waitFor()

            if (resetExit != 0) {
                return@withContext GitOperationResult(
                    success = false,
                    message = "Working tree reset failed: $resetOutput"
                )
            }

            // 5. Get the new HEAD commit
            val newHead = getHeadCommit(repoDir) ?: remoteCommit

            return@withContext GitOperationResult(
                success = true,
                currentCommit = newHead,
                branch = fetchResult.branch,
                message = "Pull completed via JGit fetch + root reset ($newHead)"
            )
        } catch (e: Exception) {
            onProgress?.invoke("Git error via root copy: ${e.message}")
            GitOperationResult(
                success = false,
                message = "Git pull failed via root copy: ${e.message}"
            )
        } finally {
            tempGitCopy?.deleteRecursively()
        }
    }

    /**
     * Checks if a newer commit is available on the remote repository.
     *
     * Under Android scoped storage, raw [File] access to external storage may be
     * blocked, so we fall back to a root-assisted copy of the `.git` directory
     * into app-private storage before running JGit.
     */
    suspend fun checkForUpdates(repoDir: File, context: android.content.Context? = null): GitUpdateCheckResult = withContext(Dispatchers.IO) {
        var gitDir = File(repoDir, ".git")
        var tempGitCopy: File? = null

        // Under scoped storage, File.canRead() may return true even though the
        // app sandbox blocks the actual open(). Try a real read test first.
        var directReadable = testGitReadable(gitDir)

        if (!directReadable && context != null) {
            if (com.cramqin.freellmnative.runtime.NodeRuntime.findSuBinary() != null) {
                val rootCopy = tryCopyGitViaRoot(repoDir, context)
                if (rootCopy != null && testGitReadable(rootCopy)) {
                    gitDir = rootCopy
                    tempGitCopy = rootCopy
                    directReadable = true
                }
            } else {
                // JGit on the internal workspace .git (SAF-bridged).
                internalGitDir(context)?.let { gitDir = it; directReadable = true }
            }
        }

        if (!directReadable) {
            return@withContext GitUpdateCheckResult(
                hasUpdate = false,
                localCommit = "unknown",
                message = "Not a git repository (or inaccessible under scoped storage)."
            )
        }

        try {
            val repository: Repository = FileRepositoryBuilder()
                .setGitDir(gitDir)
                .readEnvironment()
                .findGitDir()
                .build()

            val git = Git(repository)
            val branch = repository.branch ?: "main"
            val localObjectId = resolveHeadObjectId(repository, branch)
            val localCommit = localObjectId?.name?.take(7) ?: "unknown"

            val remoteConfig = repository.config.getString("remote", "origin", "url") ?: ""
            val webUrl = when {
                remoteConfig.startsWith("git@github.com:") ->
                    "https://github.com/" + remoteConfig.removePrefix("git@github.com:").removeSuffix(".git")
                remoteConfig.startsWith("https://") ->
                    remoteConfig.removeSuffix(".git")
                remoteConfig.startsWith("http://") ->
                    remoteConfig.removeSuffix(".git")
                else -> null
            }

            var remoteCommit: String? = null
            val commitList = mutableListOf<GitCommitSummary>()

            try {
                git.fetch().setRemote("origin").call()
                val remoteRef = repository.findRef("refs/remotes/origin/$branch")
                    ?: repository.findRef("refs/remotes/origin/main")
                    ?: repository.findRef("refs/remotes/origin/master")
                    ?: repository.findRef("refs/remotes/origin/HEAD")

                val remoteObjectId = remoteRef?.objectId
                if (remoteObjectId != null) {
                    remoteCommit = remoteObjectId.name.take(7)
                    if (localObjectId != null && localObjectId != remoteObjectId) {
                        try {
                            val log = git.log().addRange(localObjectId, remoteObjectId).call()
                            val dateFormat = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
                            for (rev in log) {
                                val dateStr = try {
                                    dateFormat.format(Date(rev.commitTime.toLong() * 1000))
                                } catch (e: Exception) {
                                    null
                                }
                                commitList.add(
                                    GitCommitSummary(
                                        hash = rev.id.name.take(7),
                                        shortMessage = rev.shortMessage ?: "",
                                        author = rev.authorIdent?.name,
                                        date = dateStr
                                    )
                                )
                            }
                        } catch (e: Exception) {
                            // If addRange fails
                        }
                    }
                }
            } catch (e: Exception) {
                try {
                    val remoteRefs = git.lsRemote().setRemote("origin").call()
                    val targetRef = remoteRefs.firstOrNull { it.name == "refs/heads/$branch" }
                        ?: remoteRefs.firstOrNull { it.name == "refs/heads/main" }
                        ?: remoteRefs.firstOrNull { it.name == "refs/heads/master" }
                        ?: remoteRefs.firstOrNull { it.name == "HEAD" }
                    remoteCommit = targetRef?.objectId?.name?.take(7)
                } catch (e2: Exception) {
                    // Fallback failed
                }
            }

            git.close()
            repository.close()

            // Clean up temp git copy
            tempGitCopy?.deleteRecursively()

            val hasUpdate = remoteCommit != null && remoteCommit != localCommit
            val compareUrl = if (webUrl != null && hasUpdate && remoteCommit != null) {
                "$webUrl/compare/$localCommit...$remoteCommit"
            } else webUrl

            tempGitCopy?.deleteRecursively()

            GitUpdateCheckResult(
                hasUpdate = hasUpdate,
                localCommit = localCommit,
                remoteCommit = remoteCommit,
                branch = branch,
                message = if (hasUpdate) "Update available ($localCommit → $remoteCommit)" else "Up to date ($localCommit)",
                remoteUrl = webUrl,
                compareUrl = compareUrl,
                commits = commitList
            )
        } catch (e: Exception) {
            tempGitCopy?.deleteRecursively()
            GitUpdateCheckResult(
                hasUpdate = false,
                localCommit = "unknown",
                message = "Check failed: ${e.message}"
            )
        }
    }

    /**
     * Resets repository back by [count] commits (e.g. HEAD~count) for testing updates.
     *
     * Under Android scoped storage, raw [File] access to external storage may be blocked.
     * If direct JGit access fails, falls back to root-assisted copy of `.git` into app-private storage.
     */
    suspend fun rollbackCommits(repoDir: File, count: Int, context: android.content.Context? = null): GitOperationResult = withContext(Dispatchers.IO) {
        var gitDir = File(repoDir, ".git")
        var tempGitCopy: File? = null

        if (!testGitReadable(gitDir) && context != null) {
            if (com.cramqin.freellmnative.runtime.NodeRuntime.findSuBinary() != null) {
                val rootCopy = tryCopyGitViaRoot(repoDir, context)
                if (rootCopy != null && testGitReadable(rootCopy)) {
                    gitDir = rootCopy
                    tempGitCopy = rootCopy
                } else {
                    rootCopy?.deleteRecursively()
                }
            } else {
                // Reset the internal workspace .git (SAF-bridged).
                internalGitDir(context)?.let { gitDir = it }
            }
        }

        if (!testGitReadable(gitDir)) {
            return@withContext GitOperationResult(
                success = false,
                message = "Not a git repository (or inaccessible under scoped storage)."
            )
        }

        try {
            val repository: Repository = FileRepositoryBuilder()
                .setGitDir(gitDir)
                .readEnvironment()
                .findGitDir()
                .build()

            val git = Git(repository)
            val head = repository.resolve("HEAD")
            if (head == null) {
                git.close()
                repository.close()
                return@withContext GitOperationResult(success = false, message = "HEAD reference not found.")
            }

            val revWalk = org.eclipse.jgit.revwalk.RevWalk(repository)
            val headCommit = revWalk.parseCommit(head)
            var targetCommit = headCommit
            for (i in 0 until count) {
                if (targetCommit.parentCount > 0) {
                    targetCommit = revWalk.parseCommit(targetCommit.getParent(0))
                } else {
                    break
                }
            }

            git.reset()
                .setMode(org.eclipse.jgit.api.ResetCommand.ResetType.HARD)
                .setRef(targetCommit.name)
                .call()

            val newCommitId = targetCommit.name.take(7)
            val branch = repository.branch

            git.close()
            repository.close()

            // Copy the rolled-back .git back to external storage so future operations see it
            if (context != null) {
                if (tempGitCopy != null) {
                    copyGitBackToExternal(repoDir, tempGitCopy, context)
                } else {
                    RepositoryManager.writeGitBackToExternal(context)
                }
            }

            GitOperationResult(
                success = true,
                currentCommit = newCommitId,
                branch = branch,
                message = "Rolled back $count commit(s) to $newCommitId"
            )
        } catch (e: Exception) {
            GitOperationResult(
                success = false,
                message = "Rollback failed: ${e.message}"
            )
        } finally {
            tempGitCopy?.deleteRecursively()
        }
    }

    /**
     * Resolves the current HEAD commit hash (7 characters).
     */
    fun getHeadCommit(repoDir: File, context: android.content.Context? = null): String? {
        var gitDir = File(repoDir, ".git")
        if (!gitDir.exists() && context != null) {
            internalGitDir(context)?.let { gitDir = it }
        }
        if (!gitDir.exists()) return null
        return try {
            val repository: Repository = FileRepositoryBuilder()
                .setGitDir(gitDir)
                .readEnvironment()
                .findGitDir()
                .build()
            val commitId = repository.resolve("HEAD")?.name?.take(7)
            repository.close()
            commitId
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Clones a FreeLLMAPI remote repository into [destDir] via JGit.
     * Used by the "Clone" flow when the user does not yet have a local copy.
     * Runs on the IO dispatcher; returns [GitOperationResult].
     */
    suspend fun cloneRepository(
        remoteUrl: String,
        destDir: File,
        context: android.content.Context? = null,
        onProgress: ((String) -> Unit)? = null
    ): GitOperationResult = withContext(Dispatchers.IO) {
        try {
            if (destDir.exists() && destDir.listFiles()?.isNotEmpty() == true) {
                return@withContext GitOperationResult(
                    success = false,
                    message = "Destination directory is not empty: ${destDir.absolutePath}"
                )
            }
            destDir.mkdirs()

            onProgress?.invoke("Cloning repository: $remoteUrl …")

            // JGit's clone reports progress through its transport: receive-pack
            // messages and object-transfer ticks. Percentage comes from the
            // item-based work units JGit hands us (total becomes known once
            // the transfer begins). Percent updates only when the whole
            // number changes to keep the dialog quiet.
            val cb = onProgress
            val pm: ProgressMonitor? = cb?.let {
                object : ProgressMonitor {
                    private var total = 0
                    private var done = 0
                    private var lastPct = -1
                    override fun start(count: Int) {}
                    override fun beginTask(message: String, totalWork: Int) {
                        total = totalWork
                    }
                    override fun update(work: Int) {
                        done += 1
                        if (total > 0) {
                            val pct = done * 100 / total
                            if (pct != lastPct && pct <= 100) {
                                lastPct = pct
                                cb("Downloading… $pct%")
                            }
                        }
                    }
                    override fun endTask() {}
                    override fun isCancelled(): Boolean = false
                    override fun showDuration(duration: Boolean) {}
                }
            }

            val git = Git.cloneRepository()
                .setURI(remoteUrl)
                .setDirectory(destDir)
                .setBranch("main")
                .apply { pm?.let { setProgressMonitor(it) } }
                .call()

            val commitId = git.repository.resolve("HEAD")?.name?.take(7) ?: "unknown"
            val branch = git.repository.branch

            git.close()

            onProgress?.invoke("Clone complete: $branch @ $commitId")

            GitOperationResult(
                success = true,
                currentCommit = commitId,
                branch = branch,
                message = "Repository cloned: $branch @ $commitId"
            )
        } catch (e: Exception) {
            GitOperationResult(
                success = false,
                message = "Clone failed: ${e.message}"
            )
        }
    }

}
/**
     * Resolves the commit that HEAD currently points at, with fallbacks for the
     * cases where [Repository.resolve] does not peel the symbolic HEAD ref:
     * branch head, then a direct ref lookup. Returns null when nothing resolves.
     */
    private fun resolveHeadObjectId(
        repository: Repository,
        branch: String?
    ): org.eclipse.jgit.lib.ObjectId? {
        repository.resolve("HEAD")?.let { return it }
        branch?.let { b ->
            repository.resolve("refs/heads/$b")?.let { return it }
            repository.findRef("refs/heads/$b")?.objectId?.let { return it }
        }
        return null
    }

    /** Convenience wrapper returning the short (7-char) commit id or "unknown". */
    private fun resolveHeadCommit(
        repository: Repository,
        branch: String?
    ): String {
        return resolveHeadObjectId(repository, branch)?.name?.take(7) ?: "unknown"
    }

    /**
     * Tests whether .git/config inside [gitDir] is actually readable by opening it.
 * (File.canRead() alone is insufficient under Android scoped storage.)
 */
internal fun testGitReadable(gitDir: File): Boolean {
    val configFile = File(gitDir, "config")
    if (!configFile.exists()) return false
    return try {
        java.io.FileInputStream(configFile).use { }
        true
    } catch (_: Exception) {
        false
    }
}

/**
 * Uses su to copy [repoDir]/.git into app-private storage so JGit can read it
 * without scoped-storage restrictions. Returns the temp dir or null on failure.
 */
internal fun tryCopyGitViaRoot(repoDir: File, context: android.content.Context): File? {
    return try {
        val su = com.cramqin.freellmnative.runtime.NodeRuntime.findSuBinary()
        if (su == null) return null
        val tmpDir = File(context.filesDir, "tmp_git_${System.currentTimeMillis()}")
        val script = "cp -r '${repoDir.absolutePath}/.git' '${tmpDir.absolutePath}' && chown -R ${context.applicationInfo.uid}:${context.applicationInfo.uid} '${tmpDir.absolutePath}' && chmod -R 700 '${tmpDir.absolutePath}'"
        val suCmd = com.cramqin.freellmnative.runtime.NodeRuntime.buildSuCommand(script)
        val p = ProcessBuilder(suCmd).redirectErrorStream(true).start()
        val exit = p.waitFor()
        if (exit == 0 && tmpDir.exists()) tmpDir else null
    } catch (_: Exception) {
        null
    }
}

/**
 * Copies a [srcGitDir]/.git directory back to [repoDir]/.git via root, overwriting
 * the external storage copy. Used after rollback/pull operations that ran on the
 * app-private copy.
 */
internal fun copyGitBackToExternal(repoDir: File, srcGitDir: File, context: android.content.Context) {
    try {
        val su = com.cramqin.freellmnative.runtime.NodeRuntime.findSuBinary()
        if (su == null) return
        // srcGitDir IS the .git directory (created by tryCopyGitViaRoot), so copy it directly
        val script = "rm -rf '${repoDir.absolutePath}/.git' && cp -r '${srcGitDir.absolutePath}' '${repoDir.absolutePath}/.git' && chown -R ${context.applicationInfo.uid}:${context.applicationInfo.uid} '${repoDir.absolutePath}/.git' && chmod -R 700 '${repoDir.absolutePath}/.git'"
        val suCmd = com.cramqin.freellmnative.runtime.NodeRuntime.buildSuCommand(script)
        val p = ProcessBuilder(suCmd).redirectErrorStream(true).start()
        p.waitFor()
    } catch (_: Exception) { }
}
