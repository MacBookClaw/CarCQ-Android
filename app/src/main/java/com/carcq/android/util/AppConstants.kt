package com.carcq.android.util

import java.util.UUID

/**
 * Centralized application-wide constants.
 */
object AppConstants {
    // Packet time-to-live (hops)
    val MESSAGE_TTL_HOPS: UByte = 3u     // 车队3跳足够，减少无效中继
    val SYNC_TTL_HOPS: UByte = 0u        // TTL for neighbor-only sync packets

    object Mesh {
        // Peer lifecycle
        const val STALE_PEER_TIMEOUT_MS: Long = 5_000L        // 直连peer 5秒离线检测（高速场景优化）
        const val STALE_PEER_MULTIHOP_TIMEOUT_MS: Long = 15_000L // 多跳peer 15秒（容忍转发延迟，高速场景优化）
        const val PEER_CLEANUP_INTERVAL_MS: Long = 3_000L       // 3秒清理周期（高速场景优化）

        // BLE connection tracking
        const val CONNECTION_RETRY_DELAY_MS: Long = 1_000L
        const val MAX_CONNECTION_ATTEMPTS: Int = 6
        const val CONNECTION_CLEANUP_DELAY_MS: Long = 500L
        const val CONNECTION_CLEANUP_INTERVAL_MS: Long = 5_000L
        const val BROADCAST_CLEANUP_DELAY_MS: Long = 500L

        // GATT client RSSI updates
        const val RSSI_UPDATE_INTERVAL_MS: Long = 1_000L

        object Gatt {
            val SERVICE_UUID: UUID = UUID.fromString("C8D20719-394E-4530-8CAB-6BF92E299763")
            val CHARACTERISTIC_UUID: UUID = UUID.fromString("AE347330-0DF1-42FE-918E-79229C480880")
            val DESCRIPTOR_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        }
    }

    object Sync {
        const val CLEANUP_INTERVAL_MS: Long = 60_000L
    }

    object Location {
        const val UPDATE_INTERVAL_MS: Long = 5_000L      // GPS 更新间隔
        const val MIN_DISTANCE_METERS: Float = 5f        // 最小变化距离
        const val MAX_BROADCAST_INTERVAL_MS: Long = 30_000L  // 最大广播间隔
    }

    object Fragmentation {
        const val FRAGMENT_SIZE_THRESHOLD: Int = 512
        const val MAX_FRAGMENT_SIZE: Int = 469
        const val FRAGMENT_TIMEOUT_MS: Long = 25_000L    // 25秒超时（高速场景优化）
        const val CLEANUP_INTERVAL_MS: Long = 10_000L
        const val MAX_FRAGMENTS_PER_ID: Int = 256
        const val MAX_FRAGMENT_TOTAL_BYTES: Int = 1_048_576
        const val MAX_ACTIVE_FRAGMENT_SETS: Int = 64
        const val MAX_GLOBAL_FRAGMENT_TOTAL_BYTES: Long = 4L * 1_048_576L
    }

    object Security {
        const val MESSAGE_TIMEOUT_MS: Long = 300_000L
        const val CLEANUP_INTERVAL_MS: Long = 300_000L
        const val MAX_PROCESSED_MESSAGES: Int = 10_000
        const val MAX_PROCESSED_KEY_EXCHANGES: Int = 1_000
    }

    object Noise {
        const val REKEY_TIME_LIMIT_MS: Long = 3_600_000L // 1 hour
        const val REKEY_MESSAGE_LIMIT_ENCRYPTION: Long = 1_000L // per session, encryption service policy
        const val REKEY_MESSAGE_LIMIT_SESSION: Long = 10_000L // session-level ceiling
        const val MAX_PAYLOAD_SIZE_BYTES: Int = 256
        const val HIGH_NONCE_WARNING_THRESHOLD: Long = 1_000_000_000L
    }

    object Verification {
        const val QR_MAX_AGE_SECONDS: Long = 300L // 5 minutes
    }

    object Protocol {
        const val COMPRESSION_THRESHOLD_BYTES: Int = 100
        const val MAX_PAYLOAD_LENGTH: Int = 10_485_760
    }

    object StoreForward {
        const val MESSAGE_CACHE_TIMEOUT_MS: Long = 43_200_000L // 12h
        const val MAX_CACHED_MESSAGES: Int = 100
        const val MAX_CACHED_MESSAGES_FAVORITES: Int = 1_000
        const val CLEANUP_INTERVAL_MS: Long = 600_000L
    }

    object Power {
        const val CRITICAL_BATTERY_PERCENT: Int = 10
        const val LOW_BATTERY_PERCENT: Int = 20
        const val MEDIUM_BATTERY_PERCENT: Int = 50
        const val SCAN_ON_DURATION_NORMAL_MS: Long = 10_000L
        const val SCAN_OFF_DURATION_NORMAL_MS: Long = 1_500L
        // 车载常电，省电模式等同 NORMAL
        const val SCAN_ON_DURATION_POWER_SAVE_MS: Long = 10_000L
        const val SCAN_OFF_DURATION_POWER_SAVE_MS: Long = 1_500L
        const val SCAN_ON_DURATION_ULTRA_LOW_MS: Long = 10_000L
        const val SCAN_OFF_DURATION_ULTRA_LOW_MS: Long = 1_500L
        const val MAX_CONNECTIONS_NORMAL: Int = 12
        const val MAX_CONNECTIONS_POWER_SAVE: Int = 12
        const val MAX_CONNECTIONS_ULTRA_LOW: Int = 12
    }

    object Nostr {
        // Relay backoff
        const val INITIAL_BACKOFF_INTERVAL_MS: Long = 1_000L
        const val MAX_BACKOFF_INTERVAL_MS: Long = 300_000L
        const val BACKOFF_MULTIPLIER: Double = 2.0
        const val MAX_RECONNECT_ATTEMPTS: Int = 10

        // Transport
        const val READ_ACK_INTERVAL_MS: Long = 350L

        // Deduplicator
        const val DEFAULT_DEDUP_CAPACITY: Int = 10_000

        // Relay subscription validation
        const val SUBSCRIPTION_VALIDATION_INTERVAL_MS: Long = 30_000L
    }

    object Tor {
        const val DEFAULT_SOCKS_PORT: Int = 9060
        const val RESTART_DELAY_MS: Long = 2_000L
        const val INACTIVITY_TIMEOUT_MS: Long = 5_000L
        const val MAX_RETRY_ATTEMPTS: Int = 5
        const val STOP_TIMEOUT_MS: Long = 7_000L
    }

    object UI {
        const val MAX_NICKNAME_LENGTH: Int = 15
        const val BASE_FONT_SIZE_SP: Int = 15
        const val MESSAGE_DEDUP_TIMEOUT_MS: Long = 30_000L
        const val SYSTEM_EVENT_DEDUP_TIMEOUT_MS: Long = 5_000L
        const val ACTIVE_PEERS_NOTIFICATION_INTERVAL_MS: Long = 300_000L
        const val ACTION_FORCE_FINISH: String = "com.carcq.android.ACTION_FORCE_FINISH"
        const val PERMISSION_FORCE_FINISH: String = "com.carcq.android.permission.FORCE_FINISH"
    }

    object Media {
        const val MAX_FILE_SIZE_BYTES: Long = 50L * 1024 * 1024
    }

    object Services {
        const val SEEN_MESSAGE_MAX_IDS: Int = 10_000
    }
}
