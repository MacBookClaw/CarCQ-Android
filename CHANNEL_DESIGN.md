# CarCQ 频道功能设计文档
**版本：** 1.1
**日期：** 2026-04-15
**状态：** 设计中
**更新：** 补充跨设备同步机制（LEAVE 公告 + 立即广播 + 时序分析）

---

## 一、需求概述

在现有 BLE Mesh 网络基础上，引入**频道（Channel）** 概念：

- 频道码：**4 位数字**（0000–9999），默认 `0000`
- **转发：** 所有节点继续参与接收和转发（不变），频道码不影响 Mesh 路由
- **可见性：** 成员列表仅显示与本机**相同频道**的节点
- **播放：** 仅播放与本机**相同频道**用户的语音消息
- **跨设备兼容：** 频道码通过 TLV 扩展字段携带，旧设备忽略，不影响互通

```
车队 A（频道 1234）← ─ ─ ─ BLE Mesh ─ ─ ─ → 车队 B（频道 5678）
  ↓                                               ↓
 看不到对方节点                             看不到对方节点
 听不到对方语音                             听不到对方语音
 但通过 Mesh 节点中继转发                   但通过 Mesh 节点中继转发
```

---

## 二、设计原则

1. **Mesh 路由不变** — 转发层完全不感知频道，转发效率不变
2. **向后兼容** — 旧设备（无频道字段）可与新设备互通，自动归入"默认频道"
3. **过滤在本地** — 频道过滤发生在 UI 层和数据消费层，不改动二进制协议头
4. **频道可切换** — 用户可随时切换频道，切换后立即生效

---

## 三、数据流总图

```
发送端（PTT 松开）
────────────────────────────────────────────────────────────
VoiceRecorder.record() → AAC 字节
    ↓
BluetoothMeshService.sendVoiceMessage(audioBytes)
    ↓
CarCqFilePacket(fileName, fileSize, "audio/aac", audioBytes).encode()
    ↓
ConnectionManager.broadcastPacket(rawBytes)   ← 不含频道信息
    ↓
Mesh 网络转发（TTL=5）

接收端
────────────────────────────────────────────────────────────
BluetoothMeshService → PacketProcessor → MessageHandler
    ↓
CarCqFilePacket.decode(payload)   ← 不含频道信息
    ↓
→ 查 PeerManager 中该 senderPeerID 的频道码
   ↓
   ┌─ 频道匹配 → saveIncomingFile → CarCqMessage → 播放队列
   └─ 频道不匹配 → 丢弃（不保存，不通知）
```

**关键：** 语音包本身不携带频道信息，频道信息从 `IdentityAnnouncement` 中获取，在 `PeerManager` 中存储。

---

## 四、详细改动

### 4.1 数据模型

#### 4.1.1 IdentityAnnouncement — 新增 TLV 字段

路径：`app/src/main/java/com/carcq/android/model/IdentityAnnouncement.kt`

在 TLV 枚举中新增：

```kotlin
private enum class TLVType(val value: UByte) {
    NICKNAME(0x01u),
    NOISE_PUBLIC_KEY(0x02u),
    SIGNING_PUBLIC_KEY(0x03u),
    CHANNEL(0x04u);   // ← 新增：4 位频道码（UTF-8，"0000"~"9999"）
}
```

编码时附上频道 TLV：

```kotlin
fun encode(): ByteArray? {
    // ... 现有编码逻辑 ...

    // 频道 TLV（可选，默认 "0000"）
    val channelData = channelCode.toByteArray(Charsets.UTF_8)
    if (channelData.size > 255) return null
    result.add(TLVType.CHANNEL.value.toByte())
    result.add(channelData.size.toByte())
    result.addAll(channelData.toList())

    return result.toByteArray()
}
```

解码时兼容旧格式（无 CHANNEL TLV 时默认为 "0000"）：

```kotlin
// 在 decode() 的 when 中添加：
TLVType.CHANNEL -> {
    channelCode = String(value, Charsets.UTF_8)
}
```

#### 4.1.2 IdentityAnnouncement — 新增字段

```kotlin
data class IdentityAnnouncement(
    val nickname: String,
    val noisePublicKey: ByteArray,
    val signingPublicKey: ByteArray,
    val channelCode: String = "0000"   // ← 新增，默认 "0000"
)
```

#### 4.1.3 PeerManager — 存储频道码

路径：`app/src/main/java/com/carcq/android/mesh/PeerManager.kt`

```kotlin
data class PeerInfo(
    // ... 现有字段 ...
    val channelCode: String = "0000",   // ← 新增
    val lastAnnounceTime: ULong,
    val directPeers: Set<String>,
    val hopCount: Int,
    val minHopCount: Int = 0             // 已有
)

// 查找同频道成员
fun getPeersInChannel(channel: String): List<PeerInfo> = peers.values.filter { it.channelCode == channel }

// 获取指定节点的频道码
fun getPeerChannel(peerID: String): String = peers[peerID]?.channelCode ?: "0000"
```

#### 4.1.4 PeerInfoStorage — 持久化频道码

路径：`app/src/main/java/com/carcq/android/mesh/PeerInfoStorage.kt`

```kotlin
// 现有存储扩展：增加 channelCode 字段
data class PeerInfoRecord(
    val peerID: String,
    val nickname: String,
    val channelCode: String = "0000",   // ← 新增
    // ... 其他字段 ...
)
```

---

### 4.2 协议层

#### 4.2.1 广播 Announcement — 携带频道码

路径：`app/src/main/java/com/carcq/android/mesh/BluetoothMeshService.kt`

```kotlin
fun sendBroadcastAnnounce() {
    // 从本地存储读取我的频道码
    val myChannel = channelStorage.getMyChannel()   // 默认 "0000"
    
    val announcement = IdentityAnnouncement(
        nickname = myNickname,
        staticKey = myStaticPublicKey,
        signingKey = mySigningPublicKey,
        channelCode = myChannel       // ← 携带频道码
    )
    
    // ... 其余逻辑不变 ...
}
```

**注：** Announcement 每 30 秒周期性广播一次（`delay(30000)`）。频道切换后下一次广播需等最多 30 秒，期间其他设备不知道频道已变化，故需要 `forceBroadcastAnnounce()` 立即广播。

#### 4.2.2 Announcement 处理 — 解析频道码

路径：`app/src/main/java/com/carcq/android/mesh/PeerManager.kt`

```kotlin
fun updateFromAnnouncement(
    peerID: String,
    nickname: String,
    directPeers: Set<String>,
    timestamp: ULong,
    channelCode: String = "0000"    // ← 新增参数
) {
    val existing = peers[peerID]
    peers[peerID] = PeerInfo(
        // ... 其他字段 ...
        channelCode = channelCode,  // ← 存入 PeerInfo
        lastAnnounceTime = timestamp,
        directPeers = directPeers
    )
}
```

---

### 4.3 存储层

#### 4.3.1 ChannelStorage — 频道持久化

新建文件：`app/src/main/java/com/carcq/android/storage/ChannelStorage.kt`

```kotlin
class ChannelStorage(private val dataStore: DataStore<DataStorePreferences>) {
    
    companion object {
        private val CHANNEL_KEY = stringPreferencesKey("my_channel_code")
        const val DEFAULT_CHANNEL = "0000"
        const val CHANNEL_PATTERN = "^[0-9]{4}$"
    }

    val myChannel: Flow<String> = dataStore.data
        .map { it[CHANNEL_KEY] ?: DEFAULT_CHANNEL }

    suspend fun setChannel(channel: String) {
        require(channel.matches(CHANNEL_PATTERN.toRegex())) { "频道码必须是4位数字" }
        dataStore.edit { it[CHANNEL_KEY] = channel }
    }
}
```

**依赖：** 复用现有 `DataStore`（`NicknameStorage` 已引入 `Preferences.DataStore`），无需新增依赖。

---

### 4.4 消息处理层

#### 4.4.1 MessageHandler — 频道过滤

路径：`app/src/main/java/com/carcq/android/mesh/MessageHandler.kt`

```kotlin
// 在 FILE_TRANSFER 处理中，添加频道过滤：

com.carcq.android.model.NoisePayloadType.FILE_TRANSFER -> {
    val file = com.carcq.android.model.CarCqFilePacket.decode(noisePayload.data)
    if (file != null) {
        // 获取发送者频道
        val senderChannel = delegate?.getMyChannel() ?: "0000"  // ← 本机频道
        val peerChannel = peerManager.getPeerChannel(peerID)    // ← 发送者频道
        
        if (peerChannel != senderChannel) {
            Log.d(TAG, "🔇 Voice from channel $peerChannel ignored (my channel: $senderChannel)")
            return   // ← 直接丢弃，不保存，不播放
        }
        
        // 频道匹配，正常处理
        val savedPath = FileUtils.saveIncomingFile(appContext, file)
        // ... 其余逻辑不变 ...
    }
}
```

**同样修改** 另外两处 FILE_TRANSFER 处理（broadcast 和 private）。

#### 4.4.2 MessageHandlerDelegate — 新增接口

```kotlin
interface MessageHandlerDelegate {
    fun getMyNickname(): String?
    fun getMyChannel(): String?   // ← 新增：返回本机当前频道码
    fun onMessageReceived(message: CarCqMessage)
    fun onPeerUpdated(peerID: String, peerInfo: PeerInfo)
}
```

---

### 4.5 ViewModel 层

#### 4.5.1 CarCqViewModel — 频道状态

```kotlin
// 频道状态
val myChannel = channelStorage.myChannel
    .stateIn(viewModelScope, SharingStarted.Eagerly, "0000")

// 成员列表过滤：只显示同频道成员
val filteredMembers: StateFlow<List<PeerInfo>> = 
    combine(
        peerManager.peers,
        meshService.peerHopCounts,   // 已有
        myChannel                   // ← 新增
    ) { allPeers, hopCounts, channel ->
        allPeers.values
            .filter { it.channelCode == channel }   // ← 频道过滤
            .sortedBy { it.nickname }
    }
    .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

// 频道切换方法
fun setChannel(channel: String) {
    viewModelScope.launch {
        channelStorage.setChannel(channel)
        // 通知 BluetoothMeshService 立即重新广播 Announcement
        meshService.forceBroadcastAnnounce()
    }
}
```

---

### 4.6 UI 层

#### 4.6.1 TopStatusBar — 频道号替代 CarCQ 文字

**路径：** `app/src/main/java/com/carcq/android/ui/CarCqMainScreen.kt`（TopStatusBar 内联）

**改动：** 原 TopStatusBar 左侧 "CarCQ" 文字替换为 **4 位频道号**，点击弹出九宫格输入界面。

```kotlin
@Composable
fun TopStatusBar(
    isConnected: Boolean,
    peerCount: Int,
    myNickname: String,
    channel: String,            // ← 新增：4位频道码
    onAvatarClick: () -> Unit,
    onChannelClick: () -> Unit,  // ← 新增：点击频道号
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 左：频道号（替代原 CarCQ 文字）
        Text(
            text = channel,    // ← 直接显示 "0001" 而非 "CarCQ"
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clickable { onChannelClick() }
                .padding(vertical = 4.dp, horizontal = 8.dp)
        )
        
        // 中间：头像（不变）
        // ...
        
        // 右：连接状态 + 人数（不变）
        // ...
    }
}
```

**视觉要点：**
- 频道号用 `headlineMedium` + `Bold`，视觉权重与原 "CarCQ" 一致
- 点击区域加上 padding，方便手指触达
- 频道号颜色与主题色一致，暗示可交互

#### 4.6.2 ChannelKeypadDialog — 九宫格频道输入

**设计核心：** 不需要文本框、不需要保存按钮，输满 4 位自动保存并关闭。

```kotlin
@Composable
fun ChannelKeypadDialog(
    currentChannel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var input by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("频道") },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 当前输入显示：4 个格子，已输入的显示数字，未输入的显示下划线
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(4) { index ->
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .border(
                                    width = 1.5.dp,
                                    color = if (index < input.length) 
                                        MaterialTheme.colorScheme.primary 
                                    else 
                                        MaterialTheme.colorScheme.outline,
                                    shape = RoundedCornerShape(8.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (index < input.length) {
                                Text(
                                    text = input[index].toString(),
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            } else {
                                Text(
                                    text = "_",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = MaterialTheme.colorScheme.outline
                                )
                            }
                        }
                    }
                }

                // 九宫格数字键盘（1-9 + 退格 + 0）
                // ┌───┬───┬───┐
                // │ 1 │ 2 │ 3 │
                // ├───┼───┼───┤
                // │ 4 │ 5 │ 6 │
                // ├───┼───┼───┤
                // │ 7 │ 8 │ 9 │
                // ├───┼───┼───┤
                // │   │ 0 │ ⌫ │  ← 左下角空，退格在右
                // └───┴───┴───┘
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val rows = listOf(
                        listOf("1", "2", "3"),
                        listOf("4", "5", "6"),
                        listOf("7", "8", "9"),
                        listOf("", "0", "⌫")    // 左下空, ⌫=退格在右
                    )
                    rows.forEach { row ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            row.forEach { key ->
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .then(
                                            if (key.isNotEmpty()) 
                                                Modifier.clickable {
                                                    when {
                                                        key == "⌫" && input.isNotEmpty() -> {
                                                            input = input.dropLast(1)
                                                        }
                                                        key.isNotEmpty() && key != "⌫" 
                                                            && input.length < 4 -> {
                                                            input += key
                                                            // ← 输满4位自动保存
                                                            if (input.length == 4) {
                                                                onConfirm(input)
                                                            }
                                                        }
                                                    }
                                                }
                                            else Modifier
                                        )
                                        .background(
                                            color = if (key.isNotEmpty()) 
                                                MaterialTheme.colorScheme.surfaceVariant 
                                            else 
                                                Color.Transparent,
                                            shape = RoundedCornerShape(12.dp)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (key.isNotEmpty()) {
                                        Text(
                                            text = key,
                                            style = if (key == "⌫") 
                                                MaterialTheme.typography.titleLarge 
                                            else 
                                                MaterialTheme.typography.headlineMedium,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { /* 无需保存按钮，4位自动保存 */ },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
```

**交互流程：**

```
点击频道号(如 "0001")
    ↓
弹出九宫格对话框，输入区显示 "____"
    ↓
按数字键 → 依次填入： "0___" → "00__" → "000_" → "0001"
    ↓
第4位输入瞬间 → 自动调用 onConfirm("0001")
    ↓
ViewModel.setChannel("0001") → DataStore 保存 → forceBroadcastAnnounce()
    ↓
对话框关闭，主界面左侧显示 "0001"
```

**退格行为：** 按 ⌫ 删除最后一位，如 "000_" → "00__"
**取消行为：** 点"取消"或点对话框外部关闭，不保存任何修改
**无确认按钮：** 输满 4 位即自动触发保存，减少操作步骤

#### 4.6.3 成员列表 — 频道标签（可选）

如果需要，可以显示成员的频道（用于调试或多人多频道场景）：

```kotlin
Text(
    text = "[${peer.channelCode}] ${peer.nickname}",
    style = MaterialTheme.typography.bodyMedium
)
```

**默认不显示**（用户只需知道同频道的人，因为不同频道的人在列表中本来就被过滤了）。

---

### 4.7 CarCqMainScreen — 频道状态联动

```kotlin
val myChannel by viewModel.myChannel.collectAsState()
val filteredMembers by viewModel.filteredMembers.collectAsState()

// 成员列表
MemberList(
    members = filteredMembers,
    myChannel = myChannel
)

// SpeakerOverlay 中跳数标签保持不变（不涉及频道）
```

### 4.8 三处显示逻辑区分（频道过滤 vs 不过滤）

频道功能引入后，不同位置的数据源和过滤逻辑**不能混淆**，必须严格区分：

| 显示位置 | 数据源 | 是否频道过滤 | 说明 |
|---------|--------|------------|------|
| 主页面 "X人在线" | `filteredMembers.size` | ✅ **是** | 只显示同频道可见人数 |
| 通知栏 "Mesh运行中—X个节点" | `PeerManager.getActivePeerCount()` | ❌ **否** | 显示实际 Mesh 节点总数，反映网络健康状态 |
| 成员列表用户名后跳数 | `PeerManager` 的 `hopCount` | ❌ **否** | 真实 Mesh 跳数（`5 - receivedTTL`），即使通过不同频道节点中继也如实显示 |

**实现注意事项：**

```kotlin
// CarCqMainScreen.kt — 主页面人数（过滤后）
TopStatusBar(
    peerCount = filteredMembers.size,  // ← 用 filteredMembers，不是 allPeers
    ...
)

// MeshForegroundService.kt — 通知栏节点数（不过滤）
val count = meshService?.getActivePeerCount() ?: 0  // ← 已经是全部节点
val notification = buildNotification(count)

// CarCqMainScreen.kt — 成员列表跳数（真实值，已自然满足）
// filteredMembers 中每个 peer 的 minHopCount 来自 PeerManager
// PeerManager 跟踪所有节点，hopCount 与频道无关
```

**设计理由：**
- 主页面人数只关心"我能跟谁说话"，所以是同频道人数
- 通知栏节点数反映 Mesh 网络规模和中继覆盖能力，用户需要知道总共有多少节点在参与 Mesh（即使有些是别的频道）
- 跳数是物理拓扑信息，用户需要知道对方实际经过几跳中继才到达，跟频道无关

---

## 五、频道切换完整流程（含跨设备同步）

```
用户点击状态栏 "频道 1234"
    ↓
弹出 ChannelEditDialog
    ↓
用户输入 "5678" → 点击确定
    ↓
viewModel.setChannel("5678")
    ↓
┌──────────────────────────────────────────────┐
│  1. meshService.sendLeaveAnnounce()           │  ← 立即退网（旧频道 0000）
│     → 其他设备收到 LEAVE → 移除本机 PeerInfo   │
│     → 本机从其他设备成员列表消失 ✅            │
└──────────────────────────────────────────────┘
    ↓（间隔 100ms）
┌──────────────────────────────────────────────┐
│  2. channelStorage.setChannel("5678")         │  ← 持久化新频道
└──────────────────────────────────────────────┘
    ↓（立即）
┌──────────────────────────────────────────────┐
│  3. meshService.forceBroadcastAnnounce()      │  ← 连发 3 次，间隔 300ms
│     → 其他设备收到 ANNOUNCE(ch=5678)          │
│     → PeerManager 更新本机频道为 5678         │
│     → filteredMembers 重新过滤                │
│     → 新频道同频道成员出现在列表 ✅            │
└──────────────────────────────────────────────┘
    ↓
本机 UI：成员列表动画过渡到频道 5678 的成员
```

### 5.1 forceBroadcastAnnounce() 实现

路径：`app/src/main/java/com/carcq/android/mesh/BluetoothMeshService.kt`

```kotlin
/**
 * 立即广播 Announcement（连发 3 次，确保可靠到达）
 * 用于频道切换、昵称变更等需要立即通知的场景
 */
fun forceBroadcastAnnounce() {
    serviceScope.launch {
        repeat(3) { index ->
            sendBroadcastAnnounce()
            Log.d(TAG, "Force announce $index/3 sent")
            delay(300)  // 间隔 300ms
        }
    }
}
```

**效果：**
- 邻居设备：**~300ms** 内收到新 ANNOUNCE
- 二跳设备（通过中继）：约 **600ms–1.5s**（取决于跳数和 relay 延迟）
- 对比原来：最多等 **30 秒**才发下一次周期性 ANNOUNCE

### 5.2 sendLeaveAnnounce() 实现

路径：`app/src/main/java/com/carcq/android/mesh/BluetoothMeshService.kt`

复用现有的 `MessageType.LEAVE`（第 1134 行已存在）：

```kotlin
/**
 * 发送退网公告，让其他设备立即移除本机
 * 切换频道前调用，确保从旧频道列表中消失
 */
private fun sendLeaveAnnounce() {
    val myPeerId = getMyPeerId() ?: return
    val leavePayload = buildAnnouncementPayload(type = MessageType.LEAVE)
    val encoded = noiseCodec.encode(myPeerId, meshKeys!!, null, leavePayload)
    if (encoded != null) {
        broadcastEncrypted(encoded)
        Log.d(TAG, "Leave announce sent")
    }
}
```

**效果：**
- 其他设备收到 LEAVE → `PeerManager.removePeer(myPeerId)`
- 本机立即从所有设备的成员列表消失
- 避免出现"频道已切换但列表中还残留"的体验问题

### 5.3 setChannel() 完整实现

路径：`app/src/main/java/com/carcq/android/ui/CarCqViewModel.kt`

```kotlin
fun setChannel(channel: String) {
    viewModelScope.launch {
        val oldChannel = channelStorage.getChannel()
        if (oldChannel == channel) return@launch

        // 1. 先退网（其他设备立即移除本机）
        meshService.sendLeaveAnnounce()
        delay(100)  // 等待 LEAVE 发送

        // 2. 切换频道并持久化
        channelStorage.setChannel(channel)

        // 3. 立即广播新频道（邻居立即可见新频道的本机）
        meshService.forceBroadcastAnnounce()

        Log.i(TAG, "Channel changed: $oldChannel → $channel")
    }
}
```

---

## 六、跨设备同步时序分析

### 6.1 完整时序图

```
设备 A（改频道）                    设备 B（本机频道 0000）
      │                                   │
      │  sendLeaveAnnounce()               │
      │ ──────────────────────────────────→│ LEAVE(A)
      │                                   │  PeerManager.removePeer(A)
      │                                   │  B 的成员列表立即移除 A ✅
      │  setChannel("5678")                |
      |  forceBroadcastAnnounce() (x3)     |
      │ ──────────────────────────────────→│ ANNOUNCE(A, ch=5678)
      │                                   │  PeerManager.update(A, ch=5678)
      │                                   │  filteredMembers 重算
      │                                   |  A 不在频道 0000 → 不显示 ✅
```

### 6.2 时序延迟分析

| 步骤 | 最快 | 最慢 | 说明 |
|------|------|------|------|
| LEAVE 送达邻居 | ~0ms | ~300ms（首次 force） | forceBroadcastAnnounce 连发 3 次 |
| ANNOUNCE 送达邻居 | ~300ms | ~600ms（最后一次 force） | 连发 3 次，第 3 次后完全到达 |
| 二跳设备收到 | ~600ms | ~1.5s | relay 延迟累加 |
| 全网扩散（5 跳） | ~1.5s | ~5s | 链路质量差时更长 |
| **优化前**（等周期广播） | **30s** | **30s** | 原来最坏等 30s 才发下一次 |

### 6.3 语音漏播窗口（无法消除）

时序窗口：

```
T=0    A 开始发语音（ch=0000）
T=1    A 切换到 5678，发出 LEAVE + force ANNOUNCE
T=2    B 收到 A 的语音包（FILE_TRANSFER）
T=3    B 收到 A 的 ANNOUNCE(ch=5678)
```

- T2 时 B 的 PeerManager 里 A 还是 ch=0000 → **这条语音会被播放**（漏播 1 条）
- T3 后 A 发的新语音 → PeerManager 已更新为 ch=5678 → **被正确过滤**

**这是协议层面的根本限制**（语音包不携带频道码）。最多漏播 1 条，且仅在切换瞬间有正在传输的语音时才发生，容忍度可接受。

---

## 七、向后兼容性

| 场景 | 行为 |
|------|------|
| 新设备 ↔ 新设备（不同频道） | 看不到对方，语音不互通，但 Mesh 路由正常 |
| 新设备 ↔ 旧设备（无频道字段） | 新设备收到旧设备 Announcement → channelCode 默认 "0000"，视为同频道 |
| 旧设备 ↔ 旧设备 | 无变化，完全兼容 |
| 升级后首次启动 | 频道默认 "0000"，无需额外迁移 |

**兼容性核心：** TLV 解码器对未知 TLV 类型 `continue`（跳过多传字段），旧设备发出的 Announcement 无 CHANNEL TLV，新设备解码时 channelCode 字段取默认值 "0000"。

---

## 八、语音存储管理

### 8.1 设计目标

- 不同频道的语音：完全不写磁盘，直接丢弃
- 同频道的语音：写入 → 播放 → 删除
- 磁盘占用有上限：最多保留 MAX_CACHED_FILES 条播放过的语音，超出后批量删除最旧的
- SSD 寿命：批量删除替代逐条删除，减少小块 I/O

### 8.2 频道过滤前移（核心改动）

**路径：** `app/src/main/java/com/carcq/android/mesh/MessageHandler.kt`

**当前顺序（有问题）：**
```kotlin
val savedPath = FileUtils.saveIncomingFile(appContext, file)  // ❌ 先写磁盘
if (peerChannel != myChannel) {                                // ❌ 后检查频道
    return   // 不同频道 → 文件已保存但永不删除
}
```

**修改后顺序（推荐）：**
```kotlin
// 先检查频道，再决定是否写磁盘
val peerChannel = peerManager.getPeerChannel(peerID)
if (peerChannel != myChannel) {
    Log.d(TAG, "🔇 Voice from channel $peerChannel dropped before save")
    return   // ← 根本不写磁盘，节省空间
}

// 同频道，才写磁盘
val savedPath = FileUtils.saveIncomingFile(appContext, file)
val voiceMsg = CarCqMessage(
    senderPeerID = peerID,
    filePath = savedPath,
    timestamp = System.currentTimeMillis(),
    channelCode = myChannel    // 记录收到时的频道
)
delegate?.onMessageReceived(voiceMsg)
```

三处 FILE_TRANSFER 处理均按此顺序修改（broadcast、private、relay）。

### 8.3 VoiceStorageManager — 批量删除策略

**新建文件：** `app/src/main/java/com/carcq/android/storage/VoiceStorageManager.kt`

```kotlin
object VoiceStorageManager {

    // 最多保留最近 N 条播放过的语音文件
    private const val MAX_CACHED_FILES = 100

    // 每次清理掉最旧的 N 条
    private const val BATCH_DELETE_COUNT = 80

    private const val TAG = "VoiceStorageManager"

    private fun getAllCachedVoiceFiles(): List<File> {
        val voiceDir = FileUtils.getVoiceStorageDir()
        return voiceDir.listFiles { _, name -> name.endsWith(".aac") }
            ?.toList()
            ?: emptyList()
    }

    /**
     * 每次播放完成删除文件后调用，触发批量清理
     */
    fun onFileDeleted(deletedFile: File) {
        val cached = getAllCachedVoiceFiles().sortedBy { it.lastModified() }
        if (cached.size > MAX_CACHED_FILES) {
            val toDelete = cached.take(BATCH_DELETE_COUNT)
            toDelete.forEach { file ->
                val deleted = file.delete()
                Log.d(TAG, "Batch delete: ${file.name} → ${if (deleted) "OK" else "FAILED"}")
            }
            Log.i(TAG, "🗑️ Batch deleted ${toDelete.size} old voice files, " +
                       "remaining: ${cached.size - toDelete.size}")
        }
    }

    /**
     * 启动时清理：删除所有残留的语音文件
     * 防止进程被杀后重新启动时残留大量未清理文件
     */
    fun cleanupOnStartup() {
        val cached = getAllCachedVoiceFiles()
        if (cached.isEmpty()) return
        cached.forEach { it.delete() }
        Log.i(TAG, "🗑️ Startup cleanup: deleted ${cached.size} stale voice files")
    }

    /**
     * 查询当前缓存占用情况（用于调试或 UI 显示）
     */
    fun getCacheStats(): CacheStats {
        val files = getAllCachedVoiceFiles()
        val totalSize = files.sumOf { it.length() }
        return CacheStats(
            fileCount = files.size,
            totalSizeBytes = totalSize,
            totalSizeMB = totalSize / (1024 * 1024.0)
        )
    }

    data class CacheStats(
        val fileCount: Int,
        val totalSizeBytes: Long,
        val totalSizeMB: Double
    )
}
```

**调用时机：**

```kotlin
// CarCqViewModel.kt — 播放完成后
private fun onPlaybackComplete(message: VoiceMessage) {
    message.filePath?.let { path ->
        val file = File(path)
        if (file.exists()) {
            val deleted = file.delete()
            if (deleted) {
                VoiceStorageManager.onFileDeleted(file)  // ← 触发批量清理检查
            }
        }
    }
}
```

### 8.4 存储占用估算

| 场景 | 单条大小 | 最多保留 | 总占用 |
|------|---------|---------|-------|
| 语音（~5s × 16kbps AAC） | ~10 KB | 100 条 | **~1 MB** |
| 语音（~15s 极端） | ~30 KB | 100 条 | **~3 MB** |

即使上限设为 1000 条，磁盘占用也不超过 **10–30 MB**，远低于一张手机照片。

**结论：存储占用完全可控。**

### 8.5 完整存储流程

```
收到语音包
    ↓
PeerManager 查发送者频道
    ↓
┌─ 不同频道 → 直接丢弃（不进队列，不写磁盘）✅
└─ 同频道 → saveIncomingFile → 入播放队列
                                    ↓
                              播放 → 删除文件
                                    ↓
                        VoiceStorageManager.onFileDeleted()
                                    ↓
                        累计 >100 条 → 批量删除最旧的 80 条
```

| 存储指标 | 优化前 | 优化后 |
|---------|-------|-------|
| 不同频道语音 | 写磁盘但不删除（永久残留） | 完全不写磁盘 ✅ |
| 同频道语音 | 播放后立即删除 | 播放后立即删除 + 批量清理兜底 |
| 磁盘上限 | 无（理论上无限增长） | ~1–3 MB（100 条上限） |
| 删除 I/O | 逐条删除 | 批量删除，减少碎片 |

---

## 九、依赖与构建

**新增依赖：** 无（复用现有 DataStore）

**build.gradle.kts（已有，无需修改）：**
```kotlin
implementation("androidx.datastore:datastore-preferences:1.1.1")
implementation("com.github.stuxuhai:jpinyin:1.1.8")
```

---

## 十、改动文件清单

| 文件 | 操作 | 说明 |
|------|------|------|
| `model/IdentityAnnouncement.kt` | 修改 | 新增 CHANNEL TLV(0x04)，新增 channelCode 字段 |
| `model/CarCqFilePacket.kt` | 不改 | 语音包不携带频道 |
| `mesh/PeerManager.kt` | 修改 | PeerInfo 新增 channelCode，新增 `getPeersInChannel()` |
| `mesh/BluetoothMeshService.kt` | 修改 | Announcement 携带频道码；新增 `forceBroadcastAnnounce()`、`sendLeaveAnnounce()` |
| `mesh/MessageHandler.kt` | 修改 | 频道过滤前移到 `saveIncomingFile()` 之前；Delegate 接口新增 `getMyChannel()` |
| `storage/ChannelStorage.kt` | **新建** | DataStore 持久化本机频道码 |
| `storage/VoiceStorageManager.kt` | **新建** | 批量删除策略（MAX=100，批量删80），启动清理，缓存统计 |
| `ui/CarCqViewModel.kt` | 修改 | `myChannel` state，`filteredMembers` 过滤，`setChannel()` 含 LEAVE + force 流程；播放完成调用 `VoiceStorageManager.onFileDeleted()` |
| `ui/CarCqMainScreen.kt` | 修改 | TopStatusBar 左侧 "CarCQ" → 频道号；新增 `ChannelKeypadDialog`；透传 `myChannel`、`onChannelClick` |
| `HANDOVER.md` | 修改 | 记录频道功能 |

---

## 十一、测试用例

| 用例 | 预期结果 |
|------|----------|
| 两台同频道设备 PTT | 正常通话，成员列表互相可见 |
| 两台不同频道设备 PTT | 听不到语音，成员列表互不可见 |
| 新设备 + 旧设备（无频道） | 新设备视为同频道（默认 0000），正常互通 |
| 频道切换 | 成员列表立即更新，语音播放切换 |
| 切换后切回 | 成员列表恢复，同频道设备重新出现 |
| APK 重装 | 频道码从 DataStore 恢复（不重置为 0000） |
| 切换时对方正在说话 | 最多漏播 1 条语音（可接受） |
| 切换时 A 发 LEAVE 后切到新频道 | A 从其他设备成员列表立即消失 |
| 不同频道语音文件 | 根本不写磁盘，网络层直接丢弃 ✅ |
| 同频道语音播放 100 次 | 保留 100 条后触发批量删除，磁盘占用不超 3 MB |
| 进程被杀后重启 | `cleanupOnStartup()` 删除所有残留文件 |
| 切换频道后旧频道队列消息 | 已入队的继续播放完，已存文件播放后删除 |
| 点击主界面频道号 | 弹出九宫格输入对话框 |
| 九宫格输入 4 位数字 | 输满 4 位自动保存并关闭对话框，主界面显示新频道号 |
| 九宫格按 ⌫ | 删除最后一位输入 |
| 九宫格点取消 | 不保存，关闭对话框，频道号不变 |

---

## 十二、已知约束与注意事项

1. **Mesh 网络仍是平的**：跨频道节点参与转发，但不消费对方语音。如果 Mesh 中继节点恰好是对方频道的成员，它仍会转发（这是预期行为）。
2. **频道不加密**：Announcement 的 CHANNEL TLV 是明文传输。恶意的 Mesh 节点可伪造频道 Announcement，冒充他人频道。如需安全加固，可将频道码放入 Noise 加密层（需改协议，复杂得多）。
3. **初始频道选择**：默认 "0000" 是未使用频道中最通用的，建议保留给"公共频道"使用。
4. **语音漏播窗口**：频道切换瞬间最多漏播 1 条语音（协议限制，无法彻底消除）。
5. **forceBroadcastAnnounce 连发 3 次**：确保邻居可靠接收，Mesh 网络质量差时可适当增加次数（改为 5 次）。
6. **跨设备 LEAVE 处理**：其他设备收到 LEAVE 后应立即移除 PeerInfo，不需要等 STALE_PEER_TIMEOUT（45s）超时判定离线。
