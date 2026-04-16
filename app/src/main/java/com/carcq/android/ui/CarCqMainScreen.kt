package com.carcq.android.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicNone
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.Canvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay
import com.carcq.android.utils.AvatarTextGenerator
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carcq.android.ui.theme.CarCqTheme

/**
 * CarCQ 对讲机主界面
 * - 顶部状态栏
 * - 成员列表（全宽，一行一个，最后说话的置顶）
 * - 大 PTT 按钮底部居中
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CarCqMainScreen(
    viewModel: CarCqViewModel
) {
    val pttState by viewModel.pttState.collectAsStateWithLifecycle()
    val currentSpeaker by viewModel.currentSpeaker.collectAsStateWithLifecycle()
    val connectedPeers by viewModel.connectedPeers.collectAsStateWithLifecycle()
    val amplitude by viewModel.amplitude.collectAsStateWithLifecycle()
    val recordingRemainingSeconds by viewModel.recordingRemainingSeconds.collectAsStateWithLifecycle()
    val isConnected by viewModel.isConnected.collectAsStateWithLifecycle()
    val myNickname by viewModel.myNickname.collectAsStateWithLifecycle()
    val myChannel by viewModel.myChannel.collectAsStateWithLifecycle()
    val pendingVoiceCount by viewModel.pendingVoiceCount.collectAsStateWithLifecycle()
    
    val haptic = LocalHapticFeedback.current
    
    // PTT 按钮按下状态
    var isPressed by remember { mutableStateOf(false) }
    
    // 昵称编辑弹窗状态
    var showNicknameDialog by remember { mutableStateOf(false) }
    var nicknameInput by remember { mutableStateOf(myNickname) }
    var nicknameError by remember { mutableStateOf(false) }
    
    // 频道输入弹窗状态
    var showChannelDialog by remember { mutableStateOf(false) }
    
    // 同步输入框的初始值
    LaunchedEffect(myNickname) {
        nicknameInput = myNickname
    }

    // 非法字符提示自动消失
    LaunchedEffect(nicknameError) {
        if (nicknameError) {
            delay(1500)
            nicknameError = false
        }
    }
    
    // 昵称编辑弹窗
    if (showNicknameDialog) {
        NicknameEditDialog(
            currentNickname = nicknameInput,
            showError = nicknameError,
            onNicknameChange = {
                // 过滤非法字符：仅保留中文、英文、数字
                val filtered = it.filter { c -> c.isLetterOrDigit() || Character.UnicodeBlock.of(c) == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS }
                if (filtered != it) {
                    nicknameError = true
                }
                nicknameInput = filtered
            },
            onDismiss = { showNicknameDialog = false },
            onSave = {
                viewModel.setNickname(nicknameInput)
                showNicknameDialog = false
            }
        )
    }
    
    // 频道输入弹窗
    if (showChannelDialog) {
        ChannelKeypadDialog(
            currentChannel = myChannel,
            onConfirm = { channel ->
                viewModel.setChannel(channel)
                showChannelDialog = false
            },
            onDismiss = { showChannelDialog = false }
        )
    }
    
    // 按钮颜色动画
    val buttonColor by animateColorAsState(
        targetValue = when {
            pttState == PttState.Playing -> Color(0xFF9E9E9E)  // 灰色，锁定
            pttState == PttState.Recording -> Color(0xFFE53935) // 红色录音中
            isPressed -> Color(0xFF4CAF50) // 绿色按下
            else -> MaterialTheme.colorScheme.primary
        },
        animationSpec = tween(200),
        label = "buttonColor"
    )
    
    // 按钮缩放动画
    val buttonScale by animateFloatAsState(
        targetValue = if (pttState == PttState.Recording) 1.1f else 1f,
        animationSpec = tween(100, easing = FastOutSlowInEasing),
        label = "buttonScale"
    )
    
    CarCqTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(WindowInsets.systemBars)
        ) {
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                // 顶部状态栏
                TopStatusBar(
                    isConnected = isConnected,
                    peerCount = connectedPeers.size,
                    myNickname = myNickname,
                    channel = myChannel,
                    onAvatarClick = { showNicknameDialog = true },
                    onChannelClick = { showChannelDialog = true }
                )
                
                // 成员列表
                if (connectedPeers.isNotEmpty()) {
                    MemberList(
                        peers = connectedPeers,
                        currentSpeakerPeerId = currentSpeaker?.peerId,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                } else {
                    // 无成员时显示空状态
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "等待成员加入...",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            
            // 说话人覆盖层（收到语音时显示在列表上方）
            if (currentSpeaker != null) {
                SpeakerOverlay(
                    speaker = currentSpeaker!!,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 24.dp)
                )
            }
            
            // 底部 PTT 按钮区域
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 80.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 录音倒计时提示（10秒后显示，在示波器上方）
                if (recordingRemainingSeconds > 0) {
                    Text(
                        text = "还剩 $recordingRemainingSeconds 秒",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color(0xFFFF9800),  // 橙色警告色
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }

                // 录音波形指示器
                if (pttState == PttState.Recording) {
                    WaveformIndicator(
                        amplitude = amplitude,
                        modifier = Modifier.padding(bottom = 24.dp)
                    )
                }

                // PTT 大按钮
                val isCooldown = pttState is PttState.Cooldown
                PttButton(
                    isRecording = pttState == PttState.Recording,
                    isLocked = pttState == PttState.Playing || isCooldown,
                    isCooldown = isCooldown,
                    pendingCount = pendingVoiceCount,
                    buttonColor = buttonColor,
                    buttonScale = buttonScale,
                    onPress = {
                        if (pttState != PttState.Idle) return@PttButton
                        isPressed = true
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.onPttDown()
                    },
                    onRelease = {
                        isPressed = false
                        if (pttState == PttState.Recording) {
                            viewModel.onPttUp()
                        } else if (pttState is PttState.Cooldown && (pttState as PttState.Cooldown).remainingSeconds == 0) {
                            // 超时后用户松手，直接结束冷却，无需等待
                            viewModel.endCooldownImmediately()
                        }
                    }
                )
            }
        }
    }
}

/**
 * 顶部状态栏
 * 一行：CarCQ（左） + 头像居中 + 连接状态（右）
 */
@Composable
private fun TopStatusBar(
    isConnected: Boolean,
    peerCount: Int,
    myNickname: String,
    channel: String,
    onAvatarClick: () -> Unit,
    onChannelClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    // 三列布局：左头像 | 中频道号(居中) | 右人数，各占1/3固定宽度
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 左列：头像（靠左）
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .clickable { onAvatarClick() },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(
                            color = MaterialTheme.colorScheme.primary,
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = AvatarTextGenerator.generate(myNickname),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }

        // 中列：频道号（居中）
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .clickable { onChannelClick() }
                    .border(
                        width = 1.5.dp,
                        color = Color(0xFFE53935),
                        shape = RoundedCornerShape(8.dp)
                    )
                    .padding(vertical = 4.dp, horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = channel,
                    style = TextStyle(
                        fontWeight = FontWeight.Medium,
                        fontSize = 26.sp,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 2.sp
                    ),
                    color = Color(0xFFE53935)
                )
            }
        }

        // 右列：在线人数（靠右）
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterEnd
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 连接指示灯
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .background(
                            color = if (isConnected) Color(0xFF4CAF50) else Color(0xFF9E9E9E),
                            shape = CircleShape
                        )
                )

                Spacer(modifier = Modifier.width(4.dp))

                // 成员数量
                Text(
                    text = if (isConnected) "${peerCount}人在线" else "离线",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * 说话人覆盖层（收到语音时显示）
 */
@Composable
private fun SpeakerOverlay(
    speaker: SpeakerInfo,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .padding(32.dp)
            .fillMaxWidth(0.8f),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        ),
        shape = RoundedCornerShape(24.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // 说话人头像占位
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .background(
                        color = MaterialTheme.colorScheme.primary,
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = AvatarTextGenerator.generate(speaker.nickname),
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            
            // 说话人昵称 + 跳数
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = speaker.nickname,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Spacer(modifier = Modifier.width(6.dp))
                val hopLabel = if (speaker.minHopCount == 0) "直连" else "${speaker.minHopCount}跳"
                Text(
                    text = hopLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                    modifier = Modifier
                        .background(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.3f),
                            shape = RoundedCornerShape(4.dp)
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            
            Spacer(modifier = Modifier.height(8.dp))
            
            // 正在说话
            Text(
                text = "正在说话...",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
            )
        }
    }
}

/**
 * 波形指示器
 */
@Composable
private fun WaveformIndicator(
    amplitude: Int,
    modifier: Modifier = Modifier
) {
    // 扫描索引（0-4），-1 表示不扫描
    var scanIndex by remember { mutableIntStateOf(-1) }
    var scanDirection by remember { mutableIntStateOf(1) } // 1=右, -1=左

    // 启动扫描动画
    LaunchedEffect(Unit) {
        while (true) {
            scanIndex = (scanIndex + scanDirection + 5) % 5
            if (scanIndex == 4) scanDirection = -1  // 到右端反转
            if (scanIndex == 0) scanDirection = 1   // 到左端反转
            delay(80)  // 扫描速度
        }
    }

    // 将振幅映射到高度（0-32767 -> 4-40 dp）
    val targetHeight = (4 + (amplitude.coerceIn(0, 32767) / 32767f * 36))

    Row(
        modifier = modifier.height(40.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(5) { index ->
            val delay = index * 50
            val animatedHeight by animateFloatAsState(
                targetValue = targetHeight,
                animationSpec = tween(100, delay),
                label = "barHeight$index"
            )

            // 当前扫描到的柱子荧光绿色，其他用主题色
            val barColor = if (index == scanIndex) {
                Color(0xFF39FF14)  // 荧光绿
            } else {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            }

            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(animatedHeight.dp)
                    .background(
                        color = barColor,
                        shape = RoundedCornerShape(2.dp)
                    )
            )
        }
    }
}

/**
 * PTT 大按钮 - 按住录音，松开发送
 */
@Composable
private fun PttButton(
    isRecording: Boolean,
    isLocked: Boolean,
    isCooldown: Boolean,
    pendingCount: Int,
    buttonColor: Color,
    buttonScale: Float,
    onPress: () -> Unit,
    onRelease: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // PTT 按钮（外层 Box 用于放待听角标）
        Box {
            Box(
                modifier = Modifier
                    .size(140.dp)
                    .scale(buttonScale)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                onPress()
                                tryAwaitRelease()
                                onRelease()
                            }
                        )
                    }
                    .background(
                        brush = Brush.radialGradient(
                            colors = if (isCooldown) {
                                listOf(Color(0xFF9E9E9E), Color(0xFF757575))
                            } else {
                                listOf(buttonColor, buttonColor.copy(alpha = 0.8f))
                            }
                        ),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when {
                        isCooldown -> Icons.Default.MicNone
                        isRecording -> Icons.Default.Mic
                        isLocked -> Icons.Default.Headset
                        else -> Icons.Default.MicNone
                    },
                    contentDescription = when {
                        isCooldown -> "冷却中"
                        isRecording -> "录音中"
                        isLocked -> "正在收听"
                        else -> "按住说话"
                    },
                    modifier = Modifier.size(64.dp),
                    tint = Color.White
                )
            }

            // 待听角标
            if (pendingCount > 0 && !isLocked) {
                Badge(
                    containerColor = Color(0xFFE53935),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 4.dp, y = (-4).dp)
                ) {
                    Text(
                        text = if (pendingCount > 9) "9+" else "$pendingCount",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }
        }
        
        Spacer(modifier = Modifier.height(16.dp))
        
        Text(
            text = when {
                isCooldown -> "冷却中..."
                isRecording -> "松开发送"
                isLocked -> "正在收听${if (pendingCount > 0) " ($pendingCount)" else ""}..."
                pendingCount > 0 -> "$pendingCount 条待听 · 按住说话"
                else -> "按住说话"
            },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * 成员列表（全宽，一行一个，最后说话的置顶）
 */
@Composable
private fun MemberList(
    peers: List<PeerInfo>,
    currentSpeakerPeerId: String?,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        items(peers, key = { it.peerId }) { peer ->
            val isSpeaking = peer.peerId == currentSpeakerPeerId
            MemberRow(peer = peer, isSpeaking = isSpeaking)
        }
    }
}

/**
 * 成员行：头像 + 用户名 + 方向·距离
 */
@Composable
private fun MemberRow(
    peer: PeerInfo,
    isSpeaking: Boolean
) {
    // 说话中的行高亮背景
    val rowBg by animateColorAsState(
        targetValue = if (isSpeaking) Color(0x1AE53935) else Color.Transparent,
        animationSpec = tween(300),
        label = "rowBg"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 头像
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(
                    color = if (isSpeaking) Color(0xFFE53935) else MaterialTheme.colorScheme.primary,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = AvatarTextGenerator.generate(peer.nickname),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimary
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        // 用户名 + 跳数（挨着显示）
        val hopLabel = when {
            peer.minHopCount == 0 -> "直连"
            else -> "${peer.minHopCount}跳"
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = peer.nickname,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isSpeaking) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = hopLabel,
                style = MaterialTheme.typography.bodySmall,
                color = if (peer.minHopCount == 0)
                    MaterialTheme.colorScheme.onSurfaceVariant
                else
                    MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .background(
                        color = if (peer.minHopCount == 0)
                            MaterialTheme.colorScheme.surfaceVariant
                        else
                            MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(4.dp)
                    )
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }

        // 方向指针 + 距离
        if (peer.distance.isNotEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // 方向指针（如果有方向信息）
                if (peer.direction.isNotEmpty()) {
                    DirectionArrow(
                        direction = peer.direction,
                        modifier = Modifier.size(20.dp)
                    )
                }
                // 距离文字
                Text(
                    text = peer.distance,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * 方向指针箭头
 */
@Composable
private fun DirectionArrow(
    direction: String,
    modifier: Modifier = Modifier
) {
    // 方向文字 → 旋转角度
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
    
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        // 箭头路径（指向上方）
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { rotationZ = rotation }
        ) {
            val arrowColor = Color(0xFF666666)
            val strokeWidth = 2.5f
            val arrowSize = size.minDimension * 0.7f
            val center = Offset(size.width / 2, size.height / 2)
            
            // 箭头路径：三角形 + 竖线
            val path = Path().apply {
                // 三角形顶点
                val tipY = center.y - arrowSize / 2
                // 三角形底边
                val baseY = center.y - arrowSize / 6
                val halfWidth = arrowSize / 3
                
                // 三角形
                moveTo(center.x, tipY)  // 顶点
                lineTo(center.x - halfWidth, baseY)  // 左下
                lineTo(center.x + halfWidth, baseY)  // 右下
                close()
            }
            
            drawPath(
                path = path,
                color = arrowColor,
                style = Fill
            )
            
            // 竖线（从三角形底边到下方）
            drawLine(
                color = arrowColor,
                start = Offset(center.x, center.y - arrowSize / 6),
                end = Offset(center.x, center.y + arrowSize / 3),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * 昵称编辑弹窗
 */
@Composable
private fun NicknameEditDialog(
    currentNickname: String,
    showError: Boolean,
    onNicknameChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit
) {
    // 过滤后的昵称（只保留中文/英文/数字）
    val filteredNickname = remember(currentNickname) {
        currentNickname.filter { ch ->
            ch.isLetterOrDigit() || Character.UnicodeBlock.of(ch) == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS
        }
    }

    val isValid = filteredNickname.isNotBlank()
    
    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        ) {
            Column(
                modifier = Modifier
                    .padding(24.dp)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 标题
                Text(
                    text = "修改用户名",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                
                Spacer(modifier = Modifier.height(24.dp))
                
                // 头像预览
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .background(
                            color = MaterialTheme.colorScheme.primary,
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = AvatarTextGenerator.generate(filteredNickname),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
                
                Spacer(modifier = Modifier.height(16.dp))
                
                // 输入框
                OutlinedTextField(
                    value = currentNickname,
                    onValueChange = onNicknameChange,
                    label = { Text("用户名") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    isError = !isValid,
                    supportingText = {
                        when {
                            showError -> Text(
                                text = "仅支持中文、英文、数字",
                                color = Color(0xFFE53935)
                            )
                            !isValid -> Text("用户名不能为空")
                            else -> Text("仅支持中文、英文、数字")
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { if (isValid) onSave() }
                    )
                )
                
                Spacer(modifier = Modifier.height(24.dp))
                
                // 按钮
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("取消")
                    }
                    Button(
                        onClick = onSave,
                        modifier = Modifier.weight(1f),
                        enabled = isValid
                    ) {
                        Text("保存")
                    }
                }
            }
        }
    }
}

/**
 * 频道输入九宫格对话框
 * 输满4位数字自动保存并关闭
 */
@Composable
private fun ChannelKeypadDialog(
    currentChannel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var input by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        ) {
            Column(
                modifier = Modifier
                    .padding(24.dp)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 标题
                Text(
                    text = "频道",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(16.dp))

                // 4格输入显示
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(4) { index ->
                        Box(
                            modifier = Modifier.size(36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (index < input.length) {
                                Text(
                                    text = input[index].toString(),
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFE53935)
                                )
                            } else {
                                // 空位显示小圆点
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .background(
                                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                            shape = CircleShape
                                        )
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // 当前频道提示
                Text(
                    text = "当前频道: $currentChannel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(16.dp))

                // 九宫格数字键盘
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val rows = listOf(
                        listOf("1", "2", "3"),
                        listOf("4", "5", "6"),
                        listOf("7", "8", "9"),
                        listOf("", "0", "⌫")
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
                                                        key.isNotEmpty() && key != "⌫" && input.length < 4 -> {
                                                            input += key
                                                            // 输满4位自动保存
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

                Spacer(modifier = Modifier.height(16.dp))

                // 取消按钮
                TextButton(onClick = onDismiss) {
                    Text("取消")
                }
            }
        }
    }
}
