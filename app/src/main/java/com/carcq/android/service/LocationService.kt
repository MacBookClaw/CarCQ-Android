package com.carcq.android.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import com.carcq.android.model.GeoLocation
import com.carcq.android.util.AppConstants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 位置服务：GPS 获取 + 位置变化通知
 * GPS bearing 提供移动方向（车速 > 3.6km/h 时可靠）
 */
class LocationService(
    private val context: Context,
    private val scope: CoroutineScope
) {
    companion object {
        private const val TAG = "LocationService"
        private const val MIN_DISTANCE_CHANGE_METERS = 5f  // 最小变化距离（米）
        private const val MAX_UPDATE_INTERVAL_MS = 30_000L  // 最大更新间隔（心跳）
    }

    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    
    private var lastLocation: GeoLocation? = null
    private var lastBroadcastTime = 0L
    private var locationJob: Job? = null
    
    // 位置变化回调
    var onLocationChanged: ((GeoLocation) -> Unit)? = null

    /**
     * 是否有位置权限
     */
    fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
               ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * 启动位置监听
     */
    fun start() {
        if (!hasLocationPermission()) {
            Log.w(TAG, "没有位置权限，无法获取 GPS")
            return
        }

        locationJob?.cancel()
        locationJob = scope.launch(Dispatchers.IO) {
            try {
                startLocationUpdates()
            } catch (e: Exception) {
                Log.e(TAG, "位置监听失败: ${e.message}", e)
            }
        }
    }

    /**
     * 停止位置监听
     */
    fun stop() {
        locationJob?.cancel()
        locationJob = null
        try {
            if (hasLocationPermission()) {
                locationManager.removeUpdates(locationListener)
            }
        } catch (e: Exception) {
            Log.e(TAG, "停止位置监听失败: ${e.message}")
        }
    }

    /**
     * 获取当前位置（同步）
     */
    fun getCurrentLocation(): GeoLocation? {
        if (!hasLocationPermission()) return null
        
        return try {
            val lastKnown = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            
            lastKnown?.let {
                GeoLocation(
                    latitude = it.latitude,
                    longitude = it.longitude,
                    accuracy = it.accuracy,
                    bearing = it.bearing,
                    speed = it.speed,
                    timestamp = it.time
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "获取当前位置失败: ${e.message}")
            null
        }
    }

    private suspend fun startLocationUpdates() {
        if (!hasLocationPermission()) return

        withContext(Dispatchers.Main) {
            // GPS 提供者
            try {
                locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    AppConstants.Location.UPDATE_INTERVAL_MS,
                    AppConstants.Location.MIN_DISTANCE_METERS,
                    locationListener,
                    Looper.getMainLooper()
                )
                Log.i(TAG, "GPS 位置监听已启动")
            } catch (e: Exception) {
                Log.w(TAG, "GPS 提供者不可用: ${e.message}")
            }

            // 网络定位作为 fallback
            try {
                locationManager.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER,
                    AppConstants.Location.UPDATE_INTERVAL_MS,
                    AppConstants.Location.MIN_DISTANCE_METERS,
                    locationListener,
                    Looper.getMainLooper()
                )
                Log.i(TAG, "网络定位监听已启动")
            } catch (e: Exception) {
                Log.w(TAG, "网络定位提供者不可用: ${e.message}")
            }
        }

        // 心跳广播协程：确保即使位置不变也会定期广播
        scope.launch {
            while (isActive) {
                delay(MAX_UPDATE_INTERVAL_MS)
                lastLocation?.let { loc ->
                    val now = System.currentTimeMillis()
                    if (now - lastBroadcastTime >= MAX_UPDATE_INTERVAL_MS) {
                        Log.d(TAG, "位置心跳广播")
                        onLocationChanged?.invoke(loc)
                        lastBroadcastTime = now
                    }
                }
            }
        }
    }

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val newLocation = GeoLocation(
                latitude = location.latitude,
                longitude = location.longitude,
                accuracy = location.accuracy,
                bearing = location.bearing,      // GPS 移动方向（0°=北，90°=东）
                speed = location.speed,           // GPS 速度（m/s）
                timestamp = location.time
            )

            if (newLocation.isBearingReliable) {
                Log.d(TAG, "位置变化: (${newLocation.latitude}, ${newLocation.longitude}), " +
                    "精度 ${newLocation.accuracy}m, 方向 ${newLocation.bearing}°, 速度 ${newLocation.speed}m/s")
            } else {
                Log.d(TAG, "位置变化: (${newLocation.latitude}, ${newLocation.longitude}), " +
                    "精度 ${newLocation.accuracy}m, 方向不可靠(速度太低)")
            }

            val shouldBroadcast = shouldBroadcastLocation(newLocation)
            
            lastLocation = newLocation
            
            if (shouldBroadcast) {
                onLocationChanged?.invoke(newLocation)
                lastBroadcastTime = System.currentTimeMillis()
            }
        }

        override fun onProviderDisabled(provider: String) {
            Log.w(TAG, "定位提供者禁用: $provider")
        }

        override fun onProviderEnabled(provider: String) {
            Log.i(TAG, "定位提供者启用: $provider")
        }
    }

    /**
     * 判断是否需要广播位置
     */
    private fun shouldBroadcastLocation(newLocation: GeoLocation): Boolean {
        val last = lastLocation ?: return true  // 首次获取
        
        // 距离变化超过阈值
        val distance = calculateDistance(last, newLocation)
        if (distance >= MIN_DISTANCE_CHANGE_METERS) {
            Log.d(TAG, "距离变化 ${distance}m >= ${MIN_DISTANCE_CHANGE_METERS}m，需要广播")
            return true
        }
        
        // 超时未广播
        val now = System.currentTimeMillis()
        if (now - lastBroadcastTime >= MAX_UPDATE_INTERVAL_MS) {
            Log.d(TAG, "超时 ${now - lastBroadcastTime}ms >= ${MAX_UPDATE_INTERVAL_MS}ms，需要广播")
            return true
        }
        
        return false
    }

    /**
     * 简单距离计算（Haversine 公式简化版）
     */
    private fun calculateDistance(loc1: GeoLocation, loc2: GeoLocation): Float {
        val lat1 = Math.toRadians(loc1.latitude)
        val lat2 = Math.toRadians(loc2.latitude)
        val lon1 = Math.toRadians(loc1.longitude)
        val lon2 = Math.toRadians(loc2.longitude)

        val dlat = lat2 - lat1
        val dlon = lon2 - lon1

        val sinDlatHalf = kotlin.math.sin(dlat / 2)
        val sinDlonHalf = kotlin.math.sin(dlon / 2)
        val a = sinDlatHalf * sinDlatHalf + kotlin.math.cos(lat1) * kotlin.math.cos(lat2) * sinDlonHalf * sinDlonHalf
        val c = 2 * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt(1 - a))

        return (6_371_000.0 * c).toFloat()
    }
}
