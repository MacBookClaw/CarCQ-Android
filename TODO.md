# CarCQ-Android 优化 TODO

## 高速场景参数优化

### ✅ 已完成
- [x] STALE_PEER 直连超时：10秒 → 5秒
- [x] STALE_PEER 多跳超时：25秒 → 15秒
- [x] PEER_CLEANUP_INTERVAL：5秒 → 3秒
- [x] FRAGMENT_TIMEOUT：45秒 → 25秒

### 🔄 进行中

### 📋 待实现

#### 1. 版本与图标更新（明天）
**目标：** 更新应用版本号和应用图标
- [ ] versionName: "0.5" → "1.0"
- [ ] versionCode: 50 → 51
- [ ] 应用图标：替换为 CarCQ 自定义图标（DJI Mimo 风格深藏蓝背景 + CQ 字母）
- [ ] 应用名称：确保显示 "CarCQ"

#### 2. 用户头像与昵称显示（明天）
**目标：** 优化用户头像和昵称的显示逻辑
- [ ] 头像生成规则确认：
  - 中文：显示第一个字（如"张明"→"张"）
  - 英文：首字母大写（如"alice"→"A"）
  - 纯数字：显示第一个数字
- [ ] 昵称修改功能：点击头像打开 NicknameEditDialog
- [ ] 昵称持久化：DataStore (NicknameStorage)
- [ ] 成员列表头像：同规则显示

#### 3. ANNOUNCE 广播周期自适应（高优先级）
**目标：** 根据邻居节点数量和车速动态调整广播间隔
```
节点少(<3个邻居) → 3秒快速广播（快速组网）
节点中等(3-8个) → 5秒正常
节点多(>8个) → 8秒（避免广播风暴）
车速>60km/h → 额外触发一次广播
```
- [ ] AppConstants 添加 ANNOUNCE_INTERVAL_FAST / NORMAL / SLOW
- [ ] BluetoothMeshService 添加自适应 announce 逻辑
- [ ] 车速检测逻辑（从 GPS Location 获取速度）

#### 4. GPS 位置广播自适应（高优先级）
**目标：** 车速越快，位置更新越频繁
```
车速 < 30km/h → 5秒间隔（正常）
车速 30-60km/h → 3秒间隔
车速 > 60km/h → 2秒间隔
位置变化 > 50m → 立即触发广播（不等周期）
```
- [ ] CarCqViewModel 获取 GPS 速度
- [ ] LocationService 根据速度调整更新间隔
- [ ] BluetoothMeshService 速度触发广播逻辑

#### 5. RSSI 滑动窗口平滑（中优先级）
**目标：** 减少高速移动时信号波动导致的误判
```
使用最近 3-5 个样本的滑动窗口均值代替瞬时值
```
- [ ] PeerInfo 添加 rssiHistory: List<Int>
- [ ] BluetoothGattClientManager 使用滑动窗口均值
- [ ] PeerManager / BluetoothMeshService 使用平滑 RSSI

#### 6. SCAN 模式动态调整（中优先级）
**目标：** 网络拓扑快速变化时自动提高扫描频率
```
检测到频繁发现/丢失节点 → LOW_LATENCY 持续扫描
正常行驶 → BALANCED 模式
长时间无连接 → POWER_SAVE 模式
```
- [ ] PowerManager 添加动态 scanMode 更新方法
- [ ] BluetoothMeshService 检测拓扑变化率
- [ ] PeerManager 触发模式切换回调

#### 7. 方向角阈值过滤（低优先级）
**目标：** 高速时方向变化频繁，抑制方向箭头抖动
```
方向变化 < 15度 → 不更新方向箭头
方向变化 >= 15度 → 更新方向箭头
```
- [ ] CarCqViewModel 添加 directionHistory
- [ ] 方向角变化阈值逻辑

#### 8. MAX_CONNECTIONS 动态调整（低优先级）
**目标：** 高速场景支持更多并发连接
```
HIGHWAY 模式 → MAX_CONNECTIONS 15
CITY 模式 → MAX_CONNECTIONS 12
```
- [ ] AppConstants 添加不同场景的 MAX_CONNECTIONS
- [ ] PowerManager 根据模式返回不同值

---

## 已知问题

- [ ] EncryptionService.kt 还有 7 个死函数待清理
- [ ] handleFavoriteNotificationFromMesh 空函数体但有调用链（line 86）
- [ ] sendNoisePayloadToPeer 全项目零调用，需确认是否为死代码

---

## 版本记录

- v1.4 (2026-04-16): 语音文件保留200条/超量删180条，提示音改STREAM_MUSIC，头像文字规则
- v1.3 (2026-04-16): GPS bearing 相对方向，方向箭头基于行驶方向
- v1.2 (2026-04-16): 波形扫描动画、PTT录音15秒限制+倒计时、冷却状态、8kbps码率
- v1.1 (2026-04-14): 频道功能上线，三设备测试通过
- v1.0 (2026-04-14): PTT对讲、跳数、昵称等核心功能
