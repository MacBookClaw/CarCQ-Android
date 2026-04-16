# CarCQ 死代码清理 — 2026-04-15

## 编译状态
✅ `BUILD SUCCESSFUL` — `assembleDebug` 通过

---

## 删除的代码

### 1. MessageHandler.kt（573→340 行，-233 行）
| 删除项 | 原因 |
|--------|------|
| `handleNoiseEncrypted` 函数（完整） | 调用已删的 `decryptFromPeer`，内含 PRIVATE_MESSAGE/FILE_TRANSFER/DELIVERED 三路全死 |
| `handlePrivateMessage` 函数（完整） | 仅被死分支调用 |
| `handleFavoriteNotificationFromMesh` 函数（完整） | 仅被死分支调用，空函数体 |
| `hexStringToByteArray` 函数（首次误删→恢复→最终保留） | 被 `handleNoiseHandshake` 使用，活的 |
| `handleBroadcastMessage` 明文兜底分支 | CarCQ 只发 FILE_TRANSFER，plaintext 分支永不触发 |
| `handleBroadcastMessage` isFileTransfer 变量/日志 | 同上 |
| MessageHandlerDelegate: `verifySignature`、`encryptForPeer`、`decryptFromPeer`、`onDeliveryAckReceived` 接口方法 | 调用方全是死代码路径 |
| `handleMessage` 中 `handlePrivateMessage` 调用分支 | 同上 |

### 2. NoiseEncrypted.kt（207→85 行，-122 行）
| 删除项 | 原因 |
|--------|------|
| `PrivateMessagePacket` data class（94 行） | `decode()` 仅在死分支里被调用 |
| `ReadReceipt` data class | 从无任何外部调用 |
| `NoisePayloadType`: PRIVATE_MESSAGE / READ_RECEIPT / DELIVERED / VERIFY_CHALLENGE / VERIFY_RESPONSE | 均无活跃处理分支（CarCQ 不发私聊/验证消息） |
| 文件顶部大段冗余注释 | 精简 |

### 3. BluetoothMeshService.kt（1185→1161 行，-24 行）
| 删除项 | 原因 |
|--------|------|
| `verifySignature`、`encryptForPeer`、`decryptFromPeer` stub override | delegate 调用方已删 |
| `onDeliveryAckReceived` stub override | 同上（内含 `delegate?.didReceiveDeliveryAck`） |
| `didReceiveVerifyChallenge/Response` 接口声明 | 从无调用方 |
| `didReceiveDeliveryAck`、`didReceiveReadReceipt` 接口声明 | 同上 |
| `handleNoiseEncrypted` override 实现 | `MessageHandler.handleNoiseEncrypted` 已删 |
| BMS anonymous delegate 中的 `didReceiveVerifyChallenge/Response` stub | 同上 |

### 4. PacketProcessor.kt（336→326 行，-10 行）
| 删除项 | 原因 |
|--------|------|
| `handleNoiseEncrypted` 私有函数（完整） | `MessageHandler.handleNoiseEncrypted` 已删 |
| `PacketProcessorDelegate.handleNoiseEncrypted` 接口方法 | 同上 |
| when 块中 `MessageType.NOISE_ENCRYPTED` 分支 | 同上 |
| `handleDeliveryAck`（早已注释掉） | 仍保留注释形式，直接删除 |

### 5. CarCqViewModel.kt
| 删除项 | 原因 |
|--------|------|
| `didReceiveVerifyChallenge`、`didReceiveVerifyResponse`、`didReceiveDeliveryAck`、`didReceiveReadReceipt` 空实现 stub | 对应接口方法已删 |
| `decryptChannelMessage`、`isFavorite` 恢复为一行表达式 lambda | 保留接口兼容 |

---

## 保留但标注为低风险的代码
- **`StoreForwardManager`**（316 行）：`cacheMessage` 从无调用方，但 `sendCachedMessages` 被 BMS 定时调用（发空列表=no-op）；delegate `isFavorite` 存在循环引用 bug；建议后续独立 PR 删除
- **`NoisePayload` + `NoisePayloadType.FILE_TRANSFER`**：CarCQ 的 `handleBroadcastMessage` 仍用 `NoisePayload.decode()` 和 `FILE_TRANSFER` 类型
- **`handleNoiseHandshake`**（活的）：`hexStringToByteArray`（已恢复）

---

## 未清理项（需独立 PR）
1. `StoreForwardManager` + 全部引用链
2. `CarCqMessage` 的 `isPrivate`、`recipientNickname` 等字段（只存不用）
3. `MessageHandlerDelegate` 的 `encryptForPeer`、`decryptFromPeer`（留接口兼容，函数体为空）
4. `CarCqViewModel` 的 `decryptChannelMessage`、`isFavorite` stub（留接口兼容）

---

## 总计删除
- **~400+ 行** 死代码
- **5 个函数**从 delegate 接口完全移除
- **3 个 data class**（PrivateMessagePacket、ReadReceipt + 无用 enum 值）从 model 删除
- **1 个完整处理分支**（NOISE_ENCRYPTED → handleNoiseEncrypted）全链路拆除
