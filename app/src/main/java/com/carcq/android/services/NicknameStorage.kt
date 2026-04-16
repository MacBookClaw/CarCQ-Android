package com.carcq.android.services

import android.content.Context
import android.content.SharedPreferences

/**
 * 昵称持久化存储
 */
object NicknameStorage {
    private const val PREFS_NAME = "carcq_prefs"
    private const val KEY_NICKNAME = "nickname"
    
    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    
    /**
     * 保存昵称
     */
    fun saveNickname(context: Context, nickname: String) {
        getPrefs(context).edit().putString(KEY_NICKNAME, nickname).apply()
    }
    
    /**
     * 获取昵称，如果未设置返回 null
     */
    fun getNickname(context: Context): String? {
        return getPrefs(context).getString(KEY_NICKNAME, null)
    }
    
    /**
     * 获取昵称，如果未设置返回默认值
     */
    fun getNickname(context: Context, defaultNickname: String): String {
        return getNickname(context) ?: defaultNickname
    }
}
