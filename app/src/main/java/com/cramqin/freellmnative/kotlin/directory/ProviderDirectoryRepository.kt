package com.cramqin.freellmnative.directory

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.cramqin.freellmnative.repo.RepositoryManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.UUID

data class DirectoryModel(
    val modelId: String,
    val displayName: String,
    val platform: String,
    val intelligenceRank: Int,
    val speedRank: Int,
    val sizeLabel: String?,
    val contextWindow: Int,
    val isEnabled: Boolean,
    val supportsVision: Boolean,
    val supportsTools: Boolean
)

data class ProviderDirectoryItem(
    val platform: String,
    val name: String,
    val kind: String = "chat", // "chat", "search", "tts", etc.
    val isKeyless: Boolean = false,
    val isConfigured: Boolean = false,
    val totalKeys: Int = 0,
    val healthyKeys: Int = 0,
    val models: List<DirectoryModel> = emptyList()
) {
    val modelCount: Int get() = models.size
    val activeModelCount: Int get() = if (isConfigured || isKeyless) models.count { it.isEnabled } else 0
    val hasActiveModels: Boolean get() = activeModelCount > 0
}

data class DirectoryData(
    val isLoading: Boolean = false,
    val totalProviders: Int = 0,
    val configuredCount: Int = 0,
    val unconfiguredCount: Int = 0,
    val totalCatalogModels: Int = 0,
    val providers: List<ProviderDirectoryItem> = emptyList()
) {
    val configuredProviders: List<ProviderDirectoryItem>
        get() = providers.filter { it.isConfigured }

    val unconfiguredProviders: List<ProviderDirectoryItem>
        get() = providers.filter { !it.isConfigured }
}

object ProviderDirectoryRepository {

    @Volatile
    var cachedDirectoryData: DirectoryData? = null
    var savedTabName: String = "CONFIGURED"
    var savedModelFilterName: String = "ALL"
    var savedSearchQuery: String = ""
    var savedCurrentPage: Int = 1

    data class DynamicPlatformMeta(
        val platform: String,
        val label: String,
        val isKeyless: Boolean = false,
        val isHidden: Boolean = false
    )

    private fun parseDynamicProvidersFromSource(workspaceDir: File): Map<String, DynamicPlatformMeta> {
        val map = mutableMapOf<String, DynamicPlatformMeta>()
        val sharedFile = File(workspaceDir, "client/src/components/keys/shared.tsx")
        if (sharedFile.exists() && sharedFile.canRead()) {
            try {
                val content = sharedFile.readText()
                val regex = Regex("""\{\s*value:\s*['"]([^'"]+)['"],\s*label:\s*['"]([^'"]+)['"]([^}]*)\}""")
                for (match in regex.findAll(content)) {
                    val platform = match.groupValues[1].lowercase().trim()
                    val label = match.groupValues[2].trim()
                    val extra = match.groupValues[3]
                    val isKeyless = extra.contains("keyless:") && extra.contains("true")
                    val isHidden = extra.contains("hidden:") && extra.contains("true")
                    map[platform] = DynamicPlatformMeta(
                        platform = platform,
                        label = label,
                        isKeyless = isKeyless,
                        isHidden = isHidden
                    )
                }
            } catch (_: Exception) {}
        }
        return map
    }

    private fun getOrMintLocalToken(context: Context?): String? {
        return com.cramqin.freellmnative.analytics.AnalyticsRepository.getSessionToken(context)
    }

    suspend fun fetchDirectory(context: Context): DirectoryData = withContext(Dispatchers.IO) {
        val workspaceDir = RepositoryManager.getInternalWorkspaceDir(context)
        val dbFile = File(workspaceDir, "server/data/freeapi.db")
        val dynamicMeta = parseDynamicProvidersFromSource(workspaceDir)

        // 1. Load all models grouped by platform directly from SQLite
        val modelsByPlatform = mutableMapOf<String, MutableList<DirectoryModel>>()
        var totalModelsInDb = 0
        val readOnlyFlags = SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS

        if (dbFile.exists() && dbFile.canRead()) {
            try {
                SQLiteDatabase.openDatabase(dbFile.absolutePath, null, readOnlyFlags).use { db ->
                    db.rawQuery(
                        """
                        SELECT platform, model_id, display_name, intelligence_rank, speed_rank,
                               size_label, context_window, enabled, supports_vision, supports_tools
                        FROM models
                        ORDER BY enabled DESC, intelligence_rank DESC, model_id ASC
                        """.trimIndent(),
                        null
                    ).use { cursor ->
                        while (cursor.moveToNext()) {
                            val platform = cursor.getString(0).lowercase().trim()
                            val modelId = cursor.getString(1)
                            val displayName = cursor.getString(2) ?: modelId
                            val intelligenceRank = cursor.getInt(3)
                            val speedRank = cursor.getInt(4)
                            val sizeLabel = cursor.getString(5)
                            val contextWindow = cursor.getInt(6)
                            val enabled = cursor.getInt(7) == 1
                            val supportsVision = cursor.getInt(8) == 1
                            val supportsTools = cursor.getInt(9) == 1

                            val model = DirectoryModel(
                                modelId = modelId,
                                displayName = displayName,
                                platform = platform,
                                intelligenceRank = intelligenceRank,
                                speedRank = speedRank,
                                sizeLabel = sizeLabel,
                                contextWindow = contextWindow,
                                isEnabled = enabled,
                                supportsVision = supportsVision,
                                supportsTools = supportsTools
                            )
                            modelsByPlatform.getOrPut(platform) { mutableListOf() }.add(model)
                            totalModelsInDb++
                        }
                    }
                }
            } catch (_: Exception) {}
        }

        // 2. Try fetching live provider metadata from /api/keys/providers (which provides all 95 catalog providers)
        val token = getOrMintLocalToken(context)
        var fetchedFromApi = false
        val providersList = mutableListOf<ProviderDirectoryItem>()
        var configuredCount = 0
        var unconfiguredCount = 0

        if (!token.isNullOrEmpty()) {
            try {
                val url = URL("http://127.0.0.1:3001/api/keys/providers")
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.connectTimeout = 1500
                conn.readTimeout = 2000
                conn.setRequestProperty("Authorization", "Bearer $token")
                conn.setRequestProperty("Accept", "application/json")

                if (conn.responseCode in 200..299) {
                    val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
                    val json = JSONObject(body)
                    val providersArray = json.optJSONArray("providers")

                    if (providersArray != null) {
                        for (i in 0 until providersArray.length()) {
                            val pObj = providersArray.getJSONObject(i)
                            val platform = pObj.optString("platform").lowercase().trim()
                            val rawName = pObj.optString("name")
                            val name = if (rawName.isNotBlank()) rawName else (dynamicMeta[platform]?.label ?: platform.replaceFirstChar { it.uppercase() })
                            val kind = pObj.optString("kind", "chat")
                            val keyless = pObj.optBoolean("keyless", false) || (dynamicMeta[platform]?.isKeyless == true)
                            val isConfigured = pObj.optBoolean("configured", false) || keyless
                            val totalKeys = pObj.optInt("keyCount", 0)
                            val enabledKeys = pObj.optInt("enabledKeyCount", 0)

                            // Resolve models for this platform (including platform alias matching like radeon -> amd)
                            val models = modelsByPlatform[platform]
                                ?: (if (platform == "amd") modelsByPlatform["radeon"] else null)
                                ?: (if (platform == "radeon") modelsByPlatform["amd"] else null)
                                ?: emptyList()

                            providersList.add(
                                ProviderDirectoryItem(
                                    platform = platform,
                                    name = name,
                                    kind = kind,
                                    isKeyless = keyless,
                                    isConfigured = isConfigured,
                                    totalKeys = totalKeys,
                                    healthyKeys = enabledKeys,
                                    models = models
                                )
                            )
                        }

                        val summary = json.optJSONObject("summary")
                        configuredCount = summary?.optInt("configured", providersList.count { it.isConfigured }) ?: providersList.count { it.isConfigured }
                        unconfiguredCount = summary?.optInt("unconfigured", providersList.count { !it.isConfigured }) ?: providersList.count { !it.isConfigured }
                        fetchedFromApi = true
                    }
                }
            } catch (_: Exception) {}
        }

        // 3. Fallback to direct SQLite read if API call failed
        if (!fetchedFromApi && dbFile.exists() && dbFile.canRead()) {
            try {
                SQLiteDatabase.openDatabase(dbFile.absolutePath, null, readOnlyFlags).use { db ->
                    val keyCounts = mutableMapOf<String, Pair<Int, Int>>() // total, healthy
                    db.rawQuery(
                        """
                        SELECT platform, COUNT(*) as total,
                               SUM(CASE WHEN status = 'healthy' THEN 1 ELSE 0 END) as healthy
                        FROM api_keys
                        GROUP BY platform
                        """.trimIndent(),
                        null
                    ).use { cursor ->
                        while (cursor.moveToNext()) {
                            val plat = cursor.getString(0).lowercase().trim()
                            val total = cursor.getInt(1)
                            val healthy = cursor.getInt(2)
                            keyCounts[plat] = Pair(total, healthy)
                        }
                    }

                    // Collect all known platforms from models, keys, and dynamic registry
                    val allPlatforms = (keyCounts.keys + modelsByPlatform.keys + dynamicMeta.keys).distinct().sorted()
                    for (plat in allPlatforms) {
                        val keys = keyCounts[plat]
                        val meta = dynamicMeta[plat]
                        val isKeyless = meta?.isKeyless == true
                        val isConfigured = ((keys?.first ?: 0) > 0) || isKeyless
                        val models = modelsByPlatform[plat] ?: emptyList()

                        providersList.add(
                            ProviderDirectoryItem(
                                platform = plat,
                                name = meta?.label ?: plat.replaceFirstChar { it.uppercase() },
                                kind = "chat",
                                isKeyless = isKeyless,
                                isConfigured = isConfigured,
                                totalKeys = keys?.first ?: 0,
                                healthyKeys = keys?.second ?: 0,
                                models = models
                            )
                        )
                    }
                    configuredCount = providersList.count { it.isConfigured }
                    unconfiguredCount = providersList.count { !it.isConfigured }
                }
            } catch (_: Exception) {}
        }

        val result = DirectoryData(
            isLoading = false,
            totalProviders = providersList.size,
            configuredCount = configuredCount,
            unconfiguredCount = unconfiguredCount,
            totalCatalogModels = totalModelsInDb,
            providers = providersList
        )
        cachedDirectoryData = result
        result
    }
}
