package com.cramqin.freellmnative.server

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.cramqin.freellmnative.repo.RepositoryManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object FallbackBudgetManager {
    const val DEFAULT_BUDGET_MS = 45_000L

    fun getDatabaseFile(context: Context): File? {
        val workspace = RepositoryManager.getInternalWorkspaceDir(context)
        val internalDb = File(workspace, "server/data/freeapi.db")
        if (internalDb.exists()) return internalDb

        val savedPath = RepositoryManager.getSavedRepoPath(context)
        if (!savedPath.isNullOrEmpty()) {
            val externalDb = File(savedPath, "server/data/freeapi.db")
            if (externalDb.exists()) return externalDb
        }
        return if (workspace.exists()) internalDb else null
    }

    suspend fun getBudgetMs(context: Context): Long = withContext(Dispatchers.IO) {
        var budget = DEFAULT_BUDGET_MS
        val dbFile = getDatabaseFile(context) ?: return@withContext budget
        if (!dbFile.exists()) return@withContext budget

        try {
            val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            try {
                db.rawQuery("SELECT value FROM settings WHERE key = 'fallback_time_budget_ms' LIMIT 1", null).use { c ->
                    if (c.moveToFirst()) {
                        c.getString(0)?.toLongOrNull()?.let { budget = it }
                    }
                }
            } finally {
                db.close()
            }
        } catch (_: Exception) {}
        budget
    }

    suspend fun setBudgetMs(context: Context, budgetMs: Long): Boolean = withContext(Dispatchers.IO) {
        val safeBudget = budgetMs.coerceAtLeast(10_000L)
        val dbFile = getDatabaseFile(context) ?: return@withContext false
        if (!dbFile.exists()) return@withContext false

        var success = false
        try {
            val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
            try {
                db.execSQL("CREATE TABLE IF NOT EXISTS settings (key TEXT PRIMARY KEY, value TEXT)")
                val cv = ContentValues().apply {
                    put("key", "fallback_time_budget_ms")
                    put("value", safeBudget.toString())
                }
                success = db.insertWithOnConflict("settings", null, cv, SQLiteDatabase.CONFLICT_REPLACE) >= 0
            } finally {
                db.close()
            }
        } catch (_: Exception) {}

        // Also mirror to external repo if present
        val savedPath = RepositoryManager.getSavedRepoPath(context)
        if (!savedPath.isNullOrEmpty()) {
            val extDb = File(savedPath, "server/data/freeapi.db")
            if (extDb.exists()) {
                try {
                    val db2 = SQLiteDatabase.openDatabase(extDb.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
                    try {
                        val cv = ContentValues().apply {
                            put("key", "fallback_time_budget_ms")
                            put("value", safeBudget.toString())
                        }
                        db2.insertWithOnConflict("settings", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                    } finally {
                        db2.close()
                    }
                } catch (_: Exception) {}
            }
        }
        success
    }
}
