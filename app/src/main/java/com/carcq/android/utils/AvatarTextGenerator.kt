package com.carcq.android.utils

/**
 * 头像文字生成工具
 * - 中文：显示第一个字
 * - 英文/数字：显示第一个字符，英文大写
 * - 校验：只允许中文/英文/数字，不能为空
 */
object AvatarTextGenerator {
    
    /**
     * 校验昵称是否合法（仅中文、英文、数字）
     */
    fun isValid(nickname: String): Boolean {
        if (nickname.isBlank()) return false
        return nickname.all { ch ->
            ch.isLetterOrDigit() || Character.UnicodeBlock.of(ch) == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS
        }
    }
    
    /**
     * 生成头像文字
     * @param nickname 昵称
     * @return 1个字符的头像文字
     */
    fun generate(nickname: String): String {
        if (nickname.isBlank()) return "?"
        
        for (ch in nickname) {
            when {
                // 中文字符 → 直接显示第一个字
                Character.UnicodeBlock.of(ch) == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS -> {
                    return ch.toString()
                }
                // 英文或数字 → 显示第一个字符，英文大写
                ch.code < 128 && (ch.isLetter() || ch.isDigit()) -> {
                    return ch.uppercaseChar().toString()
                }
                else -> continue
            }
        }
        
        return "?"
    }
}
