package com.example.core.engine

import android.app.ActivityManager
import android.content.Context
import com.example.core.model.MemoryReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Zero-root safe memory optimizer honoring a user-editable whitelist.
 * Never accesses game memory, OBB files, or privileged shell commands.
 */
class MemoryOptimizer(private val context: Context) {

    private val activityManager: ActivityManager? =
        context.applicationContext.getSystemService(ActivityManager::class.java)

    fun readMemorySnapshot(): Pair<Long, Long> {
        val am = activityManager ?: return 0L to 1L
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        val freeMb = info.availMem / (1024L * 1024L)
        val totalMb = (info.totalMem / (1024L * 1024L)).coerceAtLeast(1L)
        return freeMb to totalMb
    }

    /**
     * Trims eligible background processes while skipping AstraPulse itself,
     * active foreground services, and all user-whitelisted packages.
     */
    suspend fun optimizeMemory(
        whitelistedPackages: Set<String>,
        candidatePackages: Collection<String>
    ): MemoryReport = withContext(Dispatchers.IO) {
        val am = activityManager
        val (freeBeforeMb, totalMb) = readMemorySnapshot()
        var trimmed = 0

        if (am != null) {
            val protectedSet = whitelistedPackages + context.packageName
            candidatePackages.distinct().forEach { pkg ->
                if (pkg.isNotBlank() && pkg !in protectedSet) {
                    try {
                        am.killBackgroundProcesses(pkg)
                        trimmed++
                    } catch (_: SecurityException) {
                    }
                }
            }
            // Hint runtime GC for our own process without touching external apps
            Runtime.getRuntime().gc()
        }

        val (freeAfterMb, _) = readMemorySnapshot()
        val freedMb = (freeAfterMb - freeBeforeMb).coerceAtLeast(0L)

        MemoryReport(
            freeBeforeMb = freeBeforeMb,
            freeAfterMb = freeAfterMb,
            totalMb = totalMb,
            freedMb = freedMb,
            trimmedCount = trimmed,
            timestampMs = System.currentTimeMillis()
        )
    }

    companion object {
        val DEFAULT_WHITELIST: Set<String> = setOf(
            "com.discord",
            "com.tencent.ig",
            "com.pubg.krmobile",
            "com.vng.pubgmobile",
            "com.pubg.imobile",
            "org.telegram.messenger",
            "com.whatsapp",
            "tv.twitch.android.app",
            "com.google.android.youtube"
        )
    }
}
