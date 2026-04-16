# WaveformIndicator 荧光扫描效果

## 目标
示波器柱子形状不变，但添加从左到右再从右到左逐一闪亮的荧光绿色扫描效果。

## 改动

**文件：** `app/src/main/java/com/carcq/android/ui/CarCqMainScreen.kt`

### 新增逻辑
1. **扫描状态变量**：
   - `scanIndex`: 当前高亮的柱子索引 (0-4)，-1 表示初始
   - `scanDirection`: 扫描方向，1=向右，-1=向左

2. **扫描动画循环** (`LaunchedEffect`)：
   - 每 80ms 移动到下一根柱子
   - 到达最右端(4)反转方向
   - 到达最左端(0)反转方向
   - 形成 ping-pong 往返扫描

3. **柱子颜色逻辑**：
   - 当前扫描到的柱子：`Color(0xFF39FF14)` 荧光绿
   - 其他柱子：`MaterialTheme.colorScheme.primary` 主题色 + 50% 透明度

## 效果
- 5 根柱子保持原有高度动画（随振幅跳动）
- 荧光绿光点从左→右→左循环扫描
- 其他柱子变暗作为背景衬托

## 验证
- 编译通过 ✅
