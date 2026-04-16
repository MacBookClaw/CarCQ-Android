package com.carcq.android.ui

import android.app.Application
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.carcq.android.features.voice.VoiceRecorder
import com.carcq.android.mesh.BluetoothMeshDelegate
import com.carcq.android.mesh.BluetoothMeshService
import com.carcq.android.model.CarCqFilePacket
import com.carcq.android.model.CarCqMessage
import com.carcq.android.model.CarCqMessageType
import com.carcq.android.service.MeshServiceHolder
import com.carcq.android.service.LocationService
import com.carcq.android.model.GeoLocation
import com.carcq.android.util.GeoUtils
import com.carcq.android.services.NicknameStorage
import com.carcq.android.storage.ChannelStorage
import com.carcq.android.storage.VoiceStorageManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.Date

/**
 * CarCQ PTT ViewModel - 管理对讲机核心功能
 * - PTT 按住录音，松开发送
 * - 接收语音自动播放
 * - 显示说话人信息
 */
class CarCqViewModel(
    application: Application
) : AndroidViewModel(application), BluetoothMeshDelegate {

    companion object {
        private const val TAG = "CarCqViewModel"

        // PTT 时间限制（毫秒）
        private const val PTT_MAX_DURATION_MS = 15_000L      // 15秒最大时长
        private const val PTT_WARNING_THRESHOLD_MS = 10_000L // 10秒开始警告（最大-5秒）
        private const val PTT_COOLDOWN_MS = 2_000L           // 2秒冷却
    }

    // Mesh 服务
    var meshService: BluetoothMeshService = MeshServiceHolder.getOrCreate(application)
        private set

    // 位置服务
    private val locationService = LocationService(application, viewModelScope)

    // 语音录制器
    private val voiceRecorder = VoiceRecorder(application)

    // 音频播放
    private var mediaPlayer: MediaPlayer? = null
    private val audioManager = application.getSystemService(Application.AUDIO_SERVICE) as AudioManager

    // PTT 提示音（使用 ToneGenerator，系统级 DTMF 音，不受 MIUI 音频路由影响）
    private var toneGenerator: ToneGenerator? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    
    // ========== 状态流 ==========
    
    // 连接的成员列表
    private val _connectedPeers = MutableStateFlow<List<PeerInfo>>(emptyList())
    val connectedPeers: StateFlow<List<PeerInfo>> = _connectedPeers.asStateFlow()
    
    // PTT 状态
    private val _pttState = MutableStateFlow<PttState>(PttState.Idle)
    val pttState: StateFlow<PttState> = _pttState.asStateFlow()
    
    // 当前正在说话的人（收到语音时）
    private val _currentSpeaker = MutableStateFlow<SpeakerInfo?>(null)
    val currentSpeaker: StateFlow<SpeakerInfo?> = _currentSpeaker.asStateFlow()
    
    // 录音波形振幅
    private val _amplitude = MutableStateFlow(0)
    val amplitude: StateFlow<Int> = _amplitude.asStateFlow()

    // 录音剩余秒数（用于倒计时显示，0=不显示）
    private val _recordingRemainingSeconds = MutableStateFlow(0)
    val recordingRemainingSeconds: StateFlow<Int> = _recordingRemainingSeconds.asStateFlow()

    // 录音开始时间（用于计算已录音时长）
    private var recordingStartTime: Long = 0

    // PTT 录音超时定时器
    private var pttTimeoutRunnable: Runnable? = null
    
    // 我的昵称（从持久化存储读取，默认取 peerID 前8位）
    private val _myNickname = MutableStateFlow(
        NicknameStorage.getNickname(getApplication(), meshService.myPeerID.take(8))
    )
    val myNickname: StateFlow<String> = _myNickname.asStateFlow()
    
    // 我的频道码（4位数字，默认 "0000"）
    private val _myChannel = MutableStateFlow(
        ChannelStorage.getChannel(getApplication())
    )
    val myChannel: StateFlow<String> = _myChannel.asStateFlow()
    
    // 网络连接状态
    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    // 最近收到的语音消息（用于调试/显示）
    private val _recentMessages = MutableStateFlow<List<VoiceMessage>>(emptyList())
    val recentMessages: StateFlow<List<VoiceMessage>> = _recentMessages.asStateFlow()

    // 录音任务
    private var recordingJob: Job? = null
    
    // 振幅轮询任务
    private var amplitudeJob: Job? = null

    // 播放队列
    private val playbackQueue = mutableListOf<VoiceMessage>()
    
    // 当前正在播放的消息（用于播放完删除文件）
    private var currentPlayingMessage: VoiceMessage? = null

    // 待听语音数量（UI 显示用）
    private val _pendingVoiceCount = MutableStateFlow(0)
    val pendingVoiceCount: StateFlow<Int> = _pendingVoiceCount.asStateFlow()
    
    // 我的位置
    private val _myLocation = MutableStateFlow<GeoLocation?>(null)
    val myLocation: StateFlow<GeoLocation?> = _myLocation.asStateFlow()

    // 当前播放关联的 audioFocusRequest，用于 stopPlayback 时释放
    private var currentFocusRequest: AudioFocusRequest? = null

    // 播放安全超时（防止 onCompletion 永远不回调）
    private var playbackTimeoutJob: Job? = null

    init {
        Log.i(TAG, "CarCqViewModel 初始化，我的 peerID: ${meshService.myPeerID}")
        meshService.delegate = this
        startAmplitudePolling()
        startLocationService()
        initToneGenerator()
        // 清理启动时残留的语音文件
        VoiceStorageManager.cleanupOnStartup()
    }

    // ========== PTT 控制 ==========
    
    /**
     * 按下 PTT 按钮 - 开始录音
     */
    fun onPttDown() {
        if (_pttState.value != PttState.Idle) {
            Log.w(TAG, "PTT 当前状态 ${_pttState.value}，忽略按下")
            return
        }

        Log.i(TAG, "按下 PTT，开始录音...")
        _pttState.value = PttState.Recording
        recordingStartTime = System.currentTimeMillis()
        _recordingRemainingSeconds.value = 0
        playPttOnSound()

        // 延迟 150ms 再启动录音，确保提示音完全播完，不被录进去
        mainHandler.postDelayed({
            if (_pttState.value != PttState.Recording) return@postDelayed  // PTT 可能已被松开
            val file = voiceRecorder.start()
            if (file == null) {
                Log.e(TAG, "启动录音失败")
                _pttState.value = PttState.Idle
                return@postDelayed
            }
            Log.i(TAG, "录音文件: ${file.absolutePath}")

            // 启动录音超时定时器
            startRecordingTimeoutTimer()
        }, 150)
    }

    /**
     * 启动录音超时定时器（用于倒计时显示和超时自动发送）
     */
    private fun startRecordingTimeoutTimer() {
        pttTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }

        pttTimeoutRunnable = object : Runnable {
            override fun run() {
                if (_pttState.value != PttState.Recording) return

                val elapsed = System.currentTimeMillis() - recordingStartTime

                when {
                    // 15秒到，超时自动发送
                    elapsed >= PTT_MAX_DURATION_MS -> {
                        Log.i(TAG, "录音达到最大时长 $PTT_MAX_DURATION_MS ms，自动发送")
                        onPttUp()
                        // 进入冷却期（用户还按着，需要等松手后才开始冷却倒计时）
                        enterCooldown(startCountdown = false)
                    }
                    // 10秒到，显示倒计时
                    elapsed >= PTT_WARNING_THRESHOLD_MS -> {
                        val secondsLeft = ((PTT_MAX_DURATION_MS - elapsed) / 1000).toInt() + 1
                        _recordingRemainingSeconds.value = secondsLeft
                        mainHandler.postDelayed(this, 1000)  // 每秒更新
                    }
                    // 每秒更新（用于未来扩展）
                    else -> {
                        mainHandler.postDelayed(this, 1000)
                    }
                }
            }
        }
        mainHandler.post(pttTimeoutRunnable!!)
    }
    
    /**
     * 松开 PTT 按钮 - 停止录音并发送
     */
    fun onPttUp() {
        if (_pttState.value != PttState.Recording) return

        Log.i(TAG, "松开 PTT，停止录音...")

        // 取消超时定时器
        pttTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        pttTimeoutRunnable = null
        _recordingRemainingSeconds.value = 0

        val file = voiceRecorder.stop()
        _pttState.value = PttState.Idle

        if (file == null || file.length() < 1000) {
            Log.w(TAG, "录音文件为空或太短，丢弃")
            file?.delete()
            drainPlaybackQueue()
            return
        }

        Log.i(TAG, "发送语音: ${file.length()} bytes")
        sendVoiceFile(file)
        playPttOffSound()
        drainPlaybackQueue()
    }

    /**
     * 进入冷却期（2秒无法按PTT）
     * @param startCountdown 是否立即开始倒计时，false时仅显示冷却状态，等用户松手后才开始倒计时
     */
    private fun enterCooldown(startCountdown: Boolean = true) {
        _pttState.value = PttState.Cooldown(if (startCountdown) 2 else 0)
        _recordingRemainingSeconds.value = 0

        if (startCountdown) {
            // 2秒后恢复空闲
            mainHandler.postDelayed({
                if (_pttState.value is PttState.Cooldown) {
                    _pttState.value = PttState.Idle
                }
            }, PTT_COOLDOWN_MS)
        }
    }

    /**
     * 立即结束冷却期（用户松手后调用）
     */
    fun endCooldownImmediately() {
        if (_pttState.value is PttState.Cooldown) {
            _pttState.value = PttState.Idle
        }
    }

    // ========== 语音发送 ==========
    
    private fun sendVoiceFile(file: File) {
        viewModelScope.launch {
            try {
                val filePacket = CarCqFilePacket(
                    fileName = file.name,
                    fileSize = file.length(),
                    mimeType = "audio/mp4",
                    content = file.readBytes()
                )
                
                Log.i(TAG, "发送语音消息: ${file.name}, ${file.length()} bytes")
                meshService.sendFileBroadcast(filePacket)
                
                // 发送完成后纳入录音文件保留管理（200条上限，超量删最旧180条）
                VoiceStorageManager.onSentRecording(file)
                
            } catch (e: Exception) {
                Log.e(TAG, "发送语音失败: ${e.message}", e)
                file.delete()  // 发送失败直接删除
            }
        }
    }

    // ========== 语音接收与播放队列 ==========

    /**
     * 收到语音消息的入口
     * - IDLE → 直接播放
     * - RECORDING → 静默入队，录音完再播
     * - PLAYING → 入队，当前播完再播
     */
    private fun handleIncomingVoice(message: VoiceMessage) {
        when (_pttState.value) {
            is PttState.Idle -> playNext(message)
            is PttState.Recording -> {
                playbackQueue.add(message)
                _pendingVoiceCount.value = playbackQueue.size
                Log.i(TAG, "录音中收到语音，入队 (${playbackQueue.size})")
            }
            is PttState.Playing -> {
                playbackQueue.add(message)
                _pendingVoiceCount.value = playbackQueue.size
                Log.i(TAG, "播放中收到语音，入队 (${playbackQueue.size})")
            }
            is PttState.Cooldown -> {
                playbackQueue.add(message)
                _pendingVoiceCount.value = playbackQueue.size
                Log.i(TAG, "冷却中收到语音，入队 (${playbackQueue.size})")
            }
        }
    }

    /**
     * 播放一条语音（first 优先，否则从队列取）
     */
    private fun playNext(first: VoiceMessage? = null) {
        val msg = first ?: playbackQueue.removeFirstOrNull()
        if (msg == null) {
            _pttState.value = PttState.Idle
            _pendingVoiceCount.value = 0
            return
        }

        // 记录当前播放的消息（用于播放完删除文件）
        currentPlayingMessage = msg
        
        _pendingVoiceCount.value = playbackQueue.size
        _pttState.value = PttState.Playing
        _currentSpeaker.value = SpeakerInfo(
            nickname = msg.senderNickname,
            peerId = msg.senderPeerId,
            timestamp = msg.timestamp,
            minHopCount = meshService.getPeerHopCounts()[msg.senderPeerId] ?: 0
        )

        Log.i(TAG, "▶ 播放 ${msg.senderNickname} (队列剩余 ${playbackQueue.size})")

        // 安全超时：60秒后强制 finish，防止 onCompletion 永远不回调
        playbackTimeoutJob?.cancel()
        playbackTimeoutJob = viewModelScope.launch {
            delay(60_000)
            Log.w(TAG, "⏰ 播放超时 60s，强制结束")
            finishPlayback()
        }

        viewModelScope.launch {
            try {
                audioManager.isSpeakerphoneOn = true

                val audioAttrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()

                val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(audioAttrs)
                    .setOnAudioFocusChangeListener { focusChange ->
                        if (focusChange == AudioManager.AUDIOFOCUS_LOSS) {
                            Log.w(TAG, "音频焦点丢失，强制停止播放")
                            abortPlayback()
                        }
                    }
                    .build()
                currentFocusRequest = focusRequest

                if (audioManager.requestAudioFocus(focusRequest) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                    Log.w(TAG, "无法获取音频焦点")
                }

                mediaPlayer = MediaPlayer().apply {
                    setAudioAttributes(audioAttrs)
                    setDataSource(msg.filePath)
                    setVolume(1.0f, 1.0f)
                    setOnCompletionListener {
                        Log.i(TAG, "⏹ 播放完成: ${msg.senderNickname}")
                        finishPlayback()
                    }
                    setOnErrorListener { _, what, extra ->
                        Log.e(TAG, "播放错误: what=$what, extra=$extra")
                        finishPlayback()
                        true
                    }
                    prepare()
                    start()
                }
            } catch (e: Exception) {
                Log.e(TAG, "播放失败: ${e.message}", e)
                finishPlayback()
            }
        }
    }

    /**
     * 一条播放完毕，消费队列下一条
     */
    private fun finishPlayback() {
        // 播放完成，保留文件（不删除），通知 VoiceStorageManager 检查是否超量
        currentPlayingMessage?.let { msg ->
            Log.d(TAG, "✅ 播放完成，保留语音文件: ${msg.filePath}")
            VoiceStorageManager.onPlaybackCompleted()
        }
        currentPlayingMessage = null
        
        mediaPlayer?.release()
        mediaPlayer = null
        currentFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        currentFocusRequest = null
        playbackTimeoutJob?.cancel()
        playbackTimeoutJob = null
        _currentSpeaker.value = null
        _pttState.value = PttState.Idle
        drainPlaybackQueue()
    }

    /**
     * 异常中断播放（焦点丢失等），丢弃当前但继续消费队列
     */
    private fun abortPlayback() {
        // 异常中断也保留文件（不删除）
        currentPlayingMessage?.let { msg ->
            Log.d(TAG, "⚠️ 播放中断，保留语音文件: ${msg.filePath}")
            VoiceStorageManager.onPlaybackCompleted()
        }
        currentPlayingMessage = null
        
        mediaPlayer?.apply { if (isPlaying) stop(); release() }
        mediaPlayer = null
        currentFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        currentFocusRequest = null
        playbackTimeoutJob?.cancel()
        playbackTimeoutJob = null
        _currentSpeaker.value = null
        _pttState.value = PttState.Idle
        drainPlaybackQueue()
    }

    /**
     * 尝试消费队列（仅在 IDLE 时生效）
     */
    private fun drainPlaybackQueue() {
        if (_pttState.value != PttState.Idle) return
        playNext()
    }
    
    /**
     * 外部停止播放（生命周期清理用）
     */
    private fun stopPlayback() {
        mediaPlayer?.apply { if (isPlaying) stop(); release() }
        mediaPlayer = null
        currentFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        currentFocusRequest = null
        _currentSpeaker.value = null
        if (_pttState.value == PttState.Playing) {
            _pttState.value = PttState.Idle
        }
    }

    // ========== 振幅轮询 ==========
    
    private fun startAmplitudePolling() {
        amplitudeJob?.cancel()
        amplitudeJob = viewModelScope.launch {
            while (isActive) {
                if (_pttState.value == PttState.Recording) {
                    val amp = voiceRecorder.pollAmplitude()
                    _amplitude.value = amp
                } else {
                    _amplitude.value = 0
                }
                delay(50) // 20fps 更新
            }
        }
    }

    // ========== BluetoothMeshDelegate 实现 ==========
    
    override fun didReceiveMessage(message: CarCqMessage) {
        Log.d(TAG, "收到消息: type=${message.type}, sender=${message.sender}")
        
        // 只处理语音消息
        if (message.type == CarCqMessageType.Audio && message.content != null) {
            val voiceMessage = VoiceMessage(
                id = message.id,
                senderNickname = message.sender,
                senderPeerId = message.senderPeerID ?: "unknown",
                filePath = message.content,
                timestamp = message.timestamp.time
            )
            
            // 更新该成员的最后说话时间并置顶
            updatePeerLastSpoke(voiceMessage.senderPeerId)
            
            // 添加到最近消息列表
            val currentList = _recentMessages.value.toMutableList()
            currentList.add(0, voiceMessage)
            if (currentList.size > 10) {
                currentList.removeAt(currentList.size - 1)
            }
            _recentMessages.value = currentList
            
            // 入队或播放（自动处理冲突）
            handleIncomingVoice(voiceMessage)
        }
    }
    
    override fun didUpdatePeerList(peers: List<String>) {
        Log.d(TAG, "成员列表更新: $peers")
        refreshFilteredMembers()
        _isConnected.value = peers.isNotEmpty()
    }
    
    /**
     * 重新计算频道过滤后的成员列表
     */
    private fun refreshFilteredMembers() {
        val myChannel = _myChannel.value
        val allNicknames = meshService.getPeerNicknames()
        val allHopCounts = meshService.getPeerHopCounts()
        
        // 从 PeerManager 获取所有活跃节点的频道信息
        val peerChannels = mutableMapOf<String, String>()
        try {
            val activePeerIds = meshService.getActivePeerIDs()
            for (peerId in activePeerIds) {
                peerChannels[peerId] = meshService.getPeerChannel(peerId)
            }
        } catch (_: Exception) {}
        
        // 过滤同频道成员
        val peerInfoList = allNicknames
            .filter { (peerId, _) -> peerChannels[peerId] == myChannel }
            .map { (peerId, nickname) ->
                val rssi = meshService.getPeerRSSI()[peerId]
                val hopCount = allHopCounts[peerId] ?: 0
                val existingPeer = _connectedPeers.value.find { it.peerId == peerId }
                PeerInfo(
                    peerId = peerId,
                    nickname = nickname,
                    rssi = rssi,
                    lastSpokeAt = existingPeer?.lastSpokeAt ?: 0,
                    location = existingPeer?.location,
                    direction = existingPeer?.direction ?: "",
                    distance = existingPeer?.distance ?: "",
                    minHopCount = hopCount
                )
            }.sortedByDescending { it.lastSpokeAt }
        
        _connectedPeers.value = peerInfoList
    }
    
    override fun didReceiveChannelLeave(channel: String, fromPeer: String) {
        // 暂不处理
    }
    
    override fun didReceiveDeliveryAck(messageID: String, recipientPeerID: String) {
        // 暂不处理
    }
    
    override fun didReceiveReadReceipt(messageID: String, recipientPeerID: String) {
        // 暂不处理
    }

    override fun didReceiveVerifyChallenge(peerID: String, payload: ByteArray, timestampMs: Long) {
        // 暂不处理
    }

    override fun didReceiveVerifyResponse(peerID: String, payload: ByteArray, timestampMs: Long) {
        // 暂不处理
    }
    
    override fun didReceiveLocationUpdate(peerID: String, location: GeoLocation) {
        // 收到位置更新，更新 PeerInfo（不触发 UI 刷新）
        updatePeerLocation(peerID, location)
    }
    
    override fun decryptChannelMessage(encryptedContent: ByteArray, channel: String): String? {
        return null
    }
    
    override fun getNickname(): String? {
        return _myNickname.value
    }
    
    override fun isFavorite(peerID: String): Boolean {
        return false
    }

    // ========== 音效 ==========

    /** 初始化 ToneGenerator（启麦/收麦提示音） */
    private fun initToneGenerator() {
        try {
            toneGenerator = ToneGenerator(AudioManager.STREAM_MUSIC, 80)
            Log.i(TAG, "ToneGenerator 初始化完成")
        } catch (e: Exception) {
            Log.e(TAG, "ToneGenerator 初始化失败: $e")
        }
    }

    /** 播放启麦提示音（按下 PTT） */
    private fun playPttOnSound() {
        toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
        Log.d(TAG, "▶ 启麦提示音")
    }

    /** 播放收麦提示音（松开 PTT） */
    private fun playPttOffSound() {
        toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP2, 150)
        Log.d(TAG, "▶ 收麦提示音")
    }

    // ========== 生命周期 ==========

    override fun onCleared() {
        super.onCleared()
        stopPlayback()
        voiceRecorder.stop()
        amplitudeJob?.cancel()
        recordingJob?.cancel()
        playbackTimeoutJob?.cancel()
        toneGenerator?.release()
        toneGenerator = null
    }
    
    /**
     * 设置并保存昵称（持久化）
     */
    fun setNickname(nickname: String) {
        val trimmed = nickname.trim()
        if (trimmed.isEmpty()) return
        NicknameStorage.saveNickname(getApplication(), trimmed)
        _myNickname.value = trimmed
        Log.i(TAG, "昵称已保存: $trimmed")
        // 昵称变更后立即广播 Announcement
        meshService.forceBroadcastAnnounce()
    }
    
    /**
     * 切换频道码（4位数字）
     * 流程：先退网 → 切换频道 → 立即广播新 Announcement
     */
    fun setChannel(channel: String) {
        if (!channel.matches(Regex("^[0-9]{4}$"))) return
        val oldChannel = _myChannel.value
        if (oldChannel == channel) return
        
        viewModelScope.launch {
            // 1. 先退网（其他设备立即移除本机）
            meshService.sendLeaveAnnouncement()
            delay(100)
            
            // 2. 切换频道并持久化
            ChannelStorage.saveChannel(getApplication(), channel)
            _myChannel.value = channel
            
            // 3. 立即广播新频道（邻居立即可见）
            meshService.forceBroadcastAnnounce()
            
            // 4. 重新计算成员列表（过滤新频道）
            refreshFilteredMembers()
            
            Log.i(TAG, "频道切换: $oldChannel → $channel")
        }
    }
    
    /**
     * 启动 Mesh 服务
     */
    fun startMeshService() {
        meshService.startServices()
    }
    
    /**
     * 启动位置服务
     */
    private fun startLocationService() {
        locationService.onLocationChanged = { location ->
            _myLocation.value = location
            // 缓存位置用于嵌入 ANNOUNCE（不再发送单独的 LOCATION_UPDATE）
            meshService.updateCurrentLocation(location)
            // 位置更新时重新计算所有成员的距离方向（含 bearing 变化）
            recalculateAllPeerDirections()
        }
        locationService.start()
    }
    
    /**
     * 重新计算所有成员的距离方向（位置或 bearing 变化时调用）
     */
    private fun recalculateAllPeerDirections() {
        val myLoc = _myLocation.value ?: return
        // GPS bearing：车速 > 3.6km/h 时可靠，否则回退到正北
        val heading = if (myLoc.isBearingReliable) myLoc.bearing else null
        val updated = _connectedPeers.value.map { peer ->
            val peerLoc = peer.location ?: return@map peer
            val (direction, distance) = GeoUtils.relativeDistanceDirection(myLoc, peerLoc, heading)
            peer.copy(direction = direction, distance = distance)
        }
        _connectedPeers.value = updated
    }
    
    /**
     * 更新成员位置（收到 LOCATION_UPDATE 时调用）
     * 不触发 UI 刷新，只更新数据
     */
    fun updatePeerLocation(peerId: String, location: GeoLocation) {
        val updated = _connectedPeers.value.map { peer ->
            if (peer.peerId == peerId) {
                // 计算距离方向（如果有我的位置）
                val (direction, distance) = calculateDirectionDistance(location)
                peer.copy(location = location, direction = direction, distance = distance)
            } else peer
        }
        _connectedPeers.value = updated
    }
    
    /**
     * 计算距离方向文案（使用 GPS bearing 计算相对方向）
     */
    private fun calculateDirectionDistance(theirLocation: GeoLocation): Pair<String, String> {
        val myLoc = _myLocation.value ?: return Pair("", "")
        // GPS bearing 仅在车速 > 3.6km/h 时可靠
        val heading = if (myLoc.isBearingReliable) myLoc.bearing else null
        return try {
            GeoUtils.relativeDistanceDirection(myLoc, theirLocation, heading)
        } catch (e: Exception) {
            Pair("", "")
        }
    }
    
    /**
     * 更新成员最后说话时间并重新排序列表（最后说话的置顶）
     * 同时计算并更新距离方向
     */
    private fun updatePeerLastSpoke(peerId: String) {
        val now = System.currentTimeMillis()
        val updated = _connectedPeers.value.map { peer ->
            if (peer.peerId == peerId) {
                // 重新计算距离方向（用最新位置）
                val (direction, distance) = peer.location?.let { calculateDirectionDistance(it) } ?: Pair("", "")
                peer.copy(lastSpokeAt = now, direction = direction, distance = distance)
            } else peer
        }.sortedByDescending { it.lastSpokeAt }
        _connectedPeers.value = updated
    }
}

// ========== 数据类 ==========

/** PTT 状态 */
sealed class PttState {
    /** 空闲，可按 PTT */
    object Idle : PttState()
    /** 正在录音 */
    object Recording : PttState()
    /** 正在播放收到的语音，PTT 锁定 */
    object Playing : PttState()
    /** 冷却期（超时后或松手后），PTT 不可用，remainingSeconds 为 0 表示等待用户松手 */
    data class Cooldown(val remainingSeconds: Int) : PttState()
}

/** 成员信息 */
data class PeerInfo(
    val peerId: String,
    val nickname: String,
    val rssi: Int? = null,
    val lastSpokeAt: Long = 0,
    val location: GeoLocation? = null,  // GPS 位置（可能为 null）
    val direction: String = "",  // 显示用：方向文案
    val distance: String = "",   // 显示用：距离文案
    val minHopCount: Int = 0     // 到达此用户的最小跳数（0=直连）
)

/** 说话人信息 */
data class SpeakerInfo(
    val nickname: String,
    val peerId: String,
    val timestamp: Long,
    val minHopCount: Int = 0
)

/** 语音消息 */
data class VoiceMessage(
    val id: String,
    val senderNickname: String,
    val senderPeerId: String,
    val filePath: String,
    val timestamp: Long
)
