# TopStatusBar 三列布局改造

## 目标
将频道号行从"头像 + 频道号(撑满居中) + 状态"改为标准三列：左头像(靠左) | 中频道号(居中) | 右人数(靠右)

## 改动

**文件：** `app/src/main/java/com/carcq/android/ui/CarCqMainScreen.kt`

### 修改点
1. 外层 Row 改用 `Arrangement.SpaceBetween` 实现三列均匀分布
2. 频道号容器从嵌套 Row + weight 简化为单 Box + contentAlignment = Alignment.Center
3. 右列连接状态文字从 "$peerCount 人在线" 简化为 "$peerCount"（去掉"人在线"更紧凑）

### 布局对比
| 位置 | 改动前 | 改动后 |
|------|--------|--------|
| 左 | 头像 + 8dp间距 | 头像（靠左） |
| 中 | Row(weight=1f, Center) | Box(Center) |
| 右 | Row(spacedBy(8dp)) | Row(Arrangement.End) |

## 验证
- 编译通过 ✅
