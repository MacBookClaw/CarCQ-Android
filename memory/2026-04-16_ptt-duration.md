# PTT 录音时长限制 + 冷却期功能

## 目标
- 录音最长 15 秒
- 提前 5 秒（10秒时）开始显示倒计时
- 超时后自动发送语音
- 超时后 PTT 置灰进入冷却期（2秒），直到松手恢复

## 改动

### CarCqViewModel.kt

**1. 常量定义**
```kotlin
private const val PTT_MAX_DURATION_MS = 15_000L      // 15秒最大时长
private const val PTT_WARNING_THRESHOLD_MS = 10_000L // 10秒开始警告
private const val PTT_COOLDOWN_MS = 2_000L           // 2秒冷却
```

**2. 新增状态变量**
- `recordingRemainingSeconds`: 剩余秒数（0=不显示）
- `recordingStartTime`: 录音开始时间
- `pttTimeoutRunnable`: 超时定时器

**3. PttState 新增冷却状态**
```kotlin
data class Cooldown(val remainingSeconds: Int) : PttState()
```

**4. onPttDown() 改动**
- 记录 `recordingStartTime`
- 启动 `startRecordingTimeoutTimer()`

**5. startRecordingTimeoutTimer()**（新增）
- 每秒检查已录音时长
- 10秒到：更新倒计时显示
- 15秒到：自动调用 `onPttUp()` 停止录音并发送，然后进入冷却期

**6. onPttUp() 改动**
- 取消超时定时器
- 重置倒计时

**7. enterCooldown()**（新增）
- 进入冷却期，`remainingSeconds=0` 表示等待用户松手
- `startCountdown=true` 时 2 秒后自动恢复空闲

**8. endCooldownImmediately()**（新增）
- 用户松手后立即结束冷却

### CarCqMainScreen.kt

**1. 新增状态收集**
```kotlin
val recordingRemainingSeconds by viewModel.recordingRemainingSeconds.collectAsStateWithLifecycle()
```

**2. 倒计时显示**（示波器上方）
```kotlin
if (recordingRemainingSeconds > 0) {
    Text(
        text = "还剩 $recordingRemainingSeconds 秒",
        color = Color(0xFFFF9800)  // 橙色
    )
}
```

**3. PttButton 改动**
- 新增 `isCooldown` 参数
- 冷却时按钮变灰 (`Color(0xFF9E9E9E)`)
- 图标改为 `MicNone`
- 冷却期 `isLocked = true`

**4. onRelease 改动**
- 超时后用户松手，调用 `endCooldownImmediately()`

## 验证
- 编译通过 ✅
