package com.carcq.android.storage

import android.content.Context
import android.content.SharedPreferences

/**
 * 频道码持久化存储
 * 4位数字频道码（0000-9999），默认 "0000"
 * 使用 SharedPreferences（同步读取，适合 Compose init 阶段）
 */
object ChannelStorage {
    private const val PREFS_NAME = "carcq_channel_prefs"
    private const val KEY_CHANNEL = "channel_code"
    const val DEFAULT_CHANNEL = "0000"

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    /**
     * 同步读取频道码（适合 Compose init 阶段）
     */
    fun getChannel(context: Context): String {
        val code = getPrefs(context).getString(KEY_CHANNEL, DEFAULT_CHANNEL) ?: DEFAULT_CHANNEL
        return if (code.matches(Regex("^[0-9]{4}$"))) code else DEFAULT_CHANNEL
    }

    /**
     * 保存频道码
     */
    fun saveChannel(context: Context, channel: String) {
        if (!channel.matches(Regex("^[0-9]{4}$"))) return
        getPrefs(context).edit().putString(KEY_CHANNEL, channel).apply()
    }
}
