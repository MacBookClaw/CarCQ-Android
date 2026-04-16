package com.carcq.android.util

import com.carcq.android.model.GeoLocation
import kotlin.math.*

/**
 * 地理位置计算工具
 */
object GeoUtils {
    
    // 地球半径（米）
    private const val EARTH_RADIUS = 6_371_000.0
    
    /**
     * 计算两点之间的距离（Haversine 公式）
     * @return 距离（米）
     */
    fun distanceBetween(loc1: GeoLocation, loc2: GeoLocation): Double {
        val lat1Rad = Math.toRadians(loc1.latitude)
        val lat2Rad = Math.toRadians(loc2.latitude)
        val deltaLat = Math.toRadians(loc2.latitude - loc1.latitude)
        val deltaLon = Math.toRadians(loc2.longitude - loc1.longitude)
        
        val a = sin(deltaLat / 2).pow(2) + 
                cos(lat1Rad) * cos(lat2Rad) * sin(deltaLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        
        return EARTH_RADIUS * c
    }
    
    /**
     * 计算目标相对于参考点的方位角
     * @return 方位角（度数，0-360）
     *         0° = 正北，90° = 正东，180° = 正南，270° = 正西
     */
    fun bearingTo(from: GeoLocation, to: GeoLocation): Double {
        val lat1Rad = Math.toRadians(from.latitude)
        val lat2Rad = Math.toRadians(to.latitude)
        val deltaLon = Math.toRadians(to.longitude - from.longitude)
        
        val y = sin(deltaLon) * cos(lat2Rad)
        val x = cos(lat1Rad) * sin(lat2Rad) - 
                sin(lat1Rad) * cos(lat2Rad) * cos(deltaLon)
        
        val bearingRad = atan2(y, x)
        var bearingDeg = Math.toDegrees(bearingRad)
        
        // 转换为 0-360 范围
        if (bearingDeg < 0) bearingDeg += 360.0
        
        return bearingDeg
    }
    
    /**
     * 方位角转方向文案（8 方向，基于正北）
     */
    fun bearingToDirection(bearing: Double): String {
        // 以正北为 0°，顺时针
        // 前方 = 0° ± 22.5°，右前方 = 45° ± 22.5°，依此类推
        val normalized = ((bearing + 22.5) % 360).toInt()
        return when (normalized / 45) {
            0 -> "前方"
            1 -> "右前方"
            2 -> "右侧"
            3 -> "右后方"
            4 -> "后方"
            5 -> "左后方"
            6 -> "左侧"
            7 -> "左前方"
            else -> "前方"
        }
    }
    
    /**
     * 计算相对方向文案（基于手机当前朝向）
     * 
     * @param myHeading 我的朝向角（0°=正北，90°=正东，顺时针）
     * @param bearingToPeer 对方相对于我的方位角（0°=正北，90°=正东）
     * @return 相对方向文案
     * 
     * 例如：
     * - 我的朝向 = 90°（正东），对方在我正北（bearing=0°）
     * - 相对角度 = 0° - 90° = -90° → 270° → "左侧"
     * - 意思：对方在我的左边
     */
    fun relativeBearingToDirection(myHeading: Float, bearingToPeer: Double): String {
        // 相对角度 = 对方方位 - 我的朝向
        var relativeAngle = bearingToPeer - myHeading
        
        // 归一化到 -180° ~ 180° 范围
        while (relativeAngle > 180) relativeAngle -= 360
        while (relativeAngle < -180) relativeAngle += 360
        
        // 转换为 0-360° 范围
        val normalized = (relativeAngle + 360) % 360
        
        // 映射到 8 个方向（以"我"为中心）
        // 0° ± 22.5° = 正前方
        // 45° ± 22.5° = 右前方
        // 90° ± 22.5° = 正右方
        // ...
        val index = ((normalized + 22.5) / 45).toInt() % 8
        return when (index) {
            0 -> "前方"
            1 -> "右前方"
            2 -> "右侧"
            3 -> "右后方"
            4 -> "后方"
            5 -> "左后方"
            6 -> "左侧"
            7 -> "左前方"
            else -> "前方"
        }
    }
    
    /**
     * 计算相对方向文案（备用：如果无法获取朝向，使用正北方向）
     * 
     * @param myLocation 我的位置
     * @param theirLocation 对方位置
     * @param myHeading 我的朝向角（0°=正北，null=使用正北）
     * @return Pair(方向文案, 距离文案)
     */
    fun relativeDistanceDirection(
        myLocation: GeoLocation,
        theirLocation: GeoLocation,
        myHeading: Float?
    ): Pair<String, String> {
        val distance = distanceBetween(myLocation, theirLocation)
        val bearing = bearingTo(myLocation, theirLocation)
        
        val direction = if (myHeading != null) {
            relativeBearingToDirection(myHeading, bearing)
        } else {
            bearingToDirection(bearing)
        }
        
        return Pair(direction, distanceToText(distance))
    }
    
    /**
     * 距离转显示文案
     */
    fun distanceToText(distanceMeters: Double): String {
        return when {
            distanceMeters < 10 -> "%.0f米".format(distanceMeters)
            distanceMeters < 100 -> "%.0f米".format(distanceMeters)
            distanceMeters < 1000 -> "%.0f米".format(distanceMeters)
            else -> "%.1f公里".format(distanceMeters / 1000)
        }
    }
    
    /**
     * 计算并格式化距离方向文案
     * @return 如 "前方 15m" 或 "左后方 2.3公里"
     */
    fun formatDistanceDirection(myLocation: GeoLocation, theirLocation: GeoLocation): String {
        val distance = distanceBetween(myLocation, theirLocation)
        val bearing = bearingTo(myLocation, theirLocation)
        val direction = bearingToDirection(bearing)
        val distanceText = distanceToText(distance)
        return "$direction $distanceText"
    }
}
