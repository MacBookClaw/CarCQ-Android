package com.carcq.android.storage

import android.util.Log
import com.carcq.android.features.file.FileUtils
import java.io.File

/**
 * 语音文件存储管理器
 * - 接收语音(.aac)和本机录音(.m4a)统一管理，最多各保留 MAX_CACHED_FILES 条
 * - 超过上限时批量删除最旧的 BATCH_DELETE_COUNT 条
 * - 启动时清理超量文件（不再全删）
 */
object VoiceStorageManager {

    // 最多保留最近 N 条语音文件（接收/本机各独立计算）
    private const val MAX_CACHED_FILES = 200

    // 超过上限时每次清理掉最旧的 N 条
    private const val BATCH_DELETE_COUNT = 180

    private const val TAG = "VoiceStorageMgr"

    /**
     * 接收语音播放完成后调用，检查是否需要批量清理
     */
    fun onPlaybackCompleted() {
        trimReceivedFiles()
    }

    /**
     * 本机录音发送完成后调用，检查是否需要批量清理
     */
    fun onSentRecording(file: File) {
        trimOutgoingFiles()
    }

    /**
     * 清理接收语音(.aac)超量文件
     */
    private fun trimReceivedFiles() {
        val cached = getReceivedVoiceFiles().sortedBy { it.lastModified() }
        if (cached.size > MAX_CACHED_FILES) {
            val toDelete = cached.take(BATCH_DELETE_COUNT)
            toDelete.forEach { file ->
                val deleted = file.delete()
                Log.d(TAG, "Trim received: ${file.name} → ${if (deleted) "OK" else "FAILED"}")
            }
            Log.i(TAG, "Trimmed ${toDelete.size} received voice files, remaining: ${cached.size - toDelete.size}")
        }
    }

    /**
     * 清理本机录音(.m4a)超量文件
     */
    private fun trimOutgoingFiles() {
        val cached = getOutgoingVoiceFiles().sortedBy { it.lastModified() }
        if (cached.size > MAX_CACHED_FILES) {
            val toDelete = cached.take(BATCH_DELETE_COUNT)
            toDelete.forEach { file ->
                val deleted = file.delete()
                Log.d(TAG, "Trim outgoing: ${file.name} → ${if (deleted) "OK" else "FAILED"}")
            }
            Log.i(TAG, "Trimmed ${toDelete.size} outgoing voice files, remaining: ${cached.size - toDelete.size}")
        }
    }

    /**
     * 启动时清理：仅清理超量文件（保留历史语音可回听）
     */
    fun cleanupOnStartup() {
        trimReceivedFiles()
        trimOutgoingFiles()
        val stats = getCacheStats()
        Log.i(TAG, "Startup: ${stats.receivedCount} received, ${stats.outgoingCount} outgoing, ${"%.2f".format(stats.totalSizeMB)}MB")
    }

    /**
     * 查询当前缓存占用情况（用于调试或 UI 显示）
     */
    fun getCacheStats(): CacheStats {
        val received = getReceivedVoiceFiles()
        val outgoing = getOutgoingVoiceFiles()
        val totalSize = received.sumOf { it.length() } + outgoing.sumOf { it.length() }
        return CacheStats(
            receivedCount = received.size,
            outgoingCount = outgoing.size,
            totalSizeBytes = totalSize,
            totalSizeMB = totalSize / (1024 * 1024.0)
        )
    }

    private fun getReceivedVoiceFiles(): List<File> {
        val voiceDir = FileUtils.getVoiceStorageDir()
        return voiceDir.listFiles { _, name -> name.endsWith(".aac") }
            ?.toList()
            ?: emptyList()
    }

    private fun getOutgoingVoiceFiles(): List<File> {
        val appFilesDir = com.carcq.android.CarCqApplication.instance?.filesDir
            ?: return emptyList()
        val outgoingDir = File(appFilesDir, "voicenotes/outgoing")
        if (!outgoingDir.exists()) return emptyList()
        return outgoingDir.listFiles { _, name -> name.endsWith(".m4a") }
            ?.toList()
            ?: emptyList()
    }

    data class CacheStats(
        val receivedCount: Int,
        val outgoingCount: Int,
        val totalSizeBytes: Long,
        val totalSizeMB: Double
    )
}
