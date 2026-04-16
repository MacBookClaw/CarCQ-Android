# CarCQ 车载对讲机项目交接文档

**文档版本：** 1.6
**日期：** 2026-04-16
**APK 版本：** v0.6 (versionCode=51)
**项目状态：** 核心功能完成，四设备测试通过
**APK 大小：** Debug 36MB / Release 3.5MB (arm64-v8a)
**Git 基线：** `v1.0-pre-channel` (8b9656c) — 频道功能开发前完整稳定基线

---

## 一、项目概述

### 1.1 项目背景
CarCQ 是一个基于 BLE Mesh 的车载对讲机应用，用于车队成员间的语音通信。

**起源：** 从 bitchat-android 项目改造而来，保留 BLE Mesh 网络层，替换 UI 为 PTT 对讲界面。

**项目路径：** `/Users/macbook/.qclaw/workspace/CarCQ-Android/`
**包名：** `com.carcq.android`
**Kotlin 文件数：** 83 个（清理后）

### 1.2 核心功能（按上线时间排序）

| # | 功能 | 说明 |
|---|------|------|
| 1 | PTT 对讲 | 按住说话，松开发送；排队播放 |
| 2 | BLE Mesh 多跳 | TTL=3 跳，GATT dual-role，Noise 加密 |
| 3 | 距离方向显示 | GPS 位置广播，Haversine 距离，GPS bearing 相对方向箭头 |
| 4 | 语音降噪 | VOICE_COMMUNICATION 平台降噪，16kHz/8kbps AAC |
| 5 | 跳数显示 | 成员列表显示"直连"或"N跳"（基于 TTL=3 计算） |
| 6 | PTT 提示音 | 启麦/收麦播放 beep（ToneGenerator），启麦延迟 150ms 启动录音 |
| 7 | 昵称修改 | 点击 TopStatusBar 头像弹窗编辑，DataStore 持久化，中文显示第一个字/英文首字母大写头像 |
| 8 | 4 位数字频道 | 同频道才互通，频道码广播到 Mesh 全网，UI 层过滤 |
| 9 | 波形扫描动画 | 5 根柱子，荧光绿光点从左到右再从右到左扫描（80ms/格），非活跃 50% 透明度 |
| 10 | PTT 录音 15 秒限制 | 超时自动发送；10 秒显示橙色倒计时"还剩X秒"；冷却 2 秒 |
| 11 | 强制 HIGH 发射功率 | PowerManager 默认 PERFORMANCE 模式，始终 ADVERTISE_TX_POWER_HIGH |
| 12 | TopStatusBar 三列固定宽度 | 三列各占 1/3（weight(1f)），人数变化不挤占频道号 |
| 13 | 在线人数后缀 | "X人在线"（非"X"），绿点间距 4dp |
| 14 | GPS bearing 相对方向 | 方向基于行驶方向（非正北），车速>3.6km/h时可靠，停车回退正北 |

### 1.3 测试设备
- 小米13 (设备 ID: 3b9452d8)
- 小米15 (设备 ID: 4b54403f, model: 24129PN74C)
- 三星 Galaxy (设备 ID: R5CX22H3KGP, SM_F7310)
- 华为 (设备 ID: MXG0222210001890, NOH-AN50)

---

## 二、需求说明

### 2.1 用户需求
**场景：** 车队出行时，成员间实时语音对讲，无需依赖移动网络。

**需求列表：**
1. 按住 PTT 按钮说话，松开自动发送
2. 收到语音自动播放，播放时锁定 PTT
3. 显示当前说话人信息（昵称、头像）
4. 显示成员列表，最后说话的人置顶
5. 显示成员距离和方向（GPS bearing 相对方向）
6. 多跳中继，扩展通信范围
7. 语音降噪，降低背景噪声
8. 4 位数字频道，同频道才互通
9. APK 体积小，便于分发

### 2.2 非功能需求
- **实时性：** 语音延迟 < 500ms
- **可靠性：** BLE Mesh 多跳，丢包容忍
- **安全性：** Noise 协议端到端加密
- **易用性：** 大 PTT 按钮，单手操作
- **低功耗：** 车载常电，需优化扫描策略

---

## 三、架构设计

### 3.1 整体架构

```
┌─────────────────────────────────────────────────────┐
│                     UI Layer                        │
│  CarCqMainScreen.kt (Compose UI)                   │
│  - PTT 按钮 + 波形扫描动画                          │
│  - 成员列表 + 说话人覆盖层                          │
│  - TopStatusBar (三列固定宽度)                     │
│  - 昵称编辑弹窗 / 频道输入弹窗                      │
└──────────────────────┬──────────────────────────────┘
                       │ StateFlow
┌──────────────────────┴──────────────────────────────┐
│                  ViewModel Layer                   │
│  CarCqViewModel.kt                                │
│  - PTT 状态机 (Idle/Recording/Playing/Cooldown)   │
│  - 播放队列管理                                     │
│  - 位置服务管理                                     │
│  - Mesh 服务代理                                    │
└──────────────────────┬──────────────────────────────┘
                       │ BluetoothMeshDelegate
┌──────────────────────┴──────────────────────────────┐
│                   Service Layer                    │
│  BluetoothMeshService.kt (BLE Mesh 核心)           │
│  - GATT 连接管理（Central + Peripheral dual-role）│
│  - 包广播与中继                                     │
│  - Noise 加密握手                                   │
│  - 位置广播                                         │
│  BluetoothGattServerManager.kt (GATT Server)        │
│  BluetoothGattClientManager.kt (GATT Client)       │
│  BluetoothPacketBroadcaster.kt (广播与分片)        │
└──────────────────────┬──────────────────────────────┘
                       │
┌──────────────────────┴──────────────────────────────┐
│                  Protocol Layer                     │
│  BinaryProtocol.kt (二进制协议)                      │
│  - MessageType 枚举                                  │
│  - CarCqPacket 编解码                               │
│  - 分片重组                                         │
└────────────────────────────────────────────────────┘
```

### 3.2 数据流

#### 发送语音流程（v1.2 修复后：回调驱动分片）
```
用户按下 PTT
    ↓
CarCqViewModel.onPttDown()
    ↓
VoiceRecorder.start() → 录音文件
    ↓
用户松开 PTT（或 15 秒超时）
    ↓
VoiceRecorder.stop() → 文件字节
    ↓
CarCqFilePacket.encode() → TLV 编码
    ↓
分片（每片 469 字节）
    ↓
for 每片 in 分片:
    BluetoothPacketBroadcaster.broadcast()
        ↓
    writeAndWait() / notifyDeviceAndWait()
        ↓
    等待 onCharacteristicWrite / onNotificationSent 回调
        ↓
    下一片（不再盲发 delay(20)）
    ↓
发送完成 → Idle
```

#### 接收语音流程（v1.2：先处理后转发）
```
BLE 收到包
    ↓
PacketProcessor.processPacket()
    ↓
MessageHandler.handleMessage()
    ↓
CarCqFilePacket.decode() → 文件数据
    ↓
FileUtils.saveIncomingFile() → 保存到 cacheDir/files/incoming/*.aac
    ↓
delegate?.onMessageReceived() → 回调 ViewModel
    ↓
CarCqViewModel.handleIncomingVoice()
    ↓
根据 PTT 状态决定：
  - Idle → 直接播放
  - Recording → 入队等待
  - Playing → 入队排队
  - Cooldown → 入队排队
    ↓
MediaPlayer 播放
    ↓
播放完成 → finishPlayback() → 保留文件 → VoiceStorageManager.onPlaybackCompleted() → 消费队列
```

**关键点（v1.2 修复）：** 分片从盲发改为等回调确认，解决分片丢失问题。

#### 多跳转发流程
```
收到包 (非发给自己的)
    ↓
PacketRelayManager.handlePacketRelay()
    ↓
检查 TTL > 0
    ↓
TTL - 1
    ↓
ConnectionManager.broadcastPacket() → 转发给其他设备
```

---

## 四、关键技术实现

### 4.1 PTT 状态机（v1.2 新增 Cooldown）

**状态定义：**
```kotlin
sealed class PttState {
    object Idle : PttState()        // 空闲，可按 PTT
    object Recording : PttState()  // 录音中，锁定 PTT
    object Playing : PttState()    // 播放中，锁定 PTT
    data class Cooldown(val remainingSeconds: Int) : PttState()  // 冷却中
}
```

**状态转换图：**
```
                    ┌──────────────────────────────────────────┐
                    │                                          │
        按下 PTT     │                                  放音完成
        (onPttDown) │                                 (finishPlayback)
                    ▼                                          │
              ┌────────────┐      松开 PTT       ┌────────────┐  │
    ┌───────►│  Idle      │◄─────────────────►│  Playing   │  │
    │        └─────┬──────┘   (自动消费队列)   └──────┬────┘  │
    │              │                                   │       │
    │              │ 收到语音                          │       │
    │              │ (入队，不变状态)                  │       │
    │              │                                   │       │
    │              │                           ┌─────┴─────┐  │
    │              │                           │ Playing   │  │
    │              │                           │ +队列空   │──┘
    │              │                           └───────────┘
    │              │
    │              │               15 秒超时
    │              │               (自动发送)
    │              │    ┌─────────────────────────┐
    │              │    │                         │
    │              ▼    ▼                         │
    │        ┌──────────────┐                      │
    └───────►│  Recording   │──────────────────────┘
              └──────┬───────┘  松开 PTT (发送)
                     │
                     │ 冷却 2 秒
                     ▼
              ┌──────────────┐
              │  Cooldown    │
              │  (remaining=2)
              └──────┬───────┘
                     │
                     │ 2 秒倒计时结束
                     │ 或提前松手（remaining==0）
                     ▼
                   Idle
```

**关键逻辑：**
- 按 PTT 随时可按，零延迟
- 录音中收到语音 → 静默入队，不中断录音
- 播放中收到语音 → 入队排队
- 录音达到 15 秒 → 自动发送（不等松手），按钮变灰进入 Cooldown
- Cooldown 2 秒后恢复 Idle；提前松手立即恢复
- 10 秒时示波器上方显示橙色倒计时"还剩X秒"

**为什么不用抢占协议？**
- 原方案：FLOOR_REQUEST/RELEASED 抢占话权
- 问题：多跳延迟下，远处设备不知道有人说话，会误杀合理说话机会
- 最终方案：只排播放队，不抢话权

### 4.2 播放队列

**数据结构：**
```kotlin
private val playbackQueue = mutableListOf<VoiceMessage>()
private var currentPlayingMessage: VoiceMessage? = null

data class VoiceMessage(
    val id: String,
    val senderNickname: String,
    val senderPeerId: String,
    val filePath: String,
    val timestamp: Long
)
```

**入队逻辑：**
```kotlin
private fun handleIncomingVoice(message: VoiceMessage) {
    when (_pttState.value) {
        PttState.Idle -> playNext(message)
        PttState.Recording -> {
            playbackQueue.add(message)
            _pendingVoiceCount.value = playbackQueue.size
        }
        PttState.Playing -> {
            playbackQueue.add(message)
            _pendingVoiceCount.value = playbackQueue.size
        }
        PttState.Cooldown -> {
            playbackQueue.add(message)
            _pendingVoiceCount.value = playbackQueue.size
        }
    }
}
```

**消费逻辑：**
```kotlin
private fun finishPlayback() {
    currentPlayingMessage?.let { msg ->
        File(msg.filePath).delete()
    }
    currentPlayingMessage = null
    mediaPlayer?.release(); mediaPlayer = null
    drainPlaybackQueue()
}

private fun drainPlaybackQueue() {
    if (playbackQueue.isNotEmpty()) {
        playNext()
    } else {
        _pttState.value = PttState.Idle
        _pendingVoiceCount.value = 0
    }
}
```

### 4.3 BLE Mesh 网络

#### GATT Dual-Role
- **Central 角色：** 扫描并连接其他设备的 Peripheral
- **Peripheral 角色：** 广播自己，接受其他设备的连接
- **同时运行：** 实现双向通信

#### BLE 分片写入（v1.2 修复：回调驱动）

**原方案（bug）：**
```kotlin
// BluetoothPacketBroadcaster.kt
for (fragment in fragments) {
    sendFragment(fragment)
    delay(20)  // 盲发，不等确认，可能丢片
}
```

**修复方案（v1.2）：**
```kotlin
// BluetoothGattClientManager.kt
private val pendingWrites = ArrayDeque<PendingWrite>()
private val writeSemaphore = Semaphore(1)

suspend fun writeAndWait(device: BluetoothDevice, service: UUID, char: UUID, data: ByteArray): Boolean {
    writeSemaphore.acquire()
    return suspendCancellableCoroutine { cont ->
        pendingWrites.add(PendingWrite(cont, data))
        gattClient.writeCharacteristic(...)
        cont.invokeOnCancellation {
            pendingWrites.removeIf { it.cont == cont }
            writeSemaphore.release()
        }
    }
    // onCharacteristicWrite 回调触发 resume()
    writeSemaphore.release()
}
```

**初始化顺序修复（v1.2）：**
```kotlin
// BluetoothConnectionManager.kt
// componentDelegate 必须在 serverManager/clientManager 之前初始化
// 修复了 GATT callback 在 manager 就绪前触发导致的 NPE
```

#### 包格式
```
Header (13 bytes):
  - Version: 1 byte
  - Type: 1 byte (MessageType)
  - TTL: 1 byte
  - Timestamp: 8 bytes (UInt64)
  - Flags: 1 byte (hasRecipient, hasSignature, isCompressed)
  - PayloadLength: 2 bytes

Variable sections:
  - SenderID: 8 bytes
  - RecipientID: 8 bytes (if hasRecipient)
  - Payload: Variable
  - Signature: 64 bytes (if hasSignature)
```

#### 消息类型
```kotlin
enum class MessageType(val value: UByte) {
    ANNOUNCE(0x01u),           // 节点宣告
    MESSAGE(0x02u),            // 文本消息
    LEAVE(0x03u),              // 离开
    CHANNEL(0x05u),            // 频道信息（v1.2: 0x05，非 0x04）
    NOISE_HANDSHAKE(0x10u),    // Noise 握手
    NOISE_ENCRYPTED(0x11u),    // Noise 加密消息
    FRAGMENT(0x20u),           // 分片
    REQUEST_SYNC(0x21u),       // 同步请求
    FILE_TRANSFER(0x22u),      // 文件传输（语音）
    LOCATION_UPDATE(0x23u);    // 位置更新
}
```

**⚠️ TLV type 冲突 bug（已修复）：**
- `IdentityAnnouncement.CHANNEL = 0x04` → 与 `GossipTLV.DIRECT_NEIGHBORS_TYPE = 0x04` 冲突
- 导致 Gossip 邻居数据被错误解析为频道码，频道过滤失效
- **修复：** `IdentityAnnouncement.CHANNEL` 改为 `0x05`

#### Noise 加密
- **协议：** Noise_XX_25519_ChaChaPoly_BLAKE2s
- **握手：** 双向交换公钥，建立共享密钥
- **加密：** 每条消息用 ChaCha20-Poly1305 加密
- **重密钥：** 1 小时或 1000 条消息后重新握手

### 4.4 语音录制与播放

#### 录音配置（v1.2：码率 16kbps → 8kbps）
```kotlin
// VoiceRecorder.kt
rec.setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)  // 平台降噪
rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
rec.setAudioChannels(1)  // 单声道
rec.setAudioSamplingRate(16000)  // 16kHz
rec.setAudioEncodingBitRate(8000)  // 8kbps（v1.2: 节省一半流量）
```

**文件大小参考：**
| 时长 | 16kbps | 8kbps |
|------|--------|-------|
| 5s | ~10KB | ~5KB |
| 15s | ~30KB | ~15KB |

#### 播放配置
```kotlin
audioManager.isSpeakerphoneOn = true  // 外放
audioManager.setVolume(AudioManager.STREAM_MUSIC, 1.0f)  // 尊重用户音量

val audioAttributes = AudioAttributes.Builder()
    .setUsage(AudioAttributes.USAGE_MEDIA)
    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
    .build()
```

**为什么用 USAGE_MEDIA？**
- 原方案：USAGE_VOICE_COMMUNICATION（听筒）
- 问题：车载场景需要外放
- 改为：USAGE_MEDIA + SpeakerphoneOn=true

### 4.5 距离方向功能

#### GPS 位置服务
```kotlin
locationManager.requestLocationUpdates(
    LocationManager.GPS_PROVIDER,
    5000L,  // 5 秒更新间隔
    5f,     // 5 米最小变化
    locationListener
)
```

#### GPS Bearing 相对方向（v1.3）
方向基于**车辆行驶方向**而非地理正北。使用 GPS `Location.getBearing()` 获取移动方向。

```kotlin
// GeoLocation 包含 bearing 和 speed 字段
data class GeoLocation(
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float,
    val bearing: Float,    // GPS 移动方向（0°=北，顺时针）
    val speed: Float,      // GPS 速度（m/s）
    val timestamp: Long
) {
    // 车速 > 1m/s (3.6km/h) 时 bearing 可靠
    val isBearingReliable: Boolean get() = speed > 1.0f
}
```

```kotlin
// 相对方向 = 地理方位角 - 我的行驶方向
fun relativeDistanceDirection(
    myLoc: GeoLocation, theirLoc: GeoLocation, myHeading: Float?
): Pair<String, String> {
    val geoBearing = bearingTo(myLoc, theirLoc)
    val relativeBearing = if (myHeading != null) {
        ((geoBearing - myHeading) + 360.0) % 360.0
    } else geoBearing  // 停车回退正北
    return Pair(bearingToDirection(relativeBearing), formatDistance(...))
}
```

**关键设计决策：**
- 弃用磁力计方案（OrientationService）：车内金属干扰严重
- GPS bearing 仅在车速 > 3.6km/h 时可靠，停车时自动回退正北
- bearing 数据随位置广播发送（GeoLocation 序列化 28B→36B），但接收方不使用对方 bearing

#### 距离计算（Haversine 公式）
```kotlin
fun distanceBetween(loc1: GeoLocation, loc2: GeoLocation): Double {
    val a = sin²(Δlat/2) + cos(lat1) * cos(lat2) * sin²(Δlon/2)
    val c = 2 * atan2(√a, √(1-a))
    return EARTH_RADIUS * c  // 6,371,000 米
}
```

#### 方向文案映射
```kotlin
fun bearingToDirection(bearing: Double): String {
    return when (((bearing + 22.5) % 360).toInt() / 45) {
        0 -> "前方"      // 0° ± 22.5°
        1 -> "右前方"    // 45° ± 22.5°
        2 -> "右侧"      // 90° ± 22.5°
        3 -> "右后方"    // 135° ± 22.5°
        4 -> "后方"      // 180° ± 22.5°
        5 -> "左后方"    // 225° ± 22.5°
        6 -> "左侧"      // 270° ± 22.5°
        7 -> "左前方"    // 315° ± 22.5°
        else -> "前方"
    }
}
```

---

## 五、关键文件说明

### 5.1 UI 层

#### CarCqMainScreen.kt
**路径：** `app/src/main/java/com/carcq/android/ui/CarCqMainScreen.kt`

**功能：** 主界面 Compose UI

**关键组件：**
- `TopStatusBar` — 顶部状态栏
  - 三列固定宽度（各 weight(1f)），保证频道号始终居中
  - 左列：头像（40dp，中文第一个字/英文首字母大写）→ 点击打开昵称编辑弹窗
  - 中列：频道号（红色边框 1.5dp，26sp 等宽字体 letterSpacing=2sp）→ 点击打开频道输入弹窗
  - 右列：连接状态指示灯（12dp）+ 在线人数文字（如"3人在线"）
- `MemberListPanel` — 成员列表（LazyColumn）
  - 空状态："等待成员加入..."
  - 成员行：头像 + 昵称 + 跳数标签 + 方向箭头 + 距离
  - 最后说话的人置顶
- `MemberRow` — 单行成员
- `DirectionArrow` — 8 方向 Canvas 箭头
- `PttButton` — PTT 按钮
  - 140dp 圆形，Idle/Recording/Playing/Cooldown 四种背景色
  - 录音中 scale → 1.1f
  - Cooldown 时置灰
  - pendingCount 角标（右上角红色）
- `SpeakerOverlay` — 正在说话时底部弹出卡片（昵称 + 跳数标签）
- `WaveformIndicator` — 5 根柱子，荧光绿扫描动画（80ms/格）
- `CooldownTimer` — 录音 10 秒后显示橙色"还剩X秒"

**状态订阅：**
```kotlin
val pttState by viewModel.pttState.collectAsStateWithLifecycle()
val currentSpeaker by viewModel.currentSpeaker.collectAsStateWithLifecycle()
val connectedPeers by viewModel.connectedPeers.collectAsStateWithLifecycle()
val amplitude by viewModel.amplitude.collectAsStateWithLifecycle()
val pendingVoiceCount by viewModel.pendingVoiceCount.collectAsStateWithLifecycle()
val recordingRemainingSeconds by viewModel.recordingRemainingSeconds.collectAsStateWithLifecycle()
```

#### CarCqViewModel.kt
**路径：** `app/src/main/java/com/carcq/android/ui/CarCqViewModel.kt`

**状态流：**
```kotlin
val pttState: StateFlow<PttState>           // Idle/Recording/Playing/Cooldown
val recordingRemainingSeconds: StateFlow<Int> // 录音倒计时（10秒开始显示，15秒归零）
val isConnected: StateFlow<Boolean>           // 在线人数 > 0
val pendingVoiceCount: StateFlow<Int>        // 待播放队列数量
```

**关键方法：** onPttDown() / onPttUp() / handleIncomingVoice() / playNext() / finishPlayback() / updatePeerLastSpoke()

#### NicknameEditDialog.kt
- 输入过滤：仅中文、英文、数字
- 实时头像预览
- DataStore 持久化

#### ChannelKeypadDialog.kt
- 4 位数字输入键盘
- 满 4 位自动确认（无确认按钮）
- 显示当前频道供参考

### 5.2 服务层

#### BluetoothMeshService.kt
**关键方法：** start() / stop() / sendFileBroadcast() / sendLocationUpdate() / getPeerNicknames() / getPeerRSSI()

#### BluetoothPacketBroadcaster.kt（v1.2 修复）
- 分片循环使用 notifyDeviceAndWait() / writeToDeviceConnAndWait()
- 不再盲发 delay(20)，改为等待 BLE 回调确认

#### BluetoothGattServerManager.kt（v1.2 新增回调）
- 新增 onNotificationSent 回调
- notifyAndWait() 协程方法（信号量控制）

#### BluetoothGattClientManager.kt（v1.2 新增回调）
- 新增 onCharacteristicWrite 回调
- writeAndWait() 协程方法（信号量控制）
- 修复构造函数缺逗号导致的编译错误

#### LocationService.kt
- GPS 位置获取，5 秒间隔，5 米最小变化

### 5.3 协议层

#### BinaryProtocol.kt — 二进制协议编解码
#### PacketProcessor.kt — 包处理与路由
#### PacketRelayManager.kt — 包中继管理（TTL 递减广播）

### 5.4 工具层

#### VoiceRecorder.kt — 录音（16kHz/8kbps AAC，VOICE_COMMUNICATION 降噪）
#### GeoUtils.kt — 距离方向计算（Haversine + atan2）
#### AppConstants.kt — 全局常量（参数配置中心）
#### NicknameStorage.kt — 昵称 DataStore 持久化
#### AvatarTextGenerator.kt — 头像文字生成（中文第一个字/英文首字母大写）
#### PowerManager.kt — 电源管理（默认 PERFORMANCE 模式）

---

## 六、参数配置

### 6.1 BLE Mesh 参数（v1.3 高速优化版）

| 参数 | 值 | 说明 |
|------|-----|------|
| MESSAGE_TTL_HOPS | 3 | 多跳跳数（v1.2 从 5 改为 3） |
| STALE_PEER_TIMEOUT (直连) | 5s | 直连节点离线超时（v1.2 从 10s 缩短）|
| STALE_PEER_MULTIHOP_TIMEOUT | 15s | 多跳节点离线超时（v1.2 从 25s 缩短）|
| PEER_CLEANUP_INTERVAL | 3s | 连接清理间隔（v1.2 从 5s 缩短）|
| CONNECTION_RETRY_DELAY | 1s | 重连间隔 |
| MAX_CONNECTION_ATTEMPTS | 6 | 重连次数 |
| RSSI_UPDATE_INTERVAL | 1s | RSSI 刷新间隔（v1.2 从 3s 缩短）|
| MAX_CONNECTIONS | 12 | 最大连接数 |
| ANNOUNCE_INTERVAL | 5s | 周期性宣告间隔 |
| 发射功率 | ADVERTISE_TX_POWER_HIGH | 始终 HIGH（强制 PERFORMANCE 模式）|

### 6.2 扫描参数

| 参数 | 值 | 说明 |
|------|-----|------|
| SCAN_ON_DURATION | 10s | 扫描开启时长 |
| SCAN_OFF_DURATION | 1.5s | 扫描关闭时长 |

### 6.3 分片参数

| 参数 | 值 | 说明 |
|------|-----|------|
| FRAGMENT_SIZE_THRESHOLD | 512B | 分片阈值 |
| MAX_FRAGMENT_SIZE | 469B | 最大分片大小 |
| FRAGMENT_TIMEOUT | 25s | 重组超时（v1.2 从 45s 缩短）|
| MAX_FRAGMENTS_PER_ID | 256 | 单包最大分片数 |

### 6.4 语音参数

| 参数 | 值 | 说明 |
|------|-----|------|
| AudioSource | VOICE_COMMUNICATION | 平台降噪 |
| SampleRate | 16000 Hz | 采样率 |
| BitRate | 8000 bps | 码率（v1.2 从 16kbps 改为 8kbps）|
| Channels | 1 | 单声道 |
| 格式 | MPEG_4 / AAC | 格式 |
| 播放 Usage | USAGE_MEDIA | 媒体音量（外放）|
| 录音时长上限 | 15 秒 | 超时自动发送 |
| 冷却时间 | 2 秒 | 超时发送后 PTT 不可用 |
| 启麦延迟 | 150ms | 提示音后延迟录音，避免 beep 录入 |
| 倒计时显示起点 | 10 秒 | 示波器上方显示橙色"还剩X秒" |

### 6.5 GPS 参数

| 参数 | 值 | 说明 |
|------|-----|------|
| UPDATE_INTERVAL | 5s | 更新间隔 |
| MIN_DISTANCE | 5m | 最小变化距离 |
| MAX_BROADCAST_INTERVAL | 30s | 最大广播间隔 |

---

## 七、状态与数据流

### 7.1 PTT 状态机（完整版）

```
按下 PTT (onPttDown)
    │
    ├─ PttState ≠ Idle → 忽略
    │
    ├─ 状态 = Recording
    ├─ ToneGenerator 150ms 提示音
    │
    ├─ 延迟 150ms
    │
    ├─ VoiceRecorder.start()
    ├─ recordingRemainingSeconds = 15
    │
    └─ 启动 1s 循环定时器：
           recordingRemainingSeconds--
           │
           ├─ = 0: 停止录音 → enterCooldown(startCountdown=true)
           └─ > 0 且 10 秒：UI 显示"还剩X秒"
               
松开 PTT (onPttUp)
    │
    ├─ PttState ≠ Recording → 忽略
    │
    ├─ VoiceRecorder.stop()
    ├─ 分片广播语音
    └─ 状态 = Idle

15 秒超时
    │
    ├─ VoiceRecorder.stop()
    ├─ 语音发送（不等松手）
    └─ enterCooldown(startCountdown=true)

Cooldown 状态
    │
    ├─ remainingSeconds--
    │    └─ = 0 → Idle
    │
    └─ PTT 提前松手（remainingSeconds == 0）
         └─ endCooldownImmediately() → Idle
```

### 7.2 播放队列状态

```
handleIncomingVoice(msg)
    │
    ├─ PTT = Idle ──────► playNext(msg)
    │                         │
    │                         ▼
    │                      Playing
    │                         │
    │                         ▼
    │                    finishPlayback()
    │                         │
    │                         ├─ 删除文件
    │                         └─ drainPlaybackQueue()
    │                              │
    │                              ├─ 有 → playNext()
    │                              └─ 无 → Idle
    │
    ├─ PTT = Recording ──► playbackQueue.add(msg), pendingCount++
    ├─ PTT = Playing ────► playbackQueue.add(msg), pendingCount++
    └─ PTT = Cooldown ────► playbackQueue.add(msg), pendingCount++
```

---

## 八、已知问题与优化方向

### 8.1 已解决问题

| # | 问题 | 修复方案 | 版本 |
|---|------|----------|------|
| 1 | BLE 分片丢片 | 回调驱动序列化，不再盲发 delay(20) | v1.2 |
| 2 | GATT callback NPE | componentDelegate 移到 server/clientManager 之前初始化 | v1.2 |
| 3 | 构造函数缺逗号 | BluetoothGattClientManager.kt 构造器补逗号 | v1.2 |
| 4 | 频道 CHANNEL TLV type 冲突 | 0x04 → 0x05，与 GossipDIRECT_NEIGHBORS 冲突 | v1.2 |
| 5 | 直连设备不显示跳数标签 | 原条件 minHopCount > 0 → 始终显示（0 显示"直连"）| v1.1 |
| 6 | 波形跟随麦克风振幅 | 改为荧光绿扫描动画（80ms/格，往返）| v1.2 |
| 7 | PTT 无时长限制 | 加 15 秒上限 + 10 秒橙色倒计时 | v1.2 |
| 8 | PTT 超时不处理 | 超时自动发送 + Cooldown 2 秒冷却 | v1.2 |
| 9 | TopStatusBar 列宽不固定 | 三列各占 1/3（weight(1f)）| v1.2 |
| 10 | 在线人数无"人在线"后缀 | 改为"X人在线"格式 + 绿点间距 4dp | v1.2 |
| 11 | 冷却状态文字错误 | "正在收听" → "冷却中..."（Cooldown 时）| v1.2 |
| 12 | 发射功率偏低 | 默认 BALANCED → PERFORMANCE（HIGH）| v1.2 |
| 13 | 语音码率过高 | 16kbps → 8kbps，节省一半流量 | v1.2 |
| 14 | TTL 5 跳太多 | 改为 TTL=3 跳，减少网络负载 | v1.3 |
| 15 | P2P 超时 10s 太慢 | 改为 5s，快速感知掉线 | v1.3 |
| 16 | 多跳超时 25s 太慢 | 改为 15s，容忍转发延迟 | v1.3 |
| 17 | 清理间隔 5s 太慢 | 改为 3s，更快回收失效节点 | v1.3 |
| 18 | 分片超时 45s 太慢 | 改为 25s，适配高速拓扑变化 | v1.3 |
| 19 | lcd_0~9.png 死资源 | 删除 10 个未引用位图 | v1.2 |
| 20 | 三星 GPS 权限 | 需手动在系统设置授予"精确位置"权限 | v1.0 |
| 21 | MIUI 音频路由 | SoundPool 路由不稳定 → ToneGenerator | v1.0 |
| 22 | beep 录入语音 | 启麦延迟 150ms 再录音 | v1.0 |

### 8.2 待优化（Roadmap）

| 功能 | 优先级 | 状态 |
|------|--------|------|
| ANNOUNCE 广播周期自适应（车速快时更频繁）| 高 | TODO |
| GPS 位置广播自适应（移动时更频繁）| 高 | TODO |
| RSSI 滑动窗口平滑 | 中 | TODO |
| SCAN 模式动态调整 | 中 | TODO |
| 方向角阈值过滤 | 低 | TODO |
| EncryptionService 死代码清理 | 中 | TODO |
| MAX_CONNECTIONS 动态调整 | 低 | TODO |

---

## 九、构建与部署

### 9.1 构建

```bash
cd /Users/macbook/.qclaw/workspace/CarCQ-Android

# Debug 构建
./gradlew assembleDebug

# Release 构建
./gradlew assembleRelease
```

> **第三方依赖：** （已移除 jpinyin，头像不再需要拼音转换）
>
> **APP 图标：** `app/src/main/res/mipmap-*/` 和 `app/src/main/res/drawable/`，深藏蓝背景(#0B1E3D) + 白色 CQ 字母，DJI Mimo 风格

### 9.2 输出

| 类型 | 路径 | 大小 |
|------|------|------|
| Debug | `app/build/outputs/apk/debug/app-universal-debug.apk` | 36MB |
| Release arm64 | `app/build/outputs/apk/release/app-arm64-v8a-release.apk` | 3.5MB |
| Release arm64 (未签) | `...-arm64-v8a-release-unsigned.apk` | 3.5MB |

**签名命令：**
```bash
/Users/macbook/Library/Android/sdk/build-tools/35.0.0/apksigner sign \
  --ks ~/.android/debug.keystore \
  --ks-pass pass:android \
  --key-pass pass:android \
  --out app-arm64-v8a-release.apk \
  app-arm64-v8a-release-unsigned.apk
```

### 9.3 安装

```bash
# 查看设备
adb devices

# Debug 安装
adb -s <device-id> install -r app/build/outputs/apk/debug/app-universal-debug.apk

# Release 安装（小米15/华为）
adb -s 4b54403f install -r app-arm64-v8a-release.apk

# 启动应用
adb -s <device-id> shell am start -n com.carcq.android/com.carcq.android.MainActivity
```

### 9.4 日志查看

```bash
adb logcat | grep -E "CarCq|Mesh|Voice|Location"
adb logcat | grep -E "▶ 播放|录音|📍 位置|🗑️ 已删除"
```

---

## 十、代码清理记录

### 10.1 删除内容

**从 bitchat 继承但不需要的功能：**
- Nostr 网络（WebSocket 中继）
- Tor 匿名网络
- Favorites 收藏
- Geohash UI（保留 Geohash.kt 算法）
- Verification 验证
- Chat UI（ChatScreen, ChatViewModel 等）
- Sheet UI（AboutSheet, VerificationSheet 等）
- MediaSendingManager
- MatrixEncryptionAnimation
- jniLibs (libarti_android.so, 21MB)
- 多语言（保留 values/ 和 values-zh-rCN/）
- lcd_0~9.png（10 个位图）

**已清理的死代码（v1.2）：**
- StoreForwardManager — 整文件删除（0 调用）
- SeenMessageStore — 整文件删除（0 调用）
- BinaryEncodingUtils — 整文件删除（0 调用）
- SecureIdentityStateManager — 16 个死函数删除（-151 行）
- NoiseChannelEncryption.kt — 5 个死函数（-66 行）
- FileUtils.kt — 6 个死函数（-174 行）
- EncryptionService.kt — 部分死函数（-94 行）
- CarCqMessage — isPrivate / recipientNickname 字段（-26 行）

**统计：**
- Kotlin 文件：185 → 83（删除 102 个）
- 代码行数：累计减少 1200+ 行
- 项目大小：577MB → 411MB（减少 166MB）

---

## 十一、交接清单

### 11.1 开发环境
- [ ] Android Studio + JDK 17
- [ ] Android SDK (build-tools 34/35, platforms android-34/35)
- [ ] 两台以上测试设备

### 11.2 关键文件索引
| 文件 | 职责 |
|------|------|
| CarCqViewModel.kt | PTT 状态机、播放队列 |
| CarCqMainScreen.kt | Compose UI（TopStatusBar、成员列表、PTT 按钮、波形）|
| BluetoothMeshService.kt | Mesh 网络核心 |
| BluetoothPacketBroadcaster.kt | 分片广播（回调驱动）|
| VoiceRecorder.kt | 录音（16kHz/8kbps AAC）|
| GeoUtils.kt | 距离方向计算 |
| AppConstants.kt | 参数配置中心 |
| NicknameStorage.kt | 昵称持久化 |
| docs/PRD.md | 产品需求文档（v1.2）|

### 11.3 Git 版本锚点
| 锚点 | Commit | 说明 |
|------|--------|------|
| `main` | 16c00d5 | 最新（含 PRD.md）|
| `v1.0-pre-channel` | 8b9656c | 频道功能开发前完整稳定基线 |
| `v1.3-ble-write-fix` | 1eb472d | BLE 分片回调驱动修复 |

---

## 附录 A：关键决策记录

| 决策 | 原因 | 版本 |
|------|------|------|
| PTT 不用抢占协议 | 多跳延迟会误杀合理说话机会 | v1.0 |
| 播放完保留语音文件 | VoiceStorageManager管理，接收(.aac)和录音(.m4a)各200条，超量删最旧180条 | v1.4 |
| GPS 优先 + Mesh fallback | 室内 GPS 精度差，需备用方案 | v1.0 |
| VOICE_COMMUNICATION 降噪 | 平台级降噪，不靠高码率 | v1.0 |
| 所有音频统一 STREAM_MUSIC | 华为等设备 STREAM_VOICE_CALL 默认静音，统一媒体流可靠 | v1.4 |
| USAGE_MEDIA 播放 | 车载需外放，非听筒 | v1.0 |
| 16kHz/8kbps | 用户选择，BLE Mesh 友好 | v1.2 |
| PTT 提示音用 ToneGenerator | MIUI SoundPool 音频路由不稳定 | v1.0 |
| 提示音改用 STREAM_MUSIC | STREAM_VOICE_CALL 在华为设备无声 | v1.4 |
| 启麦延迟 150ms 再录音 | 避免 ToneGenerator beep 被录入 | v1.0 |
| 跳数 = 3 - receivedTTL | TTL=3，每跳 TTL-1，hopCount = 3 - receivedTTL | v1.2 |
| 直连=0跳始终显示标签 | 原条件 minHopCount > 0 导致直连设备不显示 | v1.1 |
| 昵称用 DataStore 持久化 | 切换会话/重启后保留昵称 | v1.0 |
| 头像中文显示第一个字 | 直观识别，英文首字母大写，移除jpinyin | v1.4 |
| CHANNEL TLV type = 0x05 | 原 0x04 与 GossipDIRECT_NEIGHBORS 冲突 | v1.2 |
| BLE 分片回调驱动 | delay(20) 盲发丢片，改为等回调再发下一片 | v1.2 |
| 码率 16kbps→8kbps | 节省一半流量，15 秒 ~15KB | v1.2 |
| PTT 录音 15 秒上限 | 防止长时间录音产生大文件 | v1.2 |
| TTL 5→3 跳 | 减少网络负载，高速环境拓扑变化快 | v1.3 |
| 高速场景参数缩短 | P2P 5s/多跳 15s/清理 3s/分片 25s | v1.3 |
| 默认 PERFORMANCE 模式 | HIGH 功率增加通信距离，牺牲续航 | v1.2 |
| 三列固定 1/3 宽度 | 在线人数文字变化不挤占频道号 | v1.2 |
| 波形扫描动画替代振幅 | 用户要求不再跟随麦克风振幅 | v1.2 |
| GPS bearing 替代磁力计 | 车内金属干扰磁力计不可靠，改用 GPS 移动方向 | v1.3 |
| 语音文件独立200条上限 | 接收(.aac)和录音(.m4a)各200条，超量删180条 | v1.4 |
| 提示音改 STREAM_MUSIC | 华为 STREAM_VOICE_CALL 无声，统一用媒体流 | v1.4 |
| 移除 jpinyin 依赖 | 头像中文首字母不依赖外部库 | v1.4 |
| 日志错误修复 | ANNOUNCE 日志 30s→5s，与实际一致 | v1.5 |
| RSSI 突变检测移除 | 车载场景信号波动大，改用 STALE 超时检测 | v1.5 |

---

## 附录 B：测试用例

### B.1 PTT 功能
- [ ] 按下 PTT 开始录音（ToneGenerator 提示音，150ms 后开始）
- [ ] 松开 PTT 发送语音
- [ ] 15 秒超时自动发送
- [ ] 10 秒显示橙色倒计时"还剩5秒"
- [ ] 超时后按钮变灰，显示"冷却中..."
- [ ] 冷却 2 秒后恢复 Idle
- [ ] 对方收到语音自动播放
- [ ] 播放时 PTT 锁定
- [ ] 录音中收到语音入队
- [ ] 播放中收到语音入队

### B.2 BLE Mesh
- [ ] 两台设备自动发现（显示在成员列表）
- [ ] 语音包正确传输
- [ ] 多跳中继（需 3 台设备）
- [ ] Noise 加密握手
- [ ] 断线自动重连
- [ ] P2P 5 秒内检测掉线

### B.3 距离方向
- [ ] GPS 位置获取
- [ ] 距离计算正确（km/m）
- [ ] 行驶中方向箭头基于行驶方向（非正北）
- [ ] 停车时方向箭头回退到正北
- [ ] 方向箭头正确旋转（8 方向）
- [ ] 跳数正确显示（直连/多跳）

### B.4 频道功能
- [ ] 频道输入弹窗正常打开
- [ ] 4 位数字输入正确
- [ ] 切换频道后成员列表过滤
- [ ] 不同频道成员互不可见

### B.5 语音质量
- [ ] 录音清晰（VOICE_COMMUNICATION 降噪）
- [ ] 播放清晰
- [ ] 波形扫描动画正常（荧光绿，往返）
- [ ] 文件大小合理（8kbps，15 秒 ~15KB）

---

## 附录 C：相关文档

| 文档 | 路径 | 说明 |
|------|------|------|
| 本交接文档 | `HANDOVER.md` | 项目技术文档（本文档）|
| 产品需求文档 | `docs/PRD.md` | 用户可见/可交互内容完整描述 |
| 频道功能设计 | `CHANNEL_DESIGN.md` | v1.2 频道功能设计文档 |

---

**文档结束**
