package com.carcq.android.model

import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 地理位置数据（GPS 坐标）
 */
@Parcelize
data class GeoLocation(
    val latitude: Double,      // 纬度 (-90 to 90)
    val longitude: Double,     // 经度 (-180 to 180)
    val accuracy: Float = 0f,  // 精度（米）
    val bearing: Float = 0f,   // 移动方向（0°=北，90°=东，仅GPS有速度时有效）
    val speed: Float = 0f,     // 速度（m/s），>1m/s时bearing可靠
    val timestamp: Long = System.currentTimeMillis()  // 采集时间
) : Parcelable {
    /**
     * GPS bearing 是否可靠（速度 > 1 m/s ≈ 3.6 km/h 时才可信）
     */
    val isBearingReliable: Boolean get() = speed > 1.0f

    /**
     * 序列化为字节数组（用于 Mesh 广播）
     * 格式: lat(8B) + lon(8B) + accuracy(4B) + bearing(4B) + speed(4B) + timestamp(8B) = 36 bytes
     */
    fun toBytes(): ByteArray {
        val buffer = ByteBuffer.allocate(36).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putDouble(latitude)
        buffer.putDouble(longitude)
        buffer.putFloat(accuracy)
        buffer.putFloat(bearing)
        buffer.putFloat(speed)
        buffer.putLong(timestamp)
        return buffer.array()
    }

    companion object {
        /**
         * 从字节数组反序列化（兼容28字节旧格式和36字节新格式）
         */
        fun fromBytes(bytes: ByteArray): GeoLocation? {
            return when {
                bytes.size >= 36 -> {
                    // 新格式：含 bearing + speed
                    val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                    GeoLocation(
                        latitude = buffer.getDouble(),
                        longitude = buffer.getDouble(),
                        accuracy = buffer.getFloat(),
                        bearing = buffer.getFloat(),
                        speed = buffer.getFloat(),
                        timestamp = buffer.getLong()
                    )
                }
                bytes.size >= 28 -> {
                    // 旧格式：无 bearing + speed
                    val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                    GeoLocation(
                        latitude = buffer.getDouble(),
                        longitude = buffer.getDouble(),
                        accuracy = buffer.getFloat(),
                        timestamp = buffer.getLong()
                    )
                }
                else -> null
            }
        }
    }
}
