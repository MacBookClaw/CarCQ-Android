# CarCQ 高速车载场景参数优化建议

## 一、当前参数状态分析

### ✅ 已优化（前期已完成）
| 参数 | 当前值 | 状态 |
|------|--------|------|
| STALE_PEER_TIMEOUT_MS (直连) | 5秒 | ✅ 适合高速 |
| STALE_PEER_MULTIHOP_TIMEOUT_MS | 15秒 | ✅ 适合多跳 |
| PEER_CLEANUP_INTERVAL_MS | 3秒 | ✅ 适合高速 |
| FRAGMENT_TIMEOUT_MS | 25秒 | ✅ 适合高速 |
| SCAN_ON/OFF (所有模式) | 10s/1.5s | ⚠️ 未区分模式 |
| MAX_CONNECTIONS (所有模式) | 12 | ⚠️ 可提高 |

---

## 二、需要优化的参数

### 1. ANNOUNCE 广播周期 ⭐⭐⭐⭐⭐
**当前问题：** 固定 5 秒，未考虑车速和邻居数量

**优化建议：**
```kotlin
// AppConstants.kt 新增
object Mesh {
    const val ANNOUNCE_INTERVAL_MS: Long = 5_000L      // 默认5秒
    const val ANNOUNCE_INTERVAL_FAST_MS: Long = 3_000L  // 节点少(<3)时快速发现
    const val ANNOUNCE_INTERVAL_SLOW_MS: Long = 8_000L  // 节点多(>8)时避免风暴
    const val ANNOUNCE_SPEED_THRESHOLD_KMH: Float = 60f // 车速>60km/h触发额外广播
}

// BluetoothMeshService.kt 逻辑
private fun calculateAnnounceInterval(): Long {
    val peerCount = peerManager.getActivePeerCount()
    return when {
        peerCount < 3 -> ANNOUNCE_INTERVAL_FAST_MS   // 快速发现
        peerCount > 8 -> ANNOUNCE_INTERVAL_SLOW_MS   // 避免风暴
        else -> ANNOUNCE_INTERVAL_MS
    }
}

// 额外触发：车速 > 60km/h 时立即广播一次
fun onSpeedChanged(speedKmh: Float) {
    if (speedKmh > ANNOUNCE_SPEED_THRESHOLD_KMH) {
        launch { sendBroadcastAnnounce() }
    }
}
```

**推荐值：**
| 场景 | 间隔 |
|------|------|
| 节点少 (<3) | 3秒 |
| 节点中等 (3-8) | 5秒 |
| 节点多 (>8) | 8秒 |
| 车速 >60km/h | 立即额外广播 |

---

### 2. GPS 位置更新频率 ⭐⭐⭐⭐⭐
**当前问题：** 固定 5 秒更新，车速高时位置滞后

**优化建议：**
```kotlin
// AppConstants.kt 新增
object Location {
    const val UPDATE_INTERVAL_MS: Long = 5_000L      // 常规
    const val UPDATE_INTERVAL_FAST_MS: Long = 2_000L // 高速
    const val UPDATE_INTERVAL_CRUISE_MS: Long = 3_000L // 巡航
    const val SPEED_THRESHOLD_KMH_LOW: Float = 30f
    const val SPEED_THRESHOLD_KMH_HIGH: Float = 60f
    const val MIN_DISTANCE_METERS: Float = 5f
    const val LOCATION_CHANGE_TRIGGER_METERS: Float = 50f  // 位置变化>50m立即广播
}

// LocationService.kt 逻辑
private fun calculateUpdateInterval(speedKmh: Float): Long {
    return when {
        speedKmh > SPEED_THRESHOLD_KMH_HIGH -> UPDATE_INTERVAL_FAST_MS  // 2秒
        speedKmh > SPEED_THRESHOLD_KMH_LOW -> UPDATE_INTERVAL_CRUISE_MS // 3秒
        else -> UPDATE_INTERVAL_MS  // 5秒
    }
}

// 位置变化 > 50m 立即触发广播（不等周期）
if (distanceBetween(lastBroadcastLocation, newLocation) > LOCATION_CHANGE_TRIGGER_METERS) {
    broadcastImmediately = true
}
```

**推荐值：**
| 车速 | 更新间隔 |
|------|----------|
| <30 km/h | 5秒 |
| 30-60 km/h | 3秒 |
| >60 km/h | 2秒 |
| 位置变化 >50m | 立即广播 |

---

### 3. SCAN 扫描模式 ⭐⭐⭐⭐
**当前问题：** 所有 Power 模式使用相同的 10s ON / 1.5s OFF

**优化建议（车载场景，省电不是首要考虑）：**
```kotlin
// AppConstants.kt 修改
object Power {
    // 常规模式 - 车载推荐
    const val SCAN_ON_DURATION_NORMAL_MS: Long = 15_000L  // 15秒扫描（省电）
    const val SCAN_OFF_DURATION_NORMAL_MS: Long = 500L    // 0.5秒间隙

    // 省电模式 - 保持传统
    const val SCAN_ON_DURATION_POWER_SAVE_MS: Long = 8_000L
    const val SCAN_OFF_DURATION_POWER_SAVE_MS: Long = 2_000L

    // 极低功耗 - 长时间停车
    const val SCAN_ON_DURATION_ULTRA_LOW_MS: Long = 5_000L
    const val SCAN_OFF_DURATION_ULTRA_LOW_MS: Long = 5_000L
}
```

**推荐值：**
| 模式 | Scan ON | Scan OFF | 适用场景 |
|------|---------|----------|----------|
| PERFORMANCE | 15s | 0.5s | 车载默认 |
| BALANCED | 10s | 1s | 中等 |
| POWER_SAVER | 8s | 2s | 省电 |
| ULTRA_LOW | 5s | 5s | 极简 |

---

### 4. MAX_CONNECTIONS 并发连接数 ⭐⭐⭐⭐
**当前问题：** 固定 12，高速公路场景可能不够

**优化建议：**
```kotlin
// AppConstants.kt 修改
object Power {
    const val MAX_CONNECTIONS_NORMAL: Int = 15      // 高速公路
    const val MAX_CONNECTIONS_POWER_SAVE: Int = 12  // 城市
    const val MAX_CONNECTIONS_ULTRA_LOW: Int = 8    // 极简
}

// PowerManager.kt 逻辑调整
// 高速公路场景（车速>80km/h）自动提升到 15 连接
```

**推荐值：**
| 场景 | 最大连接数 |
|------|-----------|
| 高速公路 | 15 |
| 城市道路 | 12 |
| 省电模式 | 8 |

---

### 5. RSSI 滑动窗口平滑 ⭐⭐⭐
**当前问题：** 使用瞬时值，高速移动时波动大

**优化建议：**
```kotlin
// PeerManager.kt 修改
class PeerManager {
    // RSSI 滑动窗口配置
    private val rssiWindowSize = 5
    private val peerRSSIHistory = ConcurrentHashMap<String, ArrayDeque<Int>>()
    
    fun updatePeerRSSI(peerID: String, rssi: Int) {
        val history = peerRSSIHistory.getOrPut(peerID) { ArrayDeque(rssiWindowSize) }
        synchronized(history) {
            history.addLast(rssi)
            if (history.size > rssiWindowSize) history.removeFirst()
        }
        // 存储滑动窗口均值
        val avgRssi = history.average().toInt()
        peerRSSI[peerID] = avgRssi
    }
}
```

**推荐值：**
- 窗口大小：5 个样本
- 更新间隔：1 秒（保持）

---

### 6. PowerMode 动态切换 ⭐⭐⭐
**当前问题：** 固定 PERFORMANCE 模式，不动态调整

**优化建议：**
```kotlin
// PowerManager.kt 新增逻辑
enum class DriveScenario {
    HIGHWAY,    // 高速
    CITY,       // 城市
    PARKING     // 停车
}

private fun determinePowerMode(): PowerMode {
    return when (currentScenario) {
        DriveScenario.HIGHWAY -> PowerMode.PERFORMANCE
        DriveScenario.CITY -> PowerMode.BALANCED
        DriveScenario.PARKING -> PowerMode.POWER_SAVER
    }
}

// 根据车速自动切换场景
fun onLocationChanged(location: Location) {
    val speedKmh = location.speed * 3.6f
    currentScenario = when {
        speedKmh > 80 -> DriveScenario.HIGHWAY
        speedKmh > 0 -> DriveScenario.CITY
        else -> DriveScenario.PARKING
    }
    updatePowerMode()
}
```

---

## 三、优化参数汇总表

### 新增/修改的 AppConstants.kt 参数
```kotlin
object AppConstants {
    // ===== 新增：ANNOUNCE 广播自适应 =====
    object Mesh {
        // ... 现有参数 ...
        
        // 新增：ANNOUNCE 自适应参数
        const val ANNOUNCE_INTERVAL_MS: Long = 5_000L
        const val ANNOUNCE_INTERVAL_FAST_MS: Long = 3_000L
        const val ANNOUNCE_INTERVAL_SLOW_MS: Long = 8_000L
        const val ANNOUNCE_SPEED_THRESHOLD_KMH: Float = 60f
    }
    
    // ===== 修改：Location GPS 自适应 =====
    object Location {
        const val UPDATE_INTERVAL_MS: Long = 5_000L
        const val UPDATE_INTERVAL_FAST_MS: Long = 2_000L   // 新增
        const val UPDATE_INTERVAL_CRUISE_MS: Long = 3_000L // 新增
        const val SPEED_THRESHOLD_KMH_LOW: Float = 30f     // 新增
        const val SPEED_THRESHOLD_KMH_HIGH: Float = 60f    // 新增
        const val LOCATION_CHANGE_TRIGGER_METERS: Float = 50f // 新增
    }
    
    // ===== 修改：Power SCAN 模式 =====
    object Power {
        const val SCAN_ON_DURATION_NORMAL_MS: Long = 15_000L  // 15秒（省电）
        const val SCAN_OFF_DURATION_NORMAL_MS: Long = 500L     // 0.5秒
        const val SCAN_ON_DURATION_POWER_SAVE_MS: Long = 8_000L
        const val SCAN_OFF_DURATION_POWER_SAVE_MS: Long = 2_000L
        
        const val MAX_CONNECTIONS_NORMAL: Int = 15  // 高速公路 12→15
    }
}
```

---

## 四、优先级建议

| 优先级 | 优化项 | 预期收益 |
|--------|--------|----------|
| P0 | ANNOUNCE 自适应广播 | 快速发现/避免风暴 |
| P0 | GPS 位置自适应 | 高速位置实时性 |
| P1 | SCAN 模式优化 | 平衡发现与功耗 |
| P1 | MAX_CONNECTIONS 提升 | 支持更多邻居 |
| P2 | RSSI 滑动窗口 | 信号稳定性 |
| P2 | PowerMode 动态切换 | 智能场景适配 |

---

## 五、实施建议

1. **分阶段实施：** 先实现 P0 优先级项（ANNOUNCE + GPS 自适应）
2. **测试场景：** 城市道路（30-60km/h）、高速公路（80-120km/h）
3. **监控指标：** 组成员发现延迟、位置更新延迟、语音传输成功率

是否需要我直接修改代码实现这些优化？
