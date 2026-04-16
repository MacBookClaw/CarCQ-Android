# CarCQ 产品需求文档（PRD）
**版本：** v1.4
**更新日期：** 2026-04-16
**状态：** 开发中

---

## 1. 产品概述

### 1.1 产品定位
CarCQ 是一款基于 BLE（蓝牙低功耗）Mesh 的车载对讲机应用，实现**无服务器、去中心化**的实时语音通信，适用于车队编队、户外结伴等场景。

### 1.2 核心能力
| 能力 | 说明 |
|------|------|
| PTT 对讲 | 按住说话，松开发送；排队播放 |
| BLE Mesh 多跳 | 最多 3 跳中继，TTL=3 |
| GPS 距离方向 | 实时显示队友距离和方位 |
| 频道隔离 | 4 位数字频道码，同频才互通 |
| 端到端加密 | Noise 协议加密 |

### 1.3 技术规格
| 参数 | 值 |
|------|-----|
| 语音编码 | AAC 16kHz / 8kbps 单声道 |
| BLE MTU | 512 字节 |
| 分片大小 | 469 字节 |
| 最大分片超时 | 25 秒（v1.2 优化后） |
| 最大录音时长 | 15 秒 |
| BLE 广播功率 | HIGH（强制） |
| TTL | 3 跳 |

---

## 2. 权限引导流程（Onboarding）

用户首次打开应用时，依次经过以下引导页面。所有页面支持返回，但返回按钮仅在第一页显示。

### 2.1 页面流程图

```
应用启动
    │
    ▼
┌─────────────────────┐
│  InitializingScreen  │ ←─── 系统权限初始化
│   "初始化中..."      │
└──────────┬──────────┘
           │ 完成
           ▼
┌─────────────────────┐
│ BluetoothCheckScreen │ ←─── 检测蓝牙状态
│  (开启蓝牙/不支持)   │
└──────────┬──────────┘
           │ 开启成功
           ▼
┌─────────────────────┐
│  LocationCheckScreen │ ←─── 检测定位服务
│   (开启定位/不可用)  │
└──────────┬──────────┘
           │ 服务可用
           ▼
┌─────────────────────┐
│ PermissionExplanation │ ←─── 说明权限用途
│    (蓝牙+定位权限)   │
└──────────┬──────────┘
           │ 用户确认
           ▼
    ┌──────┴──────┐
    │ 系统权限弹窗 │
    └──────┬──────┘
           │ 授权完成
           ▼
┌─────────────────────────┐
│ BackgroundLocationScreen │ ←─── 后台定位（可选）
│  "后台定位推荐"         │
└──────────┬──────────────┘
           │ 跳过/完成
           ▼
┌─────────────────────┐
│ BatteryOptimizationScreen│← 电池优化（推荐跳过）
│   (关闭电池优化)     │
└──────────┬──────────┘
           │ 完成/跳过
           ▼
┌─────────────────────┐
│   CarCqMainScreen   │ ←─── 主界面
│     (对讲机)        │
└─────────────────────┘
```

### 2.2 各页面详细说明

#### 2.2.1 初始化页面（InitializingScreen）
**内容：**
- 全屏加载状态
- 标题："正在初始化..."（英文系统显示英文）
- 说明文字："这只需要几秒钟"（`should_take_seconds`）

**状态变化：**
- 初始化完成 → 自动进入蓝牙检测
- 初始化失败 → 显示错误信息 + "重试"按钮

---

#### 2.2.2 蓝牙检测页面（BluetoothCheckScreen）
**检测内容：**
- 设备是否支持 BLE（Bluetooth Low Energy）
- 蓝牙是否已开启

**状态 A：蓝牙未开启**
- 标题："蓝牙 Required"（红色警告色）
- 图标：蓝牙未开启提示
- 说明：CarCQ 需要蓝牙来发现附近用户、创建 Mesh 网络连接、收发消息、无需互联网
- 按钮：「开启蓝牙」→ 调用系统蓝牙开启对话框
- 返回按钮：退出应用

**状态 B：蓝牙不支持**
- 标题："蓝牙 Not Supported"（红色）
- 说明：此设备不支持蓝牙低功耗（BLE），CarCQ 无法运行
- 按钮：「打开设置」或「退出」

**状态 C：蓝牙已开启 → 自动进入定位检测**

---

#### 2.2.3 定位服务检测页面（LocationCheckScreen）
**检测内容：**
- Android 定位服务（GPS / 网络定位）是否开启

**状态 A：定位服务不可用**
- 标题："Location Services Unavailable"
- 说明：定位服务是 Android 标准功能，CarCQ 需要定位服务才能让蓝牙扫描正常工作
- 按钮：「打开设置」→ 跳转系统定位设置

**状态 B：定位服务可用 → 自动进入权限说明页**

---

#### 2.2.4 权限说明页面（PermissionExplanationScreen）
**说明内容：**
- 标题："permissions"
- 两个模块：
  1. **蓝牙（Bluetooth）** 图标
     - 发现附近用户
     - 创建 Mesh 网络连接
     - 收发消息
     - 无需互联网
  2. **定位服务（Location）** 图标
     - 蓝牙设备扫描
     - 发现附近 Mesh 用户
     - Geohash 聊天功能
     - 不追踪、不收集位置
- 隐私说明：从不收集或存储您的位置，隐私安全
- 按钮：
  - 「Grant Permissions」→ 触发系统权限弹窗（蓝牙 CONNECT/SCAN/ADVERTISE + 精确定位）
  - 「Skip for Now」→ 跳过（可能导致功能受限）
- 返回按钮

**系统权限弹窗（Android 运行时）：**
- BLUETOOTH_CONNECT / BLUETOOTH_SCAN / BLUETOOTH_ADVERTISE（Android 12+）
- ACCESS_FINE_LOCATION

---

#### 2.2.5 后台定位说明页面（BackgroundLocationPermissionScreen）
**性质：** 可选，跳过不影响基础功能

**标题：** "Background Location Recommended"

**副标题：** "optional, improves mesh reliability"

**用途说明：**
- 在应用关闭时扫描附近设备
- 重启后重连
- 在后台保持 Mesh 运行

**隐私声明：** "We NEVER collect or store your location. Your privacy is safe."

**设置引导：**
- "When settings opens, choose 'Allow all the time'."
- 按钮：
  - 「Allow Background Location」→ 跳转系统后台定位权限设置
  - 「Skip for Now」→ 跳过

---

#### 2.2.6 电池优化页面（BatteryOptimizationScreen）
**性质：** 推荐跳过，跳过不影响基础功能

**检测状态 A：电池优化已开启（警告）**
- 标题："Battery Optimization Enabled" ⚠️
- 说明：CarCQ 需要在后台运行以维持 Mesh 连接，电池优化可能中断这些连接
- 按钮：
  - 「Disable Battery Optimization」→ 跳转系统电池优化设置
  - 「Skip for Now」→ 跳过

**检测状态 B：电池优化未开启（正常）**
- 标题："Battery Optimization Not Required"
- 说明："CarCQ can run reliably in the background"
- 按钮：「Continue」→ 进入主界面

**检测状态 C：设备不支持电池优化**
- 说明：此设备不需要电池优化设置，CarCQ 将正常运行
- 按钮：「Continue」→ 进入主界面

---

## 3. 主界面（CarCqMainScreen）

主界面是用户日常使用的主要界面，包含顶部状态栏、成员列表和底部 PTT 按钮区域。

### 3.1 顶部状态栏（TopStatusBar）

**布局：** 三列等宽 Row，每列 weight(1f)，保证频道号始终居中

```
┌─────────────┬─────────────────┬─────────────┐
│  头像(40dp) │   频道号(红框)  │  状态+人数  │
│   靠左      │     居中        │    靠右     │
└─────────────┴─────────────────┴─────────────┘
```

**左列 — 头像按钮：**
- 尺寸：40dp 圆形
- 颜色：主题 primary 色
- 内容：中文昵称第一个字（如"张明"→"张"），英文取首字母大写（如"alice"→"A"）
- 点击行为：打开昵称编辑弹窗（NicknameEditDialog）

**中列 — 频道号：**
- 容器：红色边框（1.5dp Color(0xFFE53935)）+ 圆角 8dp
- 内边距：垂直 4dp，水平 10dp
- 字体：26sp，等宽字体（Monospace），letterSpacing 2sp，红色
- 居中显示：4 位数字如 "0001"
- 点击行为：打开频道输入弹窗（ChannelKeypadDialog）

**右列 — 连接状态 + 人数：**
- 连接指示灯：12dp 圆形
  - 在线（isConnected=true）：绿色（#4CAF50）
  - 离线（isConnected=false）：灰色（#9E9E9E）
- 间距：指示灯和文字之间 4dp
- 文字格式：
  - 在线："X人在线"（如 "3人在线"）
  - 离线："离线"

---

### 3.2 成员列表（MemberList）

**触发条件：** connectedPeers 不为空时显示；否则显示空状态文字

**空状态：**
- 全屏居中
- 文字："等待成员加入..."（bodyLarge，onSurfaceVariant 色）

**成员行（MemberRow）：**
每个 Peer 一行，LazyColumn 垂直排列，垂直间距 2dp。

```
┌────────────────────────────────────────────────────┐
│ [头像]  昵称  直连  |  ↑  1.2km  │ ← 方向+距离    │
│  40dp   普通   灰底  │          灰色小字           │
└────────────────────────────────────────────────────┘
```

**成员行结构：**

1. **头像（40dp 圆形）：**
   - 正常状态：主题 primary 色 + 昵称首字母
   - 说话中（isSpeaking=true）：红色（#E53935）高亮

2. **昵称 + 跳数标签（横向排列）：**
   - 昵称：bodyLarge，普通体重
   - 说话中时：Bold + 跳数标签红色背景
   - 跳数标签：
     - "直连"（minHopCount == 0）：灰色背景 surfaceVariant，圆角 4dp
     - "X跳"（minHopCount > 0）：主题 primaryContainer 背景

3. **方向箭头（20dp Canvas）：**
   - 前提：有方向信息（peer.direction 非空）
   - 8 个方向：前方(0°)、右前方(45°)、右侧(90°)、右后方(135°)、后方(180°)、左后方(225°)、左侧(270°)、左前方(315°)
   - 绘制：三角形箭头 + 竖线，根据方向文字旋转角度

4. **距离文字：**
   - 前提：有距离信息（peer.distance 非空）
   - 格式：如 "1.2km"、"320m"
   - 颜色：onSurfaceVariant 灰色

**排序规则：**
- 最后说话的成员（currentSpeaker）置顶
- 其余按发现顺序排列

**说话中高亮动画：**
- 行背景从透明变为半透明红色（#1AE53935），300ms 渐变

---

### 3.3 说话人覆盖层（SpeakerOverlay）

**触发条件：** currentSpeaker != null（正在播放某人的语音）

**显示位置：** 成员列表上方，居中对齐，外边距 32dp

**卡片样式：**
- Card，背景 primaryContainer，圆角 24dp，阴影 8dp
- 尺寸：宽度 0.8f（80%屏幕宽）

**内容：**
```
┌──────────────────────────┐
│                          │
│     [头像 80dp 圆形]      │
│        (ZM 粗体)          │
│                          │
│    张三  直连（标签）     │
│                          │
│      "正在说话..."        │
└──────────────────────────┘
```

- 头像：80dp，主题 primary 背景 + 第一个字（中文）或首字母大写（headlineLarge 粗体）
- 昵称 + 跳数：headlineSmall 粗体，昵称旁边紧跟跳数标签
- 跳数标签："直连" 或 "X跳"（半透明背景，圆角）
- 底部文字："正在说话..."（bodyMedium，70%透明度）

---

### 3.4 底部 PTT 按钮区域

**布局：** Column 垂直排列，底部外边距 80dp（避开底部系统栏），水平居中

```
        [还剩 X 秒]（橙色，录音10秒后显示）
             │
    ┌────────┴────────┐
    │                 │
    │   [示波器动画]   │ ← 录音中显示，5根荧光绿扫描柱子
    │   5根柱扫描动画   │
    └────────┬────────┘
             │
       ┌─────┴─────┐
       │           │
       │  PTT按钮  │ ← 140dp 圆形渐变按钮
       │   140dp   │
       │           │
       └─────┬─────┘
             │
       "按住说话"  ← 按钮下方文字
```

#### 3.4.1 录音倒计时提示
**触发条件：** recordingRemainingSeconds > 0（即录音超过 5 秒时）

**显示内容：** "还剩 X 秒"（X = 15 - 已录音秒数）
**样式：** titleMedium，橙色（#FF9800）
**位置：** 示波器上方，间距 12dp

**举例：** 第 10 秒开始录音 → 第 5 秒时显示"还剩 10 秒" → 第 0 秒（15秒到）触发超时

---

#### 3.4.2 波形指示器（WaveformIndicator）

**触发条件：** pttState == PTTState.Recording

**外观：** 5 根竖条，固定高度 40dp，间距 4dp，单根宽度 4dp

**动画效果（v1.2 优化后）：**
- 荧光绿扫描点（#39FF14）从左到右逐一亮起
- 到达最右端后反向（从右到左）
- 扫描速度：每 80ms 移动一格
- 非活跃柱子：主题 primary 色，50% 透明度（暗显）

**静态高度：** 每根柱子统一高度 = `4dp + (amplitude / 32767 * 36dp)`，amplitude 驱动高度

---

#### 3.4.3 PTT 按钮（PttButton）

**尺寸：** 140dp 圆形
**缩放动画：** 录音中 scale → 1.1f（100ms FastOutSlowInEasing）

**背景渐变（根据状态）：**

| 状态 | 颜色 |
|------|------|
| Idle（默认） | MaterialTheme.colorScheme.primary |
| Recording（录音中） | 红色 #E53935 |
| Playing（正在放音） | 灰色 #9E9E9E |
| Cooldown（冷却中） | 灰色 #9E9E9E → #757575 渐变 |
| 按下（Idle 时） | 绿色 #4CAF50 |

**图标（64dp，白色）：**

| 状态 | 图标 |
|------|------|
| Idle | MicNone（麦克风关闭图标） |
| Recording | Mic（麦克风开启图标） |
| Playing | Headset（耳机图标） |
| Cooldown | MicNone（麦克风关闭图标） |
| 按下（Idle 时） | MicNone |

**待听角标（Badge）：**
- 条件：pendingCount > 0 且不在 Playing/Cooldown 状态
- 位置：按钮右上角（偏移 4dp, -4dp）
- 颜色：红色 #E53935
- 内容：pendingCount（>9 显示 "9+"）
- 点击：无效（PTT 按钮本身）

**按钮下方文字：**

| 状态 | 文字 |
|------|------|
| Cooldown | "冷却中..." |
| Recording | "松开发送" |
| Playing | "正在收听 (X)..."（X = pendingCount） |
| pendingCount > 0（Idle） | "X 条待听 · 按住说话" |
| Idle | "按住说话" |

**交互：**
- 按下（onPress）：
  - 仅在 Idle 状态生效
  - 触发振动反馈（LongPress）
  - 调用 viewModel.onPttDown()
- 松开（onRelease）：
  - Recording 状态 → 调用 viewModel.onPttUp()（发送语音）
  - Cooldown 且 remainingSeconds == 0 → 调用 viewModel.endCooldownImmediately()

---

### 3.5 弹窗交互

#### 3.5.1 昵称编辑弹窗（NicknameEditDialog）

**触发方式：** 点击顶部左侧头像

**内容：**
```
┌────────────────────────────────┐
│        "修改用户名"  (标题)      │
│                                  │
│      [头像预览 72dp 圆形]        │
│           (实时更新)             │
│                                  │
│  ┌────────────────────────────┐  │
│  │  张明                       │  │ ← OutlinedTextField
│  └────────────────────────────┘  │
│   仅支持中文、英文、数字         │ ← 支持文字
│                                  │
│    [取消]           [保存]       │
└────────────────────────────────┘
```

**输入规则：**
- 过滤：仅保留中文、英文、数字（其他字符触发错误提示，1.5秒后消失）
- 最大长度：无明确限制
- 表情验证：表情符号被过滤掉，显示错误提示

**头像预览：** 实时显示昵称第一个字（中文）或首字母大写（英文/数字）

**按钮：**
- 取消：关闭弹窗，不保存
- 保存：持久化到 DataStore（NicknameStorage），实时生效
- 验证：昵称为空时禁用保存按钮

---

#### 3.5.2 频道输入弹窗（ChannelKeypadDialog）

**触发方式：** 点击顶部中央频道号红框

**内容：**
```
┌────────────────────────────────┐
│            "频道"  (标题)        │
│                                  │
│     ●  ●  1  2   ← 输入显示      │
│  当前频道: 0001                  │
│                                  │
│    [1]  [2]  [3]               │
│    [4]  [5]  [6]               │
│    [7]  [8]  [9]               │
│    [  ]  [0]  [⌫]              │
│                                  │
│         [取消]                  │
└────────────────────────────────┘
```

**输入状态显示：**
- 每格：36dp 方形
- 已输入数字：红色（#E53935）粗体 26sp
- 未输入位置：12dp 半透明圆形占位符
- 4 格等宽排列，间距 6dp

**输入逻辑：**
- 数字键 0-9：追加到 input 末尾（最多 4 位）
- 退格键 ⌫：删除最后一个数字
- 满 4 位：自动触发 onConfirm(input)，关闭弹窗
- 当前频道提示：显示当前已选频道（用于参考）

**按钮：**
- 取消：关闭弹窗，不切换频道
- 无"确认"按钮（满 4 位自动确认）

---

## 4. PTT 状态机（PttState）

状态机位于 `CarCqViewModel.kt`，定义了 4 种互斥状态：

```
                    ┌──────────┐
         ┌─────────│  Idle   │─────────┐
         │         └────┬─────┘          │
         │              │ PTT按下       │ 放音队列空
         │              ▼                │
         │         ┌──────────┐          │
         │    +───│Recording │──+       │
         │    │    └────┬─────┘  │       │
         │    │15秒超时 │录音时长 │       │
         │    │         │不足    │       │
         │    │         ▼        │       │
         │    │  ┌──────────┐   │       │
         │    └──│ Cooldown │───┘       │
         │         └────┬─────┘           │
         │              │ 2秒冷却结束    │
         │              ▼                │
         │         ┌──────────┐          │
         │    +───│ Playing  │──+       │
         │    │    └────┬─────┘  │       │
         │    │队列空   │队列不空│       │
         │    └─────────┘        └───────┘
         │ PTT按下（队列非空时忽略）
```

| 状态 | 说明 | 按钮行为 | 文字 |
|------|------|----------|------|
| `Idle` | 空闲，可按 PTT | 可按下 | "按住说话" |
| `Recording` | 正在录音 | 锁定（松开发送） | "松开发送" |
| `Playing` | 正在放音 | 锁定 | "正在收听 (X)..." |
| `Cooldown` | 超时冷却中 | 超时结束前不可用 | "冷却中..." |

### 4.1 Idle → Recording（onPttDown）

1. 状态变为 Recording
2. 启动 ToneGenerator 150ms 提示音（启麦延迟）
3. 延迟 150ms 后启动录音（避免提示音录入）
4. 启动 15 秒录音超时定时器
5. recordingRemainingSeconds 从 15 开始倒计时（10 秒时触发 UI 显示）
6. 如果定时器在 Recording 状态到达 15 秒：停止录音，调用 enterCooldown(startCountdown=true)

### 4.2 Recording → Cooldown（超时）

- 停止录音
- 状态变为 Cooldown(remainingSeconds=2)
- recordingRemainingSeconds 清零
- 启动 2 秒冷却倒计时
- 冷却结束：状态变回 Idle

### 4.3 Recording → Idle（松手）

- 停止录音
- 发送语音数据（分片通过 BLE Mesh 广播）
- recordingRemainingSeconds 清零
- 状态暂时保持 Recording → 等待服务器确认 → Idle

### 4.4 Playing 状态

- 从队列（playbackQueue）顺序播放语音
- currentPlayingMessage 保存当前播放的 VoiceMessage
- pendingVoiceCount = 队列剩余数量
- 播放完成：自动弹出队列下一条；如果队列清空 → Idle

### 4.5 Cooldown 状态

- remainingSeconds = 2 秒冷却倒计时
- 每秒更新一次 remainingSeconds
- remainingSeconds == 0：状态变回 Idle
- 用户提前松手（PTT Up）：立即调用 endCooldownImmediately() → Idle

---

## 5. 成员发现与数据更新

### 5.1 成员发现

**来源：** BluetoothMeshService 通过 GATT 广播 ANNOUNCE 消息（IdentityAnnouncement）

**发现触发时机：**
- 收到新的 ANNOUNCE 广播 → 添加新 Peer
- 15 秒内无 ANNOUNCE 更新 → Peer 标记为 STALE
- 5 秒（直连）/ 15 秒（多跳）无更新 → Peer 被清理

### 5.2 成员数据字段（PeerInfo）

| 字段 | 来源 | 更新频率 |
|------|------|----------|
| peerId | ANNOUNCE | 发现时固定 |
| nickname | ANNOUNCE | 每次收到更新 |
| minHopCount | ANNOUNCE TTL | 每次收到更新 |
| distance | GPS + GeoUtils | GPS 更新时（5秒/次）|
| direction | GPS + GeoUtils | GPS 更新时（5秒/次）|

### 5.3 距离方向计算

**距离计算：** Haversine 公式，计算两点间地球表面距离
- 格式：>1km 显示 "X.Xkm"，≤1km 显示 "XXXm"
- 触发：本地 GPS 位置更新时，遍历所有已知 Peer 计算

**方向计算：** GPS bearing 相对方向
- 车速 > 3.6km/h 时，使用 GPS 移动方向（bearing）计算相对方位
- 停车时（速度太低 bearing 不可靠）自动回退到地理正北方向
- 相对方位 = 地理方位角 - 我的 GPS bearing
- 8 个方向区间（每 45° 一个）：
  - 前方、右前方、右侧、右后方、后方、左后方、左侧、左前方
- 显示：方向箭头 + 文字
- 含义："前方" = 队友在我行驶方向的正前方

**跳数显示：**
- TTL=5 → hopCount = 5 - receivedTTL
- hopCount == 0 → "直连"
- hopCount > 0 → "X跳"

---

## 6. 前台服务通知（Foreground Service Notification）

### 6.1 通知渠道

| 属性 | 值 |
|------|-----|
| Channel ID | `CarCQ_mesh_service` |
| 名称 | "Mesh Background Service" |
| 描述 | "Keeps the Bluetooth mesh running in the background" |
| 重要性 | 默认（LOW，不打扰用户）|

### 6.2 常驻通知

**显示内容：**
- 标题：应用名 "CarCQ"
- 内容：`"Mesh running — X peers"`（X = 当前在线成员数）
- 图标：应用图标

**行为按钮：**
- 「Quit CarCQ」→ 停止前台服务，应用完全退出

**更新频率：**
- 周期性刷新（每 60 秒检查一次）
- Mesh 成员数变化时立即更新
- 成员数为 0 时仍显示通知

**触发条件：**
- BLUETOOTH_ADVERTISE + BLUETOOTH_CONNECT + BLUETOOTH_SCAN + POST_NOTIFICATIONS 权限均已授予时，以 Foreground Service 形式运行
- 权限不完整时以普通后台 Service 运行

---

## 7. 语音消息流程

### 7.1 录音

| 参数 | 值 |
|------|-----|
| 编码 | AAC |
| 采样率 | 16kHz |
| 码率 | 8kbps（v1.2 调整） |
| 最大时长 | 15 秒 |
| 音频来源 | VOICE_COMMUNICATION（平台降噪）|
| 播放路由 | STREAM_MUSIC（所有音频统一走媒体流） |
| 启麦延迟 | 150ms（避免提示音录入）|

### 7.2 分片发送

| 参数 | 值 |
|------|-----|
| MTU | 512 字节 |
| 分片大小 | 469 字节 |
| 超时 | 25 秒（v1.2 优化后）|
| TTL | 3 跳 |

**分片流程（v1.2 修复后）：**
1. 录音完成 → 按 469 字节分片
2. 每片通过 BLE GATT Write 发送
3. 等待 onCharacteristicWrite 回调确认后 → 发送下一片
4. 全部发送完成后 → 发送 END 标记
5. 接收方：TTL=3 广播 → 所有节点转发

### 7.3 接收播放

- 接收端在 Playing 状态：加入 playbackQueue 排队
- Idle 状态收到语音：立即播放，加入队列
- Playing 状态收到语音：加入队列
- 录音中（Recording）收到语音：加入队列
- Cooldown 状态收到语音：加入队列
- 队列非空：pendingCount 显示角标
- 队列空且不在 Playing：状态变 Idle

---

## 8. 数据持久化

| 数据 | 存储方式 | 路径/位置 |
|------|----------|-----------|
| 昵称 | DataStore（NicknameStorage） | preferences_datastore |
| 频道码 | DataStore（ChannelStorage） | preferences_datastore |
| 私钥/身份 | DataStore | preferences_datastore |
| 设备 ID | DataStore | preferences_datastore |
| 已发送消息 ID | DataStore（SeenMessageStore） | preferences_datastore |
| 语音文件（接收） | VoiceStorageManager | cacheDir/files/incoming/*.aac |
| 语音文件（本机录音） | VoiceStorageManager | filesDir/voicenotes/outgoing/*.m4a |

**清理机制：**
- 接收语音(.aac)：播放完后保留，最多 200 条，超过时删除最旧 180 条（留 20 条最新）
- 本机录音(.m4a)：发送完后保留，最多 200 条，超过时删除最旧 180 条
- 启动时：仅清理超量文件（不再全删，保留历史可回听）
- 发送失败的录音：立即删除

---

## 9. 版本记录

| 版本 | 日期 | 主要内容 |
|------|------|----------|
| v1.0 | 2026-04-14 | PTT对讲、跳数显示、昵称、方向距离 |
| v1.1 | 2026-04-14 | 频道功能（4位数字码），3设备测试通过 |
| v1.2 | 2026-04-16 | 波形扫描动画、PTT录音15秒限制+倒计时、冷却状态、8kbps码率、TopStatusBar三列固定宽度、在线人数"X人在线"、高速场景超时优化（STALE P2P 5s/多跳15s/清理3s/分片25s）|
| v1.3 | 2026-04-16 | GPS bearing 相对方向（弃用磁力计），方向箭头基于行驶方向，停车回退正北 |
| v1.4 | 2026-04-16 | 语音文件保留200条/超量删180条（接收+本机各独立），提示音改STREAM_MUSIC（修华为无声），头像文字规则改为中文第一个字/英文首字母大写，移除jpinyin依赖 |
| v1.5 | 2026-04-16 | 日志错误修复（ANNOUNCE周期30s→5s），代码与文档一致性核对 |

---

## 10. 待实现功能（Roadmap）

| 功能 | 优先级 | 状态 |
|------|--------|------|
| ANNOUNCE 广播周期自适应 | 高 | TODO |
| GPS 位置广播自适应 | 高 | TODO |
| RSSI 滑动窗口平滑 | 中 | DONE（已移除突变检测，改用 STALE 超时） |
| SCAN 模式动态调整 | 中 | TODO |
| 方向角阈值过滤 | 低 | TODO |
| MAX_CONNECTIONS 动态调整 | 低 | TODO |
| EncryptionService 死代码清理 | 中 | TODO |
