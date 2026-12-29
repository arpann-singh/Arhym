package com.opentune.data.library

import java.io.File

/**
 * D6: Enforces a configurable disk cache budget (e.g. 512 MB – 8 GB) by trimming
 * the oldest unused cache files while leaving offline downloads and databases untouched.
 */
object CacheBudget {
    fun trimToLimit(cacheDir: File, budgetMb: Int): Long {
        if (!cacheDir.isDirectory || budgetMb <= 0) return 0L
        val limitBytes = budgetMb.toLong() * 1024L * 1024L
        val files = cacheDir.walkTopDown()
            .filter { it.isFile }
            .sortedBy { it.lastModified() }
            .toList()
        var total = files.sumOf { it.length() }
        if (total <= limitBytes) return 0L
        var freed = 0L
        for (file in files) {
            if (total <= limitBytes) break
            val len = file.length()
            if (runCatching { file.delete() }.getOrDefault(false)) {
                total -= len
                freed += len
            }
        }
        return freed
    }

    fun currentSizeMb(cacheDir: File): Long {
        if (!cacheDir.isDirectory) return 0L
        val bytes = cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        return bytes / (1024L * 1024L)
    }
}
