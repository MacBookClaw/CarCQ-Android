# CarCQ 车载对讲机技术设计文档

**文档版本：** 1.0  
**日期：** 2026-04-16  
**项目：** CarCQ-Android  
**范围：** 核心业务功能的技术实现详解

---

## 一、系统概述

### 1.1 设计目标

CarCQ 是一款基于 BLE Mesh 的车载对讲机应用，旨在为车队出行提供无需依赖移动网络的实时语音通信能力。

**核心设计目标：**
1. **低延迟语音通信** — 端到端延迟 < 500ms
2. **自组织网络** — 无需中心节点，设备间自动组网
3. **多跳中继** — 扩展通信范围，支持远距离车队
4. **低功耗运行** — 车载常电场景优化
5. **极小 APK** — Release 仅 3.5MB，便于分发

### 1.2 技术选型

| 层级 | 技术选型 | 理由 |
|------|----------|------|
| 传输层 | BLE 5.0 (GATT) | 手机标配，无需额外硬件 |
| 网络层 | BLE Mesh (Gossip) | 无中心、自组织、多跳 |
| 加密层 | Noise Protocol | 轻量级端到端加密 |
| 语音编码 | AAC (16kHz/8kbps) | BLE 友好，文件小 |
| UI 层 | Jetpack Compose | 声明式 UI，现代 Android |
| 状态管理 | StateFlow | 响应式，生命周期感知 |

---

## 二、整体架构

### 2.1 分层架构

```
┌─────────────────────────────────────────────────────────────────────┐
│                           应用层 (App Layer)                        │
│  ┌─────────────┐  ┌─────────────┐  ┌─────────────┐               │
│  │ 主界面 UI   │  │  引导流程   │  │ 设置页面   │               │
│  │ (Compose)  │  │  (Onboard)  │  │ (Settings) │               │
│  └──────┬──────┘  └──────┬──────┘  └──────┬──────┘               │
└─────────┼─────────────────┼─────────────────┼───────────────────────┘
          │                 │                 │
          ▼                 ▼                 ▼
┌─────────────────────────────────────────────────────────────────────┐
│                      状态管理层 (State Layer)                       │
│  ┌─────────────────────────────────────────────────────────────┐   │
│  │                    CarCqViewModel                           │   │
│  │  - PTT 状态机 (Idle/Recording/Playing/Cooldown)           │   │
│  │  - 播放队列管理                                            │   │
│  │  - 成员列表状态                                            │   │
│  │  - 录音/播放控制                                           │   │
│  └─────────────────────────────────────────────────────────────┘   │
└──────────────────────────────┬────────────────────────────────────┘
                               │
                               ▼
┌─────────────────────────────────────────────────────────────────────┐
│                      业务服务层 (Service Layer)                     │
│  ┌──────────────────┐  ┌──────────────────┐  ┌────────────────┐  │
│  │ BluetoothMesh    │  │   Location       │  │    Voice       │  │
│  │   Service        │  │   Service        │  │   Recorder     │  │
│  │ - GATT Server   │  │ - GPS 获取       │  │ - 录音控制     │  │
│  │ - GATT Client   │  │ - 位置广播       │  │ - 编码参数     │  │
│  │ - 包广播/中继   │  │ - 距离计算       │  │ - 振幅采集     │  │
│  └──────────────────┘  └──────────────────┘  └────────────────┘  │
└──────────────────────────────┬────────────────────────────────────┘
                               │
                               ▼
┌─────────────────────────────────────────────────────────────────────┐
│                      协议层 (Protocol Layer)                        │
│  ┌──────────────────┐  ┌──────────────────┐  ┌────────────────┐  │
│  │  BinaryProtocol │  │ PacketProcessor  │  │    Noise       │  │
│  │ - 包格式定义     │  │ - 包路由处理     │  │  Encryption   │  │
│  │ - 编解码实现     │  │ - 分片重组       │  │ - 密钥交换    │  │
│  │ - TLV 编码      │  │ - TTL 中继       │  │ - 消息加密    │  │
│  └──────────────────┘  └──────────────────┘  └────────────────┘  │
└──────────────────────────────┬────────────────────────────────────┘
                               │
                               ▼
┌─────────────────────────────────────────────────────────────────────┐
│                      传输层 (Transport Layer)                       │
│  ┌──────────────────┐  ┌──────────────────┐                       │
│  │ BluetoothGatt   │  │   Android BLE   │                       │
│  │ ServerManager   │  │      API         │                       │
│  │ - 特征值读写    │  │ - 扫描/连接      │                       │
│  │ - 通知回调      │  │ - 广播/订阅      │                       │
│  └──────────────────┘  └──────────────────┘                       │
└─────────────────────────────────────────────────────────────────────┘
```

### 2.2 模块职责

| 模块 | 职责 | 关键类 |
|------|------|--------|
| CarCqViewModel | PTT 状态管理、播放队列 | PttState, VoiceMessage |
| BluetoothMeshService | BLE Mesh 网络核心 | GATT Server/Client, 包广播 |
| VoiceRecorder | 录音控制 | MediaRecorder, AAC 编码 |
| LocationService | GPS 获取与广播 | LocationManager |
| BinaryProtocol | 二进制协议编解码 | CarCqPacket, MessageType |
| PacketProcessor | 包处理与路由 | TTL 中继, 分片重组 |
| NoiseEncryption | 端到端加密 | Noise_XX 握手 |

---

## 三、核心模块设计

### 3.1 PTT 对讲模块

#### 3.1.1 状态机设计

PTT 对讲模块的核心是一个有限状态机（FSM），管理四种状态：

```
┌─────────────────────────────────────────────────────────────────────┐
│                        PTT 状态机                                   │
├─────────────────────────────────────────────────────────────────────┤
│                                                                     │
│    ┌────────┐   按下 PTT    ┌────────────┐   松开 PTT   ┌────────┐ │
│    │  Idle │ ────────────► │ Recording  │ ──────────► │  Idle  │ │
│    │ 空闲  │               │   录音中   │             │  空闲  │ │
│    └───┬────┘               └──────┬─────┘             └───┬────┘ │
│        │                            │                      │       │
│        │ 收到语音                    │                      │       │
│        │ (入队)                     │                      │       │
│        ▼                            │                      │       │
│    ┌────────┐   播放完成   ┌──────┴──────┐               │       │
│    │ Playing│ ◄───────────│    队列     │               │       │
│    │ 播放中 │             │   有消息    │               │       │
│    └───┬────┘             └─────────────┘               │       │
│        │                                                  │       │
│        │ 15秒超时                                        │       │
│        ▼                                                  │       │
│    ┌─────────────┐     2秒冷却结束     ┌────────────┐   │       │
│    │  Cooldown   │ ─────────────────► │   Idle     │◄──┘       │
│    │   冷却中    │                     │   空闲     │           │
│    └─────────────┘                     └────────────┘           │
│                                                                     │
└─────────────────────────────────────────────────────────────────────┘
```

**状态定义：**

```kotlin
sealed class PttState {
    // 空闲状态：可按下 PTT
    object Idle : PttState()
    
    // 录音中：锁定 PTT，麦克风采集中
    object Recording : PttState()
    
    // 播放中：锁定 PTT，音频播放中
    object Playing : PttState()
    
    // 冷却中：超时发送后锁定 PTT，倒计时恢复
    data class Cooldown(val remainingSeconds: Int) : PttState()
}
```

#### 3.1.2 状态转换逻辑

**按下 PTT (onPttDown)：**

```kotlin
fun onPttDown() {
    // 只有 Idle 状态才能开始录音
    if (_pttState.value != PttState.Idle) {
        Log.w(TAG, "PTT 被忽略，状态: ${_pttState.value}")
        return
    }
    
    // 1. 状态切换到录音中
    _pttState.value = PttState.Recording
    _recordingRemainingSeconds.value = 15
    
    // 2. 播放启麦提示音（ToneGenerator）
    toneGenerator.startTone(Tone.TONE_PROP_BEEP, 150)
    
    // 3. 延迟 150ms 后开始录音（避免 beep 被录入）
    handler.postDelayed({
        val file = voiceRecorder.start()
        _currentRecordingFile.value = file
    }, 150)
    
    // 4. 启动 1 秒循环定时器（倒计时）
    startRecordingCountdown()
}
```

**松开 PTT (onPttUp)：**

```kotlin
fun onPttUp() {
    if (_pttState.value != PttState.Recording) return
    
    // 1. 停止录音
    val file = voiceRecorder.stop()
    
    // 2. 发送语音
    if (file != null && file.exists()) {
        sendVoiceMessage(file)
    }
    
    // 3. 清理录音状态
    stopRecordingCountdown()
    _currentRecordingFile.value = null
    
    // 4. 恢复空闲
    _pttState.value = PttState.Idle
}
```

**15 秒超时处理：**

```kotlin
private fun onRecordingTimeout() {
    // 1. 停止录音（不等待松手）
    val file = voiceRecorder.stop()
    
    // 2. 立即发送语音
    if (file != null && file.exists()) {
        sendVoiceMessage(file)
    }
    
    // 3. 进入冷却状态
    enterCooldown(startCountdown = true)
}

private fun enterCooldown(startCountdown: Boolean) {
    _pttState.value = PttState.Cooldown(2)
    _currentRecordingFile.value = null
    stopRecordingCountdown()
    
    if (startCountdown) {
        startCooldownCountdown()
    }
}
```

#### 3.1.3 播放队列设计

**为什么需要队列？**

在多跳网络环境中，语音包的到达时间不可预测。当用户在录音或播放时收到新语音，需要一个队列来管理待播放的消息。

**队列数据结构：**

```kotlin
// 等待播放的语音消息队列
private val playbackQueue = MutableStateFlow<List<VoiceMessage>>(emptyList())

// 当前正在播放的消息
private var currentPlayingMessage: VoiceMessage? = null

// 待播放数量（UI 角标显示）
val pendingVoiceCount: StateFlow<Int> = playbackQueue.map { it.size }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)
```

**入队策略：**

```kotlin
private fun handleIncomingVoice(message: VoiceMessage) {
    when (val state = _pttState.value) {
        is PttState.Idle -> {
            // 空闲状态：直接播放
            playNext(message)
        }
        is PttState.Recording -> {
            // 录音中：静默入队，不中断录音
            addToQueue(message)
            Log.i(TAG, "录音中收到语音，静默入队")
        }
        is PttState.Playing -> {
            // 播放中：入队排队
            addToQueue(message)
            Log.i(TAG, "播放中收到语音，入队排队")
        }
        is PttState.Cooldown -> {
            // 冷却中：入队排队
            addToQueue(message)
            Log.i(TAG, "冷却中收到语音，入队排队")
        }
    }
}
```

**消费策略：**

```kotlin
private fun finishPlayback() {
    // 1. 播放完成，保留文件，通知 VoiceStorageManager 检查超量
    currentPlayingMessage?.let { msg ->
        Log.d(TAG, "✅ 播放完成，保留语音文件: ${msg.filePath}")
        VoiceStorageManager.onPlaybackCompleted()
    }
    currentPlayingMessage = null
    
    // 2. 释放 MediaPlayer
    mediaPlayer?.release()
    mediaPlayer = null
    
    // 3. 消费队列
    drainPlaybackQueue()
}

private fun drainPlaybackQueue() {
    val queue = playbackQueue.value
    if (queue.isNotEmpty()) {
        // 取出队首消息播放
        val nextMessage = queue.first()
        playbackQueue.value = queue.drop(1)
        playNext(nextMessage)
    } else {
        // 队列空，恢复空闲
        _pttState.value = PttState.Idle
    }
}
```

**关键设计决策：**

1. **只排队不抢占** — 录音中收到语音不中断录音，播放中收到语音不抢占播放
2. **原因** — 多跳网络延迟不可预测，远处设备不知道本地正在说话，抢占会导致误杀
3. **播放完保留文件** — VoiceStorageManager 管理，接收(.aac)和录音(.m4a)各保留200条，超量删最旧180条

---

### 3.2 BLE Mesh 网络模块

#### 3.2.1 GATT 双角色架构

CarCQ 使用 BLE GATT 的双角色模式实现 Mesh 功能：

```
┌─────────────────────────────────────────────────────────────────────┐
│                    GATT Dual-Role 架构                              │
├─────────────────────────────────────────────────────────────────────┤
│                                                                     │
│   设备 A                          设备 B                            │
│  ┌──────────┐                   ┌──────────┐                        │
│  │ Central  │ ◄──────────────► │Peripheral│                       │
│  │ (扫描/   │    BLE 连接      │ (广播/   │                        │
│  │  连接)   │                   │  服务)   │                        │
│  └────┬─────┘                   └────┬─────┘                        │
│       │                              │                               │
│       │  同时也是                   同时也是                         │
│       ▼                              ▼                               │
│  ┌──────────┐                   ┌──────────┐                        │
│  │Peripheral│ ◄──────────────► │ Central  │                        │
│  │ (广播/   │    双向通信       │ (扫描/   │                        │
│  │  服务)   │                   │  连接)   │                        │
│  └──────────┘                   └──────────┘                        │
│                                                                     │
│  ✓ 每台设备既是客户端又是服务器                                   │
│  ✓ 支持双向通信                                                   │
│  ✓ 无中心节点，去中心化                                           │
│                                                                     │
└─────────────────────────────────────────────────────────────────────┘
```

**GATT 服务定义：**

```kotlin
// Mesh 服务 UUID
val MESH_SERVICE_UUID: UUID = UUID.fromString("0000FFE0-0000-1000-8000-00805F9B34FB")

// 特征值 UUID
val MESH_CHARACTERISTIC_UUID: UUID = UUID.fromString("0000FFE1-0000-1000-8000-00805F9B34FB")
val LOCATION_CHARACTERISTIC_UUID: UUID = UUID.fromString("0000FFE2-0000-1000-8000-00805F9B34FB")
```

#### 3.2.2 包广播机制

**发送流程：**

```kotlin
// BluetoothPacketBroadcaster.kt
suspend fun broadcast(data: ByteArray) {
    // 分片
    val fragments = fragment(data)
    
    for (fragment in fragments) {
        // 回调驱动发送（等 BLE 回调确认后再发下一片）
        notifyDeviceAndWait(fragment)
    }
}

// 回调驱动版本（v1.2 修复）
private val writeSemaphore = Semaphore(1)

suspend fun notifyDeviceAndWait(fragment: ByteArray): Boolean {
    writeSemaphore.acquire()
    return suspendCancellableCoroutine { cont ->
        pendingNotifications.add(PendingNotification(cont, fragment))
        
        // 发送通知
        gattServerManager.notifyCharacteristic(fragment)
        
        // onNotificationSent 回调触发 resume()
        cont.invokeOnCancellation {
            pendingNotifications.clear()
            writeSemaphore.release()
        }
    }
}
```

**原方案 vs 修复方案：**

| 方案 | 实现 | 问题 |
|------|------|------|
| **原方案** | delay(20) 盲发 | 分片丢失率高 |
| **修复方案** | 等回调确认后发下一片 | 可靠，但稍慢 |

#### 3.2.3 包中继（多跳转发）

**中继逻辑：**

```kotlin
// PacketRelayManager.kt
suspend fun handlePacketRelay(routed: RoutedPacket) {
    val packet = routed.packet
    
    // 1. 检查是否发给自己
    if (isPacketAddressedToMe(packet)) {
        Log.d(TAG, "包是发给自己的，不转发")
        return
    }
    
    // 2. 检查 TTL
    if (packet.ttl <= 0u) {
        Log.d(TAG, "TTL=0，不转发")
        return
    }
    
    // 3. TTL 递减
    packet.ttl = (packet.ttl - 1u).toUByte()
    Log.d(TAG, "转发包，TTL: ${packet.ttl}")
    
    // 4. 广播给其他设备
    delegate?.relayPacket(routed)
}
```

**TTL 计算跳数：**

```kotlin
// 发送时 TTL = 3（v1.3）
const val MESSAGE_TTL_HOPS: UInt = 3u

// 接收时计算跳数
fun calculateHopCount(receivedTTL: UByte): Int {
    return MESSAGE_TTL_HOPS - receivedTTL
}

// 例如：
// 发送时 TTL = 3
// 直连设备收到：TTL = 3，hopCount = 3 - 3 = 0（直连）
// 一跳中继后收到：TTL = 2，hopCount = 3 - 2 = 1（1跳）
// 两跳中继后收到：TTL = 1，hopCount = 3 - 1 = 2（2跳）
```

#### 3.2.4 节点发现与维护

**节点宣告（ANNOUNCE）：**

```kotlin
// 周期性广播节点信息
private fun broadcastAnnounce() {
    val announce = IdentityAnnouncement(
        peerId = myPeerId,
        nickname = myNickname,
        publicKey = myPublicKey,
        channel = currentChannel,
        timestamp = System.currentTimeMillis()
    )
    
    val data = BinaryProtocol.encode(
        CarCqPacket(
            type = MessageType.ANNOUNCE,
            ttl = MESSAGE_TTL_HOPS,
            payload = announce.toBytes()
        )
    )
    
    broadcast(data)
}

// 周期性：每 5 秒广播一次
```

**节点超时清理：**

```kotlin
// STALE_PEER_TIMEOUT_MS = 5000L (v1.3 优化)
private fun cleanupStalePeers() {
    val now = System.currentTimeMillis()
    val stalePeers = connectedPeers.filter { peer ->
        (now - peer.lastSeenAt) > STALE_PEER_TIMEOUT_MS
    }
    
    stalePeers.forEach { peer ->
        Log.i(TAG, "🗑️ 清理超时节点: ${peer.nickname}")
        removePeer(peer.peerId)
    }
}
```

---

### 3.3 语音模块

#### 3.3.1 录音设计

**录音参数：**

| 参数 | 值 | 说明 |
|------|-----|------|
| AudioSource | VOICE_COMMUNICATION | 平台级降噪 |
| OutputFormat | MPEG_4 | 容器格式 |
| AudioEncoder | AAC | 编码器 |
| SampleRate | 16000 Hz | 采样率 |
| BitRate | 8000 bps | 码率（v1.2 优化）|
| Channels | 1 | 单声道 |

**为什么选择这些参数？**

1. **VOICE_COMMUNICATION** — 利用手机 DSP 进行降噪，不需要高码率
2. **8kbps** — 节省流量，15 秒语音约 15KB，BLE Mesh 友好
3. **16kHz** — 人声频率范围足够，兼顾文件大小

**录音文件大小参考：**

| 时长 | 16kbps | 8kbps |
|------|--------|-------|
| 5 秒 | ~10KB | ~5KB |
| 10 秒 | ~20KB | ~10KB |
| 15 秒 | ~30KB | ~15KB |

**录音实现：**

```kotlin
class VoiceRecorder(private val context: Context) {
    
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    
    fun start(): File? {
        // 创建录音文件
        val dir = File(context.cacheDir, "voice")
        dir.mkdirs()
        outputFile = File(dir, "voice_${System.currentTimeMillis()}.m4a")
        
        recorder = MediaRecorder(context).apply {
            setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioChannels(1)
            setAudioSamplingRate(16000)
            setAudioEncodingBitRate(8000)
            setOutputFile(outputFile!!.absolutePath)
            prepare()
            start()
        }
        
        return outputFile
    }
    
    fun stop(): File? {
        recorder?.apply {
            stop()
            release()
        }
        recorder = null
        return outputFile
    }
    
    fun getAmplitude(): Int {
        return recorder?.maxAmplitude ?: 0
    }
}
```

#### 3.3.2 播放设计

**播放配置：**

```kotlin
private fun setupMediaPlayer(filePath: String) {
    mediaPlayer = MediaPlayer().apply {
        // 1. 设置音频属性：外放
        audioManager.isSpeakerphoneOn = true
        audioManager.setVolume(1.0f, 1.0f)
        
        // 2. 音频属性：媒体音量
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        setAudioAttributes(audioAttributes)
        
        // 3. 数据源
        setDataSource(filePath)
        
        // 4. 播放完成回调
        setOnCompletionListener {
            Log.i(TAG, "▶ 播放完成")
            finishPlayback()
        }
        
        // 5. 准备并播放
        prepare()
        start()
    }
}
```

**为什么用 USAGE_MEDIA 而不是 USAGE_VOICE_COMMUNICATION？**

- **USAGE_VOICE_COMMUNICATION** — 输出到听筒，适用于通话
- **USAGE_MEDIA** — 输出到扬声器，适用于车载外放场景
- 车载场景需要外放，所以选择 USAGE_MEDIA + SpeakerphoneOn=true

#### 3.3.3 波形指示器设计

**v1.2 扫描动画：**

```kotlin
@Composable
fun WaveformIndicator(
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    val composition = rememberRipple()
    var scanPosition by remember { mutableIntStateOf(0) }
    
    // 扫描动画：80ms/格
    LaunchedEffect(isActive) {
        if (isActive) {
            while (true) {
                delay(80)
                scanPosition = (scanPosition + 1) % 10  // 0-4→5-9→0
            }
        } else {
            scanPosition = 0
        }
    }
    
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        repeat(5) { index ->
            val isLit = isActive && when {
                scanPosition < 5 -> index == scanPosition
                else -> index == (9 - scanPosition)
            }
            
            Box(
                modifier = Modifier
                    .size(width = 8.dp, height = 32.dp)
                    .background(
                        color = if (isLit) Color(0xFF00FF00)  // 荧光绿
                                else Color(0xFF00FF00).copy(alpha = 0.3f),  // 50% 透明度
                        shape = RoundedCornerShape(2.dp)
                    )
            )
        }
    }
}
```

---

### 3.4 位置服务模块

#### 3.4.1 GPS 获取

**配置：**

```kotlin
locationManager.requestLocationUpdates(
    LocationManager.GPS_PROVIDER,
    minTime = 5000L,      // 5 秒更新间隔
    minDistance = 5f,     // 5 米最小变化
    listener = locationListener
)
```

#### 3.4.2 距离计算算法

**Haversine 公式：**

```kotlin
// GeoUtils.kt
private const val EARTH_RADIUS_METERS = 6_371_000.0

fun distanceBetween(loc1: GeoLocation, loc2: GeoLocation): Double {
    val lat1 = Math.toRadians(loc1.latitude)
    val lat2 = Math.toRadians(loc2.latitude)
    val deltaLat = Math.toRadians(loc2.latitude - loc1.latitude)
    val deltaLon = Math.toRadians(loc2.longitude - loc1.longitude)
    
    // Haversine 公式
    val a = sin(deltaLat / 2).pow(2) + 
            cos(lat1) * cos(lat2) * sin(deltaLon / 2).pow(2)
    val c = 2 * atan2(sqrt(a), sqrt(1 - a))
    
    return EARTH_RADIUS_METERS * c
}
```

**算法原理：**

Haversine 公式用于计算地球表面两点之间的大圆距离，精度在大多数场景下足够使用。

```
        ┌─────────────────────────────┐
        │          北极               │
        │            │                │
        │            │ Δlat           │
        │            │                │
        │  ●─────────┼────────●       │
        │  (lat1,   │   (lat2,       │
        │  lon1)    │    lon2)        │
        │            │                │
        │            │ Δlon           │
        │            │                │
        └─────────────────────────────┘
```

#### 3.4.3 方位角计算

**GPS Bearing 相对方向（v1.3 改进）：**

方向显示基于**车辆行驶方向**而非地理正北。当车速 > 3.6km/h 时，使用 GPS `Location.getBearing()` 获取移动方向；停车时自动回退到正北。

**地理方位角：**

```kotlin
fun bearingTo(from: GeoLocation, to: GeoLocation): Double {
    val lat1 = Math.toRadians(from.latitude)
    val lat2 = Math.toRadians(to.latitude)
    val deltaLon = Math.toRadians(to.longitude - from.longitude)
    
    val y = sin(deltaLon) * cos(lat2)
    val x = cos(lat1) * sin(lat2) - 
            sin(lat1) * cos(lat2) * cos(deltaLon)
    
    val bearingRad = atan2(y, x)
    var bearingDeg = Math.toDegrees(bearingRad)
    
    // 归一化到 0-360
    if (bearingDeg < 0) bearingDeg += 360.0
    
    return bearingDeg  // 0° = 正北，90° = 正东
}
```

**相对方向计算（v1.3）：**

```kotlin
fun relativeDistanceDirection(
    myLoc: GeoLocation, 
    theirLoc: GeoLocation, 
    myHeading: Float?  // GPS bearing，null 时回退正北
): Pair<String, String> {
    val geoBearing = bearingTo(myLoc, theirLoc)
    // 减去行驶方向得到相对方位
    val relativeBearing = if (myHeading != null) {
        ((geoBearing - myHeading) + 360.0) % 360.0
    } else {
        geoBearing  // 回退正北
    }
    val direction = bearingToDirection(relativeBearing)
    val distance = formatDistance(distanceBetween(myLoc, theirLoc))
    return Pair(direction, distance)
}
```

**方向映射：**

```kotlin
fun bearingToDirection(bearing: Double): String {
    // 将 0-360° 分为 8 个区间
    val normalized = ((bearing + 22.5) % 360).toInt()
    return when (normalized / 45) {
        0 -> "前方"      // 337.5° - 22.5°
        1 -> "右前方"    // 22.5° - 67.5°
        2 -> "右侧"      // 67.5° - 112.5°
        3 -> "右后方"    // 112.5° - 157.5°
        4 -> "后方"      // 157.5° - 202.5°
        5 -> "左后方"    // 202.5° - 247.5°
        6 -> "左侧"      // 247.5° - 292.5°
        7 -> "左前方"    // 292.5° - 337.5°
        else -> "前方"
    }
}
```

**方向箭头旋转：**

```kotlin
@Composable
fun DirectionArrow(direction: String) {
    val rotation = when (direction) {
        "前方" -> 0f
        "右前方" -> 45f
        "右侧" -> 90f
        "右后方" -> 135f
        "后方" -> 180f
        "左后方" -> 225f
        "左侧" -> 270f
        "左前方" -> 315f
        else -> 0f
    }
    
    Canvas(modifier = Modifier.graphicsLayer { rotationZ = rotation }) {
        // 绘制箭头
    }
}
```

---

### 3.5 协议设计

#### 3.5.1 包格式

```
┌─────────────────────────────────────────────────────────────────────┐
│                         包结构 (13+ bytes)                         │
├─────────────────────────────────────────────────────────────────────┤
│  Offset  │ Field         │ Type   │ Description                     │
├──────────┼───────────────┼────────┼─────────────────────────────────┤
│  0       │ Version       │ uint8  │ 协议版本 (0x01)                 │
│  1       │ Type          │ uint8  │ 消息类型                        │
│  2       │ TTL           │ uint8  │ 剩余跳数                        │
│  3-10    │ Timestamp    │ uint64 │ 时间戳 (毫秒)                   │
│  11      │ Flags        │ uint8  │ 标志位                          │
│  12-13   │ PayloadLen   │ uint16 │ 载荷长度                        │
├──────────┼───────────────┼────────┼─────────────────────────────────┤
│  14-21   │ SenderID     │ uint64 │ 发送者 ID                       │
│  22-29   │ RecipientID  │ uint64 │ 接收者 ID (if hasRecipient)    │
├──────────┼───────────────┼────────┼─────────────────────────────────┤
│  30+     │ Payload      │ bytes  │ 载荷数据                        │
│  ...     │ Signature    │ bytes  │ 签名 (if hasSignature)         │
└─────────────────────────────────────────────────────────────────────┘
```

**Flags 位域：**

```kotlin
object PacketFlags {
    const val HAS_RECIPIENT = 0x01  // 有目标地址
    const val HAS_SIGNATURE = 0x02  // 有签名
    const val IS_COMPRESSED = 0x04  // 是否压缩
}
```

#### 3.5.2 消息类型

```kotlin
enum class MessageType(val value: UByte) {
    ANNOUNCE(0x01u),           // 节点宣告（发现）
    MESSAGE(0x02u),            // 文本消息
    LEAVE(0x03u),              // 离开通知
    CHANNEL(0x05u),            // 频道信息
    
    NOISE_HANDSHAKE(0x10u),    // Noise 握手
    NOISE_ENCRYPTED(0x11u),    // Noise 加密消息
    
    FRAGMENT(0x20u),           // 分片
    REQUEST_SYNC(0x21u),       // 同步请求
    FILE_TRANSFER(0x22u),      // 文件传输（语音）
    LOCATION_UPDATE(0x23u);    // 位置更新
}
```

#### 3.5.3 分片机制

**分片阈值：**

```kotlin
object Fragmentation {
    const val FRAGMENT_SIZE_THRESHOLD = 512   // 超过此大小分片
    const val MAX_FRAGMENT_SIZE = 469        // 最大单片大小（留余量）
    const val FRAGMENT_TIMEOUT_MS = 25000L   // 重组超时 (v1.3)
}
```

**分片算法：**

```kotlin
fun fragment(data: ByteArray): List<ByteArray> {
    if (data.size <= FRAGMENT_SIZE_THRESHOLD) {
        return listOf(data)
    }
    
    val fragments = mutableListOf<ByteArray>()
    var offset = 0
    var fragmentId = 0
    
    while (offset < data.size) {
        val length = minOf(MAX_FRAGMENT_SIZE, data.size - offset)
        val fragment = data.copyOfRange(offset, offset + length)
        
        // 添加分片头
        val fragmentHeader = FragmentHeader(
            originalSize = data.size,
            fragmentId = fragmentId,
            totalFragments = (data.size + MAX_FRAGMENT_SIZE - 1) / MAX_FRAGMENT_SIZE,
            offset = offset
        )
        
        fragments.add(fragmentHeader.toBytes() + fragment)
        
        offset += length
        fragmentId++
    }
    
    return fragments
}
```

**重组算法：**

```kotlin
class FragmentReassembler {
    private val buffers = mutableMapOf<Int, FragmentsBuffer>()
    
    fun addFragment(header: FragmentHeader, data: ByteArray): ByteArray? {
        val buffer = buffers.getOrPut(header.fragmentId) {
            FragmentsBuffer(header.totalFragments, header.originalSize)
        }
        
        buffer.put(header.offset, data)
        
        // 检查是否收齐所有分片
        if (buffer.isComplete()) {
            buffers.remove(header.fragmentId)
            return buffer.merge()
        }
        
        return null  // 未收齐
    }
}
```

---

### 3.6 加密模块

#### 3.6.1 Noise 协议

CarCQ 使用 Noise Protocol Framework 的 XX 模式进行端到端加密：

```
┌─────────────────────────────────────────────────────────────────────┐
│                    Noise_XX 握手流程                                │
├─────────────────────────────────────────────────────────────────────┤
│                                                                     │
│   发起者 (A)                              响应者 (B)               │
│   ─────────                              ──────────                │
│                                                                     │
│   1. 生成临时密钥对 (es, ek)                                      │
│   2. 发送 ek (未加密)                                              │
│   ─────────────────────────────────────────────────────────────►   │
│                                                                     │
│                                            3. 生成临时密钥对        │
│                                            4. 计算共享密钥          │
│                                            5. 发送 ek + 加密的静态公钥│
│   ◄────────────────────────────────────────────────────────────   │
│                                                                     │
│   6. 计算共享密钥                                                  │
│   7. 发送加密的静态公钥                                            │
│   ─────────────────────────────────────────────────────────────►   │
│                                                                     │
│                                            8. 验证完成              │
│                                            9. 发送加密确认          │
│   ◄────────────────────────────────────────────────────────────   │
│                                                                     │
│  10. 验证完成                                                      │
│                                                                     │
│  ✓ 双方获得相同的会话密钥                                          │
│  ✓ 后续消息用 ChaCha20-Poly1305 加密                              │
│                                                                     │
└─────────────────────────────────────────────────────────────────────┘
```

**为什么选 Noise_XX？**

1. **简单** — 仅需一次性握手，后续消息加密
2. **前向安全** — 临时密钥保护静态密钥
3. **高效** — 使用 ChaCha20-Poly1305（快速且安全）
4. **标准** — 被 WireGuard、WhatsApp 等广泛使用

#### 3.6.2 消息加密

```kotlin
// NoiseEncryption.kt
fun encrypt(plaintext: ByteArray, sessionKey: SessionKey): ByteArray {
    val nonce = generateNonce()  // 12 字节随机 nonce
    
    // ChaCha20-Poly1305 加密
    val ciphertext = chacha20Poly1305(
        key = sessionKey,
        nonce = nonce,
        plaintext = plaintext,
        additionalData = header  // 可选：附加认证数据
    )
    
    return nonce + ciphertext  // nonce 前置
}
```

---

## 四、数据流设计

### 4.1 语音发送完整流程

```
┌─────────────────────────────────────────────────────────────────────┐
│                      语音发送数据流                                  │
├─────────────────────────────────────────────────────────────────────┤
│                                                                     │
│  用户按下 PTT                                                      │
│       │                                                            │
│       ▼                                                            │
│  ┌─────────────────┐                                               │
│  │  ToneGenerator  │  150ms 启麦提示音 (STREAM_MUSIC)             │
│  └────────┬────────┘                                               │
│           │ 延迟 150ms                                              │
│           ▼                                                        │
│  ┌─────────────────┐                                               │
│  │  VoiceRecorder  │  录音 (16kHz/8kbps AAC)                      │
│  │    .start()     │                                               │
│  └────────┬────────┘                                               │
│           │                                                        │
│  用户松开 PTT (或 15 秒超时)                                       │
│           │                                                        │
│           ▼                                                        │
│  ┌─────────────────┐                                               │
│  │  VoiceRecorder  │  停止录音，返回文件                          │
│  │    .stop()      │                                               │
│  └────────┬────────┘                                               │
│           │                                                        │
│           ▼                                                        │
│  ┌─────────────────┐    ┌─────────────────┐                      │
│  │ CarCqFilePacket │    │  BinaryProtocol │                      │
│  │    .encode()    │───►│    .encode()    │  TLV 编码            │
│  └────────┬────────┘    └────────┬────────┘                      │
│           │                       │                                │
│           ▼                       ▼                                │
│  ┌─────────────────────────────────────────────────────────────┐   │
│  │              BluetoothMeshService.sendFileBroadcast()        │   │
│  └─────────────────────────────────────────────────────────────┘   │
│           │                                                        │
│           ▼                                                        │
│  ┌─────────────────┐                                               │
│  │   语音分片     │  每片 ≤ 469 字节                              │
│  │  (Fragment)    │                                               │
│  └────────┬────────┘                                               │
│           │                                                        │
│           ▼                                                        │
│  ┌─────────────────┐                                               │
│  │   BLE 广播     │  notifyDeviceAndWait()                      │
│  │ (回调驱动)     │  等回调确认后发下一片                          │
│  └────────┬────────┘                                               │
│           │                                                        │
│           ▼                                                        │
│  ┌─────────────────┐                                               │
│  │  其他设备接收  │  BLE Notification                             │
│  └────────┬────────┘                                               │
│           │                                                        │
│           ▼                                                        │
│  ┌─────────────────┐                                               │
│  │ PacketProcessor │  解析包                                       │
│  │    .process()   │                                               │
│  └────────┬────────┘                                               │
│           │                                                        │
│           ▼                                                        │
│  ┌─────────────────┐                                               │
│  │  MessageHandler │  处理 FILE_TRANSFER                          │
│  │    .handle()    │                                               │
│  └────────┬────────┘                                               │
│           │                                                        │
│           ▼                                                        │
│  ┌─────────────────┐                                               │
│  │  分片重组       │  收齐所有分片后合并                          │
│  │  (Reassemble)  │                                               │
│  └────────┬────────┘                                               │
│           │                                                        │
│           ▼                                                        │
│  ┌─────────────────┐                                               │
│  │  文件解密       │  Noise 解密                                   │
│  └────────┬────────┘                                               │
│           │                                                        │
│           ▼                                                        │
│  ┌─────────────────┐                                               │
│  │  保存到文件    │  cacheDir/incoming/voice_xxx.m4a            │
│  └────────┬────────┘                                               │
│           │                                                        │
│           ▼                                                        │
│  ┌─────────────────┐                                               │
│  │  ViewModel 回调 │  delegate?.onMessageReceived()              │
│  └────────┬────────┘                                               │
│           │                                                        │
│           ▼                                                        │
│  ┌─────────────────┐                                               │
│  │  播放队列     │  Idle → 直接播放                               │
│  │               │  Recording/Playing/Cooldown → 入队             │
│  └────────┬────────┘                                               │
│           │                                                        │
│           ▼                                                        │
│  ┌─────────────────┐                                               │
│  │  MediaPlayer   │  播放音频                                      │
│  │    .start()    │  外放，USAGE_MEDIA                           │
│  └────────┬────────┘                                               │
│           │                                                        │
│           ▼                                                        │
│  ┌─────────────────┐                                               │
│  │  完成回调      │  finishPlayback()                            │
│  │               │  1. 删除文件                                   │
│  │               │  2. 消费队列                                   │
│  └─────────────────┘                                               │
│                                                                     │
└─────────────────────────────────────────────────────────────────────┘
```

### 4.2 语音接收完整流程

```
┌─────────────────────────────────────────────────────────────────────┐
│                      语音接收数据流                                  │
├─────────────────────────────────────────────────────────────────────┤
│                                                                     │
│  BLE 收到 Notification                                             │
│       │                                                            │
│       ▼                                                            │
│  ┌─────────────────┐                                               │
│  │ BluetoothGatt   │  onCharacteristicReadRequest                │
│  │ ClientManager   │                                               │
│  └────────┬────────┘                                               │
│           │                                                        │
│           ▼                                                        │
│  ┌─────────────────┐                                               │
│  │  ConnectionMgr  │  路由到对应设备                              │
│  └────────┬────────┘                                               │
│           │                                                        │
│           ▼                                                        │
│  ┌─────────────────┐                                               │
│  │ PacketProcessor │  processPacket()                             │
│  │    .process()   │                                               │
│  └────────┬────────┘                                               │
│           │                                                        │
│           ▼                                                        │
│  ┌─────────────────┐                                               │
│  │  验证接收者   │  检查包是否发给自己                           │
│  └────────┬────────┘                                               │
│           │                                                        │
│           ▼                                                        │
│  ┌─────────────────┐                                               │
│  │  MessageHandler │  根据 Type 处理                              │
│  │    .handle()    │                                               │
│  └────────┬────────┘                                               │
│           │                                                        │
│           ▼                                                        │
│  ┌─────────────────┐                                               │
│  │  频道过滤     │  检查 CHANNEL 是否匹配                        │
│  │ (v1.2 新增)   │  不匹配则丢弃                                 │
│  └────────┬────────┘                                               │
│           │                                                        │
│           ▼                                                        │
│  ┌─────────────────┐                                               │
│  │  Noise 解密   │  解密加密消息                                 │
│  │ (如果加密)    │                                               │
│  └────────┬────────┘                                               │
│           │                                                        │
│           ▼                                                        │
│  ┌─────────────────┐                                               │
│  │  分片处理     │  判断是否需要重组                            │
│  │                │  是 → 缓存等待                                │
│  │                │  否 → 继续                                   │
│  └────────┬────────┘                                               │
│           │                                                        │
│           ▼                                                        │
│  ┌─────────────────┐                                               │
│  │  业务处理     │  FILE_TRANSFER → 保存文件                     │
│  │                │  LOCATION_UPDATE → 更新位置                  │
│  │                │  ANNOUNCE → 更新成员                        │
│  └────────┬────────┘                                               │
│           │                                                        │
│           ▼                                                        │
│  ┌─────────────────┐                                               │
│  │  回调 ViewModel│  delegate?.onMessageReceived()              │
│  └────────┬────────┘                                               │
│           │                                                        │
│           ▼                                                        │
│  ┌─────────────────┐                                               │
│  │  播放决策     │  根据 PTT 状态决定                           │
│  │                │  Idle → 直接播放                             │
│  │                │  其他 → 入队                                 │
│  └────────┬────────┘                                               │
│           │                                                        │
│           ▼                                                        │
│  ┌─────────────────┐                                               │
│  │  中继转发     │  TTL > 0 → 转发给其他设备                     │
│  │ (PacketRelay) │  TTL - 1                                      │
│  └────────┬────────┘                                               │
│           │                                                        │
│           ▼                                                        │
│  结束                                                                │
│                                                                     │
└─────────────────────────────────────────────────────────────────────┘
```

---

## 五、状态管理

### 5.1 UI 状态流

CarCQ 使用 Jetpack Compose 的 StateFlow 进行状态管理：

```kotlin
// CarCqViewModel.kt

// PTT 状态
val pttState: StateFlow<PttState> = _pttState

// 当前说话人
val currentSpeaker: StateFlow<SpeakerInfo?> = _currentSpeaker

// 连接成员列表
val connectedPeers: StateFlow<List<PeerInfo>> = _connectedPeers

// 待播放队列数量（角标）
val pendingVoiceCount: StateFlow<Int> = _pendingVoiceCount

// 录音倒计时
val recordingRemainingSeconds: StateFlow<Int> = _recordingRemainingSeconds

// 麦克风振幅（波形）
val amplitude: StateFlow<Int> = _amplitude
```

### 5.2 状态订阅

```kotlin
// CarCqMainScreen.kt
@Composable
fun CarCqMainScreen() {
    val pttState by viewModel.pttState.collectAsStateWithLifecycle()
    val currentSpeaker by viewModel.currentSpeaker.collectAsStateWithLifecycle()
    val connectedPeers by viewModel.connectedPeers.collectAsStateWithLifecycle()
    val pendingVoiceCount by viewModel.pendingVoiceCount.collectAsStateWithLifecycle()
    
    // UI 根据状态自动重组
    Box(modifier = Modifier.fillMaxSize()) {
        when (pttState) {
            is PttState.Idle -> IdlePttButton()
            is PttState.Recording -> RecordingPttButton()
            is PttState.Playing -> PlayingPttButton()
            is PttState.Cooldown -> CooldownPttButton()
        }
    }
}
```

---

## 六、错误处理

### 6.1 BLE 连接错误

```kotlin
// BluetoothConnectionCallback
override fun onConnectionStateChange(status: Int, newState: Int) {
    when (newState) {
        BluetoothProfile.STATE_CONNECTED -> {
            Log.i(TAG, "✅ BLE 已连接: $deviceAddress")
            onDeviceConnected(device)
        }
        BluetoothProfile.STATE_DISCONNECTED -> {
            Log.w(TAG, "❌ BLE 断开: $deviceAddress, status=$status")
            // 自动重连
            retryConnection(device)
        }
    }
}

// 重连策略
private fun retryConnection(device: BluetoothDevice) {
    var attempts = 0
    while (attempts < MAX_CONNECTION_ATTEMPTS) {
        attempts++
        try {
            bluetoothManager.connect(device, autoConnect = true)
            return
        } catch (e: Exception) {
            Log.w(TAG, "重连失败 ($attempts/$MAX_CONNECTION_ATTEMPTS)", e)
            delay(CONNECTION_RETRY_DELAY_MS)
        }
    }
    Log.e(TAG, "重连次数用尽，放弃: ${device.address}")
}
```

### 6.2 录音错误

```kotlin
fun start(): File? {
    return try {
        recorder?.prepare()
        recorder?.start()
        outputFile
    } catch (e: IOException) {
        Log.e(TAG, "录音启动失败", e)
        release()
        null
    } catch (e: IllegalStateException) {
        Log.e(TAG, "录音器状态错误", e)
        release()
        null
    }
}
```

### 6.3 分片超时

```kotlin
// FragmentReassembler
private val timeouts = mutableMapOf<Int, Long>()

fun addFragment(header: FragmentHeader, data: ByteArray): ByteArray? {
    // 检查超时
    val now = System.currentTimeMillis()
    val lastUpdate = timeouts.getOrDefault(header.fragmentId, now)
    
    if (now - lastUpdate > FRAGMENT_TIMEOUT_MS) {
        Log.w(TAG, "分片重组超时，丢弃: ${header.fragmentId}")
        buffers.remove(header.fragmentId)
        timeouts.remove(header.fragmentId)
        return null
    }
    
    timeouts[header.fragmentId] = now
    
    // 正常处理...
}
```

---

## 七、性能优化

### 7.1 内存优化

1. **播放完保留文件** — VoiceStorageManager 管理（接收200条/录音200条，超量删最旧180条）
2. **分片用完即删** — 不保留已转发的包
3. **对象池** — 减少 GC 压力

### 7.2 网络优化

1. **TTL=3** — 减少不必要的转发（v1.3）
2. **短超时** — 快速清理失效节点（v1.3）
3. **回调驱动分片** — 避免盲发丢片（v1.2）

### 7.3 电量优化

1. **SCAN 周期** — 10s 开 / 1.5s 关
2. **GPS 更新** — 5 秒间隔，5 米最小变化
3. **HIGH 功率** — 增加通信距离，牺牲续航

---

## 八、测试用例

### 8.1 PTT 功能测试

| 测试项 | 预期结果 |
|--------|----------|
| 按下 PTT | 开始录音，显示波形 |
| 松开 PTT | 发送语音给对方 |
| 15 秒超时 | 自动发送，进入冷却 |
| 10 秒倒计时 | 显示"还剩5秒" |
| 录音中收到语音 | 入队，不中断录音 |
| 播放中收到语音 | 入队排队 |

### 8.2 网络测试

| 测试项 | 预期结果 |
|--------|----------|
| 两台设备靠近 | 自动发现，建立连接 |
| 语音传输 | 对方收到并播放 |
| 断开连接 | 自动重连 |
| 三台设备中继 | 语音可经过中继传输 |

### 8.3 位置测试

| 测试项 | 预期结果 |
|--------|----------|
| GPS 开启 | 获取当前位置 |
| 距离计算 | 显示正确距离 |
| 方向判断 | 8 个方向正确显示 |

---

## 九、附录

### 9.1 常量表

| 常量 | 值 | 说明 |
|------|-----|------|
| MESSAGE_TTL_HOPS | 3 | 多跳跳数 |
| STALE_PEER_TIMEOUT | 5000ms | 直连超时 |
| STALE_PEER_MULTIHOP_TIMEOUT | 15000ms | 多跳超时 |
| PEER_CLEANUP_INTERVAL | 3000ms | 清理间隔 |
| FRAGMENT_TIMEOUT | 25000ms | 分片超时 |
| MAX_CONNECTIONS | 12 | 最大连接数 |
| ANNOUNCE_INTERVAL | 5000ms | 宣告间隔 |
| VOICE_SAMPLE_RATE | 16000Hz | 录音采样率 |
| VOICE_BIT_RATE | 8000bps | 录音码率 |
| MAX_RECORDING_SECONDS | 15 | 最大录音时长 |
| COOLDOWN_SECONDS | 2 | 冷却时长 |

### 9.2 消息类型表

| 类型 | 值 | 说明 |
|------|-----|------|
| ANNOUNCE | 0x01 | 节点宣告 |
| MESSAGE | 0x02 | 文本消息 |
| LEAVE | 0x03 | 离开通知 |
| CHANNEL | 0x05 | 频道信息 |
| NOISE_HANDSHAKE | 0x10 | Noise 握手 |
| NOISE_ENCRYPTED | 0x11 | Noise 加密 |
| FRAGMENT | 0x20 | 分片 |
| REQUEST_SYNC | 0x21 | 同步请求 |
| FILE_TRANSFER | 0x22 | 文件传输 |
| LOCATION_UPDATE | 0x23 | 位置更新 |

---

**文档结束**
