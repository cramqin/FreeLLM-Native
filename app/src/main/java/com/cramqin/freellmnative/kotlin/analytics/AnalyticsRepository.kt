package com.cramqin.freellmnative.analytics

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.cramqin.freellmnative.repo.RepositoryManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

data class TimelineEntry(
    val timestamp: String,
    val requests: Int,
    val successCount: Int,
    val failureCount: Int,
    val inputTokens: Long,
    val outputTokens: Long
)

data class AnalyticsSummary(
    val totalRequests: Int = 0,
    val successRate: Double = 0.0,
    val totalInputTokens: Long = 0,
    val totalOutputTokens: Long = 0,
    val avgLatencyMs: Double = 0.0,
    val p50LatencyMs: Double? = null,
    val p95LatencyMs: Double? = null,
    val avgTtfbMs: Double? = null,
    val estimatedCostSavings: Double = 0.0,
    val firstRequestAt: String? = null,
    val lifetimeTotalRequests: Int = 0,
    val projectedSavings30d: Double = 0.0
)

data class ModelPerformanceScore(
    val modelId: String,
    val displayName: String,
    val platform: String,
    val reliability: Double, // 0.0 - 1.0
    val speed: Double, // 0.0 - 1.0
    val intelligence: Double, // 0.0 - 1.0
    val score: Double, // combined bandit score
    val totalRequests: Int = 0,
    val isEnabled: Boolean = true,
    val successRatePercent: Double? = null,
    val avgLatencyMs: Double? = null,
    val inputTokens: Long = 0L,
    val outputTokens: Long = 0L,
    val pinnedRequests: Int = 0,
    val estimatedCost: Double = 0.0,
    val headroom: Double? = null,
    val rateLimit: Double? = null,
    val endpoint: String? = null,
    val maxContext: Int = 0
)

data class ProviderTraffic(
    val platform: String,
    val requests: Int,
    val percentage: Double
)

data class CacheEfficiency(
    val enabled: Boolean = false,
    val hitRate: Double = 0.0,
    val totalHits: Int = 0,
    val savedTokens: Long = 0
)

data class ErrorCategory(
    val category: String,
    val count: Int
)

data class RecentCall(
    val id: Long,
    val platform: String,
    val modelId: String,
    val requestedModel: String?,
    val requestType: String,
    val status: String,
    val inputTokens: Long,
    val outputTokens: Long,
    val latencyMs: Long,
    val error: String?,
    val clientIp: String?,
    val clientUserAgent: String?,
    val createdAt: String,
    val keyLabel: String?,
    val attemptCount: Int
)

data class RecentError(
    val id: Long,
    val platform: String,
    val providerId: String?,
    val endpoint: String?,
    val modelId: String,
    val error: String,
    val latencyMs: Long,
    val createdAt: String
)

data class RequestAttemptInfo(
    val ordinal: Int,
    val platform: String,
    val modelId: String,
    val keyOrdinal: Int,
    val keyLabel: String?,
    val outcome: String,
    val startOffsetMs: Long,
    val durationMs: Long,
    val errorSummary: String?
)

data class FullRequestDetail(
    val id: Long,
    val platform: String,
    val modelId: String,
    val requestedModel: String?,
    val servedModel: String?,
    val requestType: String,
    val status: String,
    val inputTokens: Long,
    val outputTokens: Long,
    val latencyMs: Long,
    val ttfbMs: Long?,
    val error: String?,
    val clientIp: String?,
    val clientUserAgent: String?,
    val createdAt: String,
    val attempts: List<RequestAttemptInfo> = emptyList()
)

data class AnalyticsData(
    val summary: AnalyticsSummary = AnalyticsSummary(),
    val topModels: List<ModelPerformanceScore> = emptyList(),
    val providerTraffic: List<ProviderTraffic> = emptyList(),
    val timeline: List<TimelineEntry> = emptyList(),
    val cache: CacheEfficiency = CacheEfficiency(),
    val errorCategories: List<ErrorCategory> = emptyList(),
    val recentCalls: List<RecentCall> = emptyList(),
    val totalRecentCalls: Int = 0,
    val recentErrors: List<RecentError> = emptyList(),
    val isServerRunning: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

object AnalyticsRepository {

    @Volatile
    private var cachedToken: String? = null
    @Volatile
    var cachedAnalyticsData: AnalyticsData? = null
    var savedSelectedRange: String = "7d"
    var savedSortMetricName: String = "SCORE"
    var savedSortAscending: Boolean = false
    var savedCurrentPage: Int = 1
    var savedCurrentProviderPage: Int = 1
    var savedCurrentCallsPage: Int = 1
    var savedCurrentErrorsPage: Int = 1

    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(input.toByteArray(Charsets.UTF_8))
        return hash.joinToString("") { "%02x".format(it) }
    }

    /**
     * Resolves a valid dashboard session token via the running server's
     * POST http://127.0.0.1:3001/api/auth/desktop-session endpoint.
     * Never opens freeapi.db with OPEN_READWRITE from Android Java SQLite to prevent WAL corruption.
     */
    fun getSessionToken(context: Context?): String? {
        cachedToken?.let { return it }

        try {
            val url = URL("http://127.0.0.1:3001/api/auth/desktop-session")
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 2000
            conn.readTimeout = 2000
            conn.setRequestProperty("Host", "127.0.0.1:3001")
            conn.setRequestProperty("Accept", "application/json")
            if (conn.responseCode in 200..299) {
                val resp = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
                val token = JSONObject(resp).optString("token")
                if (token.isNotEmpty()) {
                    cachedToken = token
                    return token
                }
            }
        } catch (_: Exception) {}

        return null
    }

    private data class HttpResponse(val statusCode: Int, val body: String?)

    private fun executeGet(urlString: String, token: String?): HttpResponse {
        var connection: HttpURLConnection? = null
        return try {
            val url = URL(urlString)
            connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            connection.connectTimeout = 3000
            connection.readTimeout = 3000
            connection.setRequestProperty("Accept", "application/json")
            if (!token.isNullOrEmpty()) {
                connection.setRequestProperty("Authorization", "Bearer $token")
            }
            val code = connection.responseCode
            if (code in 200..299) {
                val text = BufferedReader(InputStreamReader(connection.inputStream)).use { it.readText() }
                HttpResponse(code, text)
            } else {
                HttpResponse(code, null)
            }
        } catch (_: Exception) {
            HttpResponse(-1, null)
        } finally {
            connection?.disconnect()
        }
    }

    private fun httpGet(urlString: String, context: Context?): String? {
        val token = getSessionToken(context)
        val firstAttempt = executeGet(urlString, token)
        if (firstAttempt.statusCode == 401) {
            cachedToken = null
            val freshToken = getSessionToken(context)
            val secondAttempt = executeGet(urlString, freshToken)
            return secondAttempt.body
        }
        return firstAttempt.body
    }

    suspend fun fetchAnalytics(context: Context? = null, range: String = "7d"): AnalyticsData = withContext(Dispatchers.IO) {
        val summaryJsonStr = httpGet("http://127.0.0.1:3001/api/analytics/summary?range=$range", context)
        if (summaryJsonStr == null) {
            return@withContext AnalyticsData(
                isServerRunning = false,
                errorMessage = "Could not connect to FreeLLMAPI backend on :3001. Ensure server is running."
            )
        }

        var summary = AnalyticsSummary()
        try {
            val sObj = JSONObject(summaryJsonStr)
            val baseSavings = sObj.optDouble("estimatedCostSavings", 0.0)
            val firstRequestAt = sObj.optString("firstRequestAt", "")

            // Calculate 30-day projected savings matching official Web UI formula
            var spanDays = 30.0
            if (firstRequestAt.isNotEmpty()) {
                try {
                    val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }
                    val firstTime = sdf.parse(firstRequestAt)?.time ?: System.currentTimeMillis()
                    val days = (System.currentTimeMillis() - firstTime) / 86_400_000.0
                    if (days > 0.0) {
                        spanDays = Math.min(Math.max(days, 1.0 / 24.0), 30.0)
                    }
                } catch (_: Exception) {}
            }

            var base30Savings = baseSavings
            if (range != "30d") {
                try {
                    val sum30Str = httpGet("http://127.0.0.1:3001/api/analytics/summary?range=30d", context)
                    if (sum30Str != null) {
                        base30Savings = JSONObject(sum30Str).optDouble("estimatedCostSavings", baseSavings)
                    }
                } catch (_: Exception) {}
            }

            val projectedSavings = if (spanDays < 29.5) {
                base30Savings * (30.0 / spanDays)
            } else {
                base30Savings
            }

            summary = AnalyticsSummary(
                totalRequests = sObj.optInt("totalRequests", 0),
                successRate = sObj.optDouble("successRate", 0.0),
                totalInputTokens = sObj.optLong("totalInputTokens", 0L),
                totalOutputTokens = sObj.optLong("totalOutputTokens", 0L),
                avgLatencyMs = sObj.optDouble("avgLatencyMs", 0.0),
                p50LatencyMs = if (sObj.isNull("p50LatencyMs")) null else sObj.optDouble("p50LatencyMs"),
                p95LatencyMs = if (sObj.isNull("p95LatencyMs")) null else sObj.optDouble("p95LatencyMs"),
                avgTtfbMs = if (sObj.isNull("avgTtfbMs")) null else sObj.optDouble("avgTtfbMs"),
                estimatedCostSavings = baseSavings,
                firstRequestAt = firstRequestAt,
                lifetimeTotalRequests = sObj.optInt("lifetimeTotalRequests", 0),
                projectedSavings30d = projectedSavings
            )
        } catch (_: Exception) {}

        // Fetch Timeline (requests over time)
        val timelineList = mutableListOf<TimelineEntry>()
        try {
            val tzOffset = -TimeZone.getDefault().rawOffset / 60000
            val timelineStr = httpGet("http://127.0.0.1:3001/api/analytics/timeline?range=$range&tzOffset=$tzOffset", context)
            if (timelineStr != null) {
                val tArr = JSONArray(timelineStr)
                for (i in 0 until tArr.length()) {
                    val b = tArr.getJSONObject(i)
                    timelineList.add(
                        TimelineEntry(
                            timestamp = b.optString("timestamp", ""),
                            requests = b.optInt("requests", 0),
                            successCount = b.optInt("successCount", 0),
                            failureCount = b.optInt("failureCount", 0),
                            inputTokens = b.optLong("inputTokens", 0L),
                            outputTokens = b.optLong("outputTokens", 0L)
                        )
                    )
                }
            }
        } catch (_: Exception) {}

        // Pre-load context windows for models from SQLite database
        val contextWindowByModel = mutableMapOf<String, Int>()
        if (context != null) {
            try {
                val workspaceDir = RepositoryManager.getInternalWorkspaceDir(context)
                val dbFile = File(workspaceDir, "server/data/freeapi.db")
                if (dbFile.exists() && dbFile.canRead()) {
                    val flags = SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
                    SQLiteDatabase.openDatabase(dbFile.absolutePath, null, flags).use { db ->
                        db.rawQuery("SELECT model_id, platform, context_window FROM models WHERE context_window IS NOT NULL AND context_window > 0", null).use { cursor ->
                            while (cursor.moveToNext()) {
                                val mid = cursor.getString(0) ?: ""
                                val plat = cursor.getString(1) ?: ""
                                val cw = cursor.getInt(2)
                                if (mid.isNotEmpty()) {
                                    contextWindowByModel[mid] = maxOf(contextWindowByModel[mid] ?: 0, cw)
                                    contextWindowByModel[mid.lowercase()] = maxOf(contextWindowByModel[mid.lowercase()] ?: 0, cw)
                                    val stripped = mid.substringAfterLast('/')
                                    if (stripped.isNotEmpty()) {
                                        contextWindowByModel[stripped] = maxOf(contextWindowByModel[stripped] ?: 0, cw)
                                        contextWindowByModel[stripped.lowercase()] = maxOf(contextWindowByModel[stripped.lowercase()] ?: 0, cw)
                                    }
                                    if (plat.isNotEmpty()) {
                                        contextWindowByModel["$plat/$mid"] = maxOf(contextWindowByModel["$plat/$mid"] ?: 0, cw)
                                        contextWindowByModel["${plat.lowercase()}/${mid.lowercase()}"] = maxOf(contextWindowByModel["${plat.lowercase()}/${mid.lowercase()}"] ?: 0, cw)
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (_: Exception) {}
        }

        // Fetch Routing Scores (model-level reliability, speed, intelligence, score)
        val modelsList = mutableListOf<ModelPerformanceScore>()
        try {
            val routingJsonStr = httpGet("http://127.0.0.1:3001/api/fallback/routing", context)
            if (routingJsonStr != null) {
                val rObj = JSONObject(routingJsonStr)
                val scoresArr = rObj.optJSONArray("scores") ?: JSONArray()
                for (i in 0 until scoresArr.length()) {
                    val m = scoresArr.getJSONObject(i)
                    val mid = m.optString("modelId", "")
                    val plat = m.optString("platform", "custom").lowercase()
                    val resolvedCw = m.optInt("contextWindow", 0).takeIf { it > 0 }
                        ?: contextWindowByModel[mid]
                        ?: contextWindowByModel[mid.lowercase()]
                        ?: contextWindowByModel[mid.substringAfterLast('/')]
                        ?: contextWindowByModel[mid.substringAfterLast('/').lowercase()]
                        ?: contextWindowByModel["$plat/$mid"]
                        ?: contextWindowByModel["$plat/${mid.substringAfterLast('/')}"]
                        ?: 0
                    modelsList.add(
                        ModelPerformanceScore(
                            modelId = mid,
                            displayName = m.optString("displayName", if (mid.isNotEmpty()) mid else "Unknown"),
                            platform = m.optString("platform", "custom"),
                            reliability = m.optDouble("reliability", 0.0),
                            speed = m.optDouble("speed", 0.0),
                            intelligence = m.optDouble("intelligence", 0.0),
                            score = m.optDouble("score", 0.0),
                            totalRequests = m.optInt("totalRequests", 0),
                            isEnabled = m.optBoolean("enabled", true),
                            headroom = if (m.isNull("headroom")) null else m.optDouble("headroom"),
                            rateLimit = if (m.isNull("rateLimit")) null else m.optDouble("rateLimit"),
                            maxContext = resolvedCw
                        )
                    )
                }
            }
        } catch (_: Exception) {}

        // Enforce actual request volume and enrich telemetry from by-model
        try {
            val byModelStr = httpGet("http://127.0.0.1:3001/api/analytics/by-model?range=$range", context)
            if (byModelStr != null) {
                val mArr = JSONArray(byModelStr)
                data class ModelStats(
                    val requests: Int,
                    val successRate: Double?,
                    val avgLatencyMs: Double?,
                    val inputTokens: Long,
                    val outputTokens: Long,
                    val pinnedRequests: Int,
                    val estimatedCost: Double,
                    val endpoint: String?,
                    val platform: String,
                    val displayName: String
                )
                val statsMap = mutableMapOf<String, ModelStats>()
                for (i in 0 until mArr.length()) {
                    val row = mArr.getJSONObject(i)
                    val mid = row.optString("modelId")
                    if (mid.isNotEmpty()) {
                        statsMap[mid] = ModelStats(
                            requests = row.optInt("requests", 0),
                            successRate = if (row.isNull("successRate")) null else row.optDouble("successRate"),
                            avgLatencyMs = if (row.isNull("avgLatencyMs")) null else row.optDouble("avgLatencyMs"),
                            inputTokens = row.optLong("totalInputTokens", row.optLong("inputTokens", 0L)),
                            outputTokens = row.optLong("totalOutputTokens", row.optLong("outputTokens", 0L)),
                            pinnedRequests = row.optInt("pinnedRequests", 0),
                            estimatedCost = row.optDouble("estimatedCost", 0.0),
                            endpoint = if (row.isNull("endpoint")) null else row.optString("endpoint"),
                            platform = row.optString("platform", "custom"),
                            displayName = row.optString("displayName", mid)
                        )
                    }
                }
                for (i in 0 until modelsList.size) {
                    val m = modelsList[i]
                    val s = statsMap[m.modelId]
                    if (s != null) {
                        modelsList[i] = m.copy(
                            totalRequests = s.requests,
                            successRatePercent = s.successRate,
                            avgLatencyMs = s.avgLatencyMs,
                            inputTokens = s.inputTokens,
                            outputTokens = s.outputTokens,
                            pinnedRequests = s.pinnedRequests,
                            estimatedCost = s.estimatedCost,
                            endpoint = s.endpoint
                        )
                    }
                }
                // Include active models from by-model not yet listed in routing table
                val existingIds = modelsList.map { it.modelId }.toSet()
                for ((mid, s) in statsMap) {
                    if (mid !in existingIds) {
                        modelsList.add(
                            ModelPerformanceScore(
                                modelId = mid,
                                displayName = s.displayName,
                                platform = s.platform,
                                reliability = (s.successRate ?: 0.0) / 100.0,
                                speed = 0.5,
                                intelligence = 0.5,
                                score = (s.successRate ?: 0.0) / 100.0,
                                totalRequests = s.requests,
                                isEnabled = true,
                                successRatePercent = s.successRate,
                                avgLatencyMs = s.avgLatencyMs,
                                inputTokens = s.inputTokens,
                                outputTokens = s.outputTokens,
                                pinnedRequests = s.pinnedRequests,
                                estimatedCost = s.estimatedCost,
                                endpoint = s.endpoint,
                                maxContext = contextWindowByModel[mid] ?: 0
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {}

        // Fetch Provider breakdown
        val providersList = mutableListOf<ProviderTraffic>()
        try {
            val platformJsonStr = httpGet("http://127.0.0.1:3001/api/analytics/by-platform?range=$range", context)
            if (platformJsonStr != null) {
                val pArr = JSONArray(platformJsonStr)
                var totalPReqs = 0
                val temp = mutableListOf<Pair<String, Int>>()
                for (i in 0 until pArr.length()) {
                    val p = pArr.getJSONObject(i)
                    val name = p.optString("platform", "other")
                    val reqs = p.optInt("requests", 0)
                    totalPReqs += reqs
                    temp.add(Pair(name, reqs))
                }
                for ((name, reqs) in temp) {
                    val pct = if (totalPReqs > 0) (reqs.toDouble() / totalPReqs) * 100.0 else 0.0
                    providersList.add(ProviderTraffic(name, reqs, pct))
                }
            }
        } catch (_: Exception) {}

        // Fetch Error Distribution
        val errorList = mutableListOf<ErrorCategory>()
        try {
            val errorJsonStr = httpGet("http://127.0.0.1:3001/api/analytics/error-distribution?range=$range", context)
            if (errorJsonStr != null) {
                val eObj = JSONObject(errorJsonStr)
                val catArr = eObj.optJSONArray("byCategory") ?: JSONArray()
                for (i in 0 until catArr.length()) {
                    val c = catArr.getJSONObject(i)
                    val name = c.optString("category", "Other")
                    val count = c.optInt("count", 0)
                    if (count > 0) {
                        errorList.add(ErrorCategory(name, count))
                    }
                }
            }
        } catch (_: Exception) {}

        // Fetch Cache Stats
        var cache = CacheEfficiency()
        try {
            val cacheJsonStr = httpGet("http://127.0.0.1:3001/api/cache/stats", context)
            if (cacheJsonStr != null) {
                val cObj = JSONObject(cacheJsonStr)
                cache = CacheEfficiency(
                    enabled = cObj.optBoolean("enabled", false),
                    hitRate = cObj.optDouble("hitRate", 0.0),
                    totalHits = cObj.optInt("totalHits", 0),
                    savedTokens = cObj.optLong("savedTokens", 0L)
                )
            }
        } catch (_: Exception) {}

        // Fetch Recent Calls
        val recentCallsList = mutableListOf<RecentCall>()
        var totalCallsCount = 0
        try {
            val callsJsonStr = httpGet("http://127.0.0.1:3001/api/analytics/requests?range=$range&limit=100", context)
            if (callsJsonStr != null) {
                val cObj = JSONObject(callsJsonStr)
                totalCallsCount = cObj.optInt("total", 0)
                val rowsArr = cObj.optJSONArray("rows") ?: JSONArray()
                for (i in 0 until rowsArr.length()) {
                    val r = rowsArr.getJSONObject(i)
                    recentCallsList.add(
                        RecentCall(
                            id = r.optLong("id", 0L),
                            platform = r.optString("platform", "custom"),
                            modelId = r.optString("modelId", "unknown"),
                            requestedModel = if (r.isNull("requestedModel")) null else r.optString("requestedModel"),
                            requestType = r.optString("requestType", "chat"),
                            status = r.optString("status", "success"),
                            inputTokens = r.optLong("inputTokens", 0L),
                            outputTokens = r.optLong("outputTokens", 0L),
                            latencyMs = r.optLong("latencyMs", 0L),
                            error = if (r.isNull("error")) null else r.optString("error"),
                            clientIp = if (r.isNull("clientIp")) null else r.optString("clientIp"),
                            clientUserAgent = if (r.isNull("clientUserAgent")) null else r.optString("clientUserAgent"),
                            createdAt = r.optString("createdAt", ""),
                            keyLabel = if (r.isNull("keyLabel")) null else r.optString("keyLabel"),
                            attemptCount = r.optInt("attemptCount", 1)
                        )
                    )
                }
            }
        } catch (_: Exception) {}

        // Fetch Recent Errors
        val recentErrorsList = mutableListOf<RecentError>()
        try {
            val errJsonStr = httpGet("http://127.0.0.1:3001/api/analytics/errors?range=$range", context)
            if (errJsonStr != null) {
                val errArr = JSONArray(errJsonStr)
                for (i in 0 until errArr.length()) {
                    val r = errArr.getJSONObject(i)
                    recentErrorsList.add(
                        RecentError(
                            id = r.optLong("id", 0L),
                            platform = r.optString("platform", "custom"),
                            providerId = if (r.isNull("providerId")) null else r.optString("providerId"),
                            endpoint = if (r.isNull("endpoint")) null else r.optString("endpoint"),
                            modelId = r.optString("modelId", "unknown"),
                            error = r.optString("error", "Unknown error"),
                            latencyMs = r.optLong("latencyMs", 0L),
                            createdAt = r.optString("createdAt", "")
                        )
                    )
                }
            }
        } catch (_: Exception) {}

        val result = AnalyticsData(
            summary = summary,
            topModels = modelsList,
            providerTraffic = providersList,
            timeline = timelineList,
            cache = cache,
            errorCategories = errorList,
            recentCalls = recentCallsList,
            totalRecentCalls = totalCallsCount,
            recentErrors = recentErrorsList,
            isServerRunning = true,
            isLoading = false,
            errorMessage = null
        )
        cachedAnalyticsData = result
        result
    }

    suspend fun fetchRequestDetail(requestId: Long, context: Context?): FullRequestDetail? = withContext(Dispatchers.IO) {
        try {
            val jsonStr = httpGet("http://127.0.0.1:3001/api/analytics/requests/$requestId", context) ?: return@withContext null
            val obj = JSONObject(jsonStr)
            val attemptsList = mutableListOf<RequestAttemptInfo>()
            val attArr = obj.optJSONArray("attempts") ?: JSONArray()
            for (i in 0 until attArr.length()) {
                val a = attArr.getJSONObject(i)
                attemptsList.add(
                    RequestAttemptInfo(
                        ordinal = a.optInt("ordinal", 0),
                        platform = a.optString("platform", ""),
                        modelId = a.optString("modelId", ""),
                        keyOrdinal = a.optInt("keyOrdinal", 1),
                        keyLabel = if (a.isNull("keyLabel")) null else a.optString("keyLabel"),
                        outcome = a.optString("outcome", "ok"),
                        startOffsetMs = a.optLong("startOffsetMs", 0L),
                        durationMs = a.optLong("durationMs", 0L),
                        errorSummary = if (a.isNull("errorSummary")) null else a.optString("errorSummary")
                    )
                )
            }
            FullRequestDetail(
                id = obj.optLong("id", requestId),
                platform = obj.optString("platform", "custom"),
                modelId = obj.optString("modelId", "unknown"),
                requestedModel = if (obj.isNull("requestedModel")) null else obj.optString("requestedModel"),
                servedModel = if (obj.isNull("servedModel")) null else obj.optString("servedModel"),
                requestType = obj.optString("requestType", "chat"),
                status = obj.optString("status", "success"),
                inputTokens = obj.optLong("inputTokens", 0L),
                outputTokens = obj.optLong("outputTokens", 0L),
                latencyMs = obj.optLong("latencyMs", 0L),
                ttfbMs = if (obj.isNull("ttfbMs")) null else obj.optLong("ttfbMs"),
                error = if (obj.isNull("error")) null else obj.optString("error"),
                clientIp = if (obj.isNull("clientIp")) null else obj.optString("clientIp"),
                clientUserAgent = if (obj.isNull("clientUserAgent")) null else obj.optString("clientUserAgent"),
                createdAt = obj.optString("createdAt", ""),
                attempts = attemptsList
            )
        } catch (_: Exception) {
            null
        }
    }
}
