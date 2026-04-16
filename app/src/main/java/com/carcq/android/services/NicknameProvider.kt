package com.carcq.android.services

import android.content.Context

/**
 * Provides current user's nickname for announcements and messages.
 * Uses NicknameStorage for persistence, falls back to peerID if not set.
 */
object NicknameProvider {
    fun getNickname(context: Context, myPeerID: String): String {
        return NicknameStorage.getNickname(context, myPeerID)
    }
}
