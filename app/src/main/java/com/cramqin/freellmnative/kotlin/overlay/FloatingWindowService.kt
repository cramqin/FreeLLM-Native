package com.cramqin.freellmnative.overlay

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.cramqin.freellmnative.R
import com.cramqin.freellmnative.MainActivity
import com.cramqin.freellmnative.server.FreeLLMServerService
import com.cramqin.freellmnative.server.LiveRuntimeState
import com.cramqin.freellmnative.ui.state.AppPreferences
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Floating Runtime Overlay Service ("Display over other apps").
 *
 * Displays a live, floating HyperOS-styled glass HUD containing the active model runtime,
 * current hopping/failover state, and hop ladder above any application.
 *
 * Features:
 * - Compact Pill Mode & Expanded Card Mode
 * - Draggable anywhere on screen (with position saving)
 * - Pinning toggle to prevent accidental drag
 * - HyperOS Frosted Glass Styling with customizable tint and scale
 */
class FloatingWindowService : Service(), LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val _viewModelStore = ViewModelStore()

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = _viewModelStore
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

    private var windowManager: WindowManager? = null
    private var composeView: ComposeView? = null
    private var windowParams: WindowManager.LayoutParams? = null

    companion object {
        const val ACTION_SHOW = "com.cramqin.freellmnative.action.SHOW_FLOATING_WINDOW"
        const val ACTION_HIDE = "com.cramqin.freellmnative.action.HIDE_FLOATING_WINDOW"
        const val ACTION_TOGGLE = "com.cramqin.freellmnative.action.TOGGLE_FLOATING_WINDOW"

        private val _isShowingState = MutableStateFlow(false)
        val isShowingState: StateFlow<Boolean> = _isShowingState.asStateFlow()

        private val _scaleState = MutableStateFlow(0.80f)
        val scaleState: StateFlow<Float> = _scaleState.asStateFlow()

        private val _tintState = MutableStateFlow(GlassTintColor.SLATE.id)
        val tintState: StateFlow<String> = _tintState.asStateFlow()

        fun updateScale(scale: Float) {
            _scaleState.value = scale
        }

        fun updateTint(tintId: String) {
            _tintState.value = tintId
        }

        fun isOverlayPermitted(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Settings.canDrawOverlays(context)
            } else {
                true
            }
        }

        fun requestOverlayPermission(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(intent)
            }
        }

        fun showOverlay(context: Context) {
            if (!isOverlayPermitted(context)) return
            _scaleState.value = AppPreferences.getFloatingWindowScale(context)
            _tintState.value = AppPreferences.getFloatingGlassTint(context)
            val intent = Intent(context, FloatingWindowService::class.java).apply {
                action = ACTION_SHOW
            }
            context.startService(intent)
        }

        fun hideOverlay(context: Context) {
            val intent = Intent(context, FloatingWindowService::class.java).apply {
                action = ACTION_HIDE
            }
            context.startService(intent)
        }

        fun toggleOverlay(context: Context) {
            if (_isShowingState.value) {
                hideOverlay(context)
            } else {
                showOverlay(context)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performAttach()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        _scaleState.value = AppPreferences.getFloatingWindowScale(this)
        _tintState.value = AppPreferences.getFloatingGlassTint(this)
        com.cramqin.freellmnative.server.FreeLLMServerService.initLastCompletedFromDatabase(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE -> {
                removeOverlayView()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE -> {
                if (_isShowingState.value) {
                    removeOverlayView()
                    stopSelf()
                    return START_NOT_STICKY
                } else {
                    createOrUpdateOverlayView()
                }
            }
            else -> {
                createOrUpdateOverlayView()
            }
        }
        return START_STICKY
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createOrUpdateOverlayView() {
        if (!isOverlayPermitted(this)) {
            stopSelf()
            return
        }

        if (composeView != null) return

        val initialX = AppPreferences.getFloatingPosX(this)
        val initialY = AppPreferences.getFloatingPosY(this)

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initialX
            y = initialY
        }
        windowParams = params

        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@FloatingWindowService)
            setViewTreeViewModelStoreOwner(this@FloatingWindowService)
            setViewTreeSavedStateRegistryOwner(this@FloatingWindowService)

            setContent {
                FloatingWindowContent(
                    service = this@FloatingWindowService,
                    onClose = {
                        removeOverlayView()
                        stopSelf()
                    }
                )
            }
        }

        // Setup touch drag listener
        var initialTouchX = 0f
        var initialTouchY = 0f
        var initialParamX = 0
        var initialParamY = 0
        var isMoving = false

        view.setOnTouchListener { _, event ->
            val isPinned = AppPreferences.isFloatingPinned(this@FloatingWindowService)
            if (isPinned) {
                return@setOnTouchListener false
            }

            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    initialParamX = params.x
                    initialParamY = params.y
                    isMoving = false
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val deltaX = (event.rawX - initialTouchX).toInt()
                    val deltaY = (event.rawY - initialTouchY).toInt()
                    if (Math.abs(deltaX) > 8 || Math.abs(deltaY) > 8) {
                        isMoving = true
                        params.x = initialParamX + deltaX
                        params.y = initialParamY + deltaY
                        try {
                            windowManager?.updateViewLayout(view, params)
                        } catch (_: Exception) {}
                        true
                    } else {
                        false
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (isMoving) {
                        AppPreferences.setFloatingPosX(this@FloatingWindowService, params.x)
                        AppPreferences.setFloatingPosY(this@FloatingWindowService, params.y)
                        true
                    } else {
                        false
                    }
                }
                else -> false
            }
        }

        try {
            windowManager?.addView(view, params)
            composeView = view
            _isShowingState.value = true
        } catch (e: Exception) {
            e.printStackTrace()
            stopSelf()
        }
    }

    private fun removeOverlayView() {
        composeView?.let { view ->
            try {
                windowManager?.removeView(view)
            } catch (_: Exception) {}
        }
        composeView = null
        windowParams = null
        _isShowingState.value = false
    }

    override fun onDestroy() {
        super.onDestroy()
        removeOverlayView()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        _viewModelStore.clear()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

@Composable
private fun FloatingWindowContent(
    service: FloatingWindowService,
    onClose: () -> Unit
) {
    val context = service
    val liveRuntime by FreeLLMServerService.liveRuntimeState.collectAsState()
    var isCompact by remember { mutableStateOf(AppPreferences.isFloatingCompact(context)) }
    var isPinned by remember { mutableStateOf(AppPreferences.isFloatingPinned(context)) }

    val tintId by FloatingWindowService.tintState.collectAsState()
    val tint = remember(tintId) { GlassTintColor.fromId(tintId) }
    val windowScale by FloatingWindowService.scaleState.collectAsState()
    val isDark = isSystemInDarkTheme()

    val standardDensity = LocalDensity.current
    val scaledDensity = remember(standardDensity, windowScale) {
        Density(
            density = standardDensity.density * windowScale,
            fontScale = standardDensity.fontScale * windowScale
        )
    }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(liveRuntime.isRunning, liveRuntime.lastCompletedAtMs) {
        while (isActive) {
            val isRecent = !liveRuntime.isRunning && liveRuntime.lastCompletedAtMs > 0L && (System.currentTimeMillis() - liveRuntime.lastCompletedAtMs) < 45_000L
            val interval = if (liveRuntime.isRunning || isRecent) 1000L else 3000L
            delay(interval)
            nowMs = System.currentTimeMillis()
        }
    }

    // Live heartbeat pulse
    val infiniteTransition = rememberInfiniteTransition(label = "overlayLivePulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "overlayPulseScale"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "overlayPulseAlpha"
    )

    val isHopping = liveRuntime.isRunning && liveRuntime.status == "HOPPING"
    val isInProgress = liveRuntime.isRunning && !isHopping
    val isRecentlyCompleted = !liveRuntime.isRunning && liveRuntime.lastCompletedAtMs > 0L && (nowMs - liveRuntime.lastCompletedAtMs) < 45_000L && liveRuntime.currentModel.isNotEmpty()
    val isLiveActive = liveRuntime.isRunning || isRecentlyCompleted

    val elapsedSec = if (liveRuntime.isRunning) {
        if (liveRuntime.startedAtMs > 0L) maxOf(0L, (nowMs - liveRuntime.startedAtMs) / 1000L) else 0L
    } else if (isRecentlyCompleted) {
        maxOf(0L, (nowMs - liveRuntime.lastCompletedAtMs) / 1000L)
    } else {
        0L
    }

    val isStopped = !liveRuntime.isRunning && isRecentlyCompleted && liveRuntime.status == "STOPPED"
    val isFailed = !liveRuntime.isRunning && isRecentlyCompleted && (liveRuntime.status == "FAILED" || liveRuntime.status == "TIMEOUT")
    val isNormalCompleted = isRecentlyCompleted && !isStopped && !isFailed

    val statusDotColor = when {
        isHopping -> Color(0xFFF59E0B)
        isInProgress -> Color(0xFF06B6D4)
        isStopped -> Color(0xFFF59E0B)
        isFailed -> Color(0xFFEF4444)
        isNormalCompleted -> Color(0xFF10B981)
        else -> if (isDark) Color(0xFF9CA3AF) else Color(0xFF6B7280)
    }

    val displayModel = if (isLiveActive) liveRuntime.currentModel else "FreeLLMAPI"

    CompositionLocalProvider(LocalDensity provides scaledDensity) {
        Box(
            modifier = Modifier.padding(2.dp)
        ) {
        if (isCompact) {
            // Compact Pill Mode (Circle status color beside model name)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(24.dp))
                    .background(if (isDark) tint.bgDark else tint.bgLight)
                    .border(
                        width = 1.dp,
                        color = if (isDark) tint.borderDark else tint.borderLight,
                        shape = RoundedCornerShape(24.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Pulsing status dot
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .graphicsLayer {
                                if (liveRuntime.isRunning || isRecentlyCompleted) {
                                    scaleX = pulseScale
                                    scaleY = pulseScale
                                    alpha = pulseAlpha
                                }
                            }
                            .clip(CircleShape)
                            .background(statusDotColor)
                    )

                    // Model name currently in progress / active
                    Text(
                        text = displayModel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDark) Color(0xFFF3F4F6) else Color(0xFF111827),
                        maxLines = 1
                    )

                    val liveIn = liveRuntime.inputTokens
                    val liveOut = liveRuntime.outputTokens
                    if (liveRuntime.isRunning && liveIn != null) {
                        Text(
                            text = "↓${formatTokenCount(liveIn)}",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF06B6D4)
                        )
                    } else if (!liveRuntime.isRunning && (liveIn != null || liveOut != null)) {
                        Text(
                            text = "${formatTokenCount(liveIn ?: 0)}/${formatTokenCount(liveOut ?: 0)}",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (isDark) Color(0xFF9CA3AF) else Color(0xFF6B7280)
                        )
                    }

                    if (isPinned) {
                        Text(
                            text = "📌",
                            fontSize = 10.sp
                        )
                    }

                    // Expand action button
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .clickable {
                                isCompact = false
                                AppPreferences.setFloatingCompact(context, false)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "⤢",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = tint.accentColor
                        )
                    }

                    // Close action button
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onClose),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "✕",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDark) Color(0xFF9CA3AF) else Color(0xFF6B7280)
                        )
                    }
                }
            }
        } else {
            // Expanded Card Mode (All info from card except client app, client IP, key label, timestamp)
            Box(
                modifier = Modifier
                    .width(300.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (isDark) tint.bgDark else tint.bgLight)
                    .border(
                        width = 1.dp,
                        color = if (isDark) tint.borderDark else tint.borderLight,
                        shape = RoundedCornerShape(18.dp)
                    )
                    .padding(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Top Row: Status badge & Window Action controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val statusBg = when {
                            isHopping -> if (isDark) Color(0x33F59E0B) else Color(0x22F59E0B)
                            isInProgress -> if (isDark) Color(0x3306B6D4) else Color(0x2206B6D4)
                            isStopped -> if (isDark) Color(0x33F59E0B) else Color(0x22F59E0B)
                            isFailed -> if (isDark) Color(0x33EF4444) else Color(0x22EF4444)
                            isNormalCompleted -> if (isDark) Color(0x3310B981) else Color(0x2210B981)
                            else -> if (isDark) Color(0x266B7280) else Color(0x1F9CA3AF)
                        }
                        val statusLabel = when {
                            isHopping -> "🔀 HOPPING (Attempt ${liveRuntime.attempt}) • ${elapsedSec}s"
                            isInProgress -> "⏳ IN PROGRESS • ${elapsedSec}s"
                            isStopped -> "⏹️ STOPPED • ${elapsedSec}s AGO"
                            isFailed -> "❌ FAILED • ${elapsedSec}s AGO"
                            isNormalCompleted -> "ACTIVE • ${elapsedSec}s AGO"
                            else -> "IDLE • NO REQUESTS"
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(statusBg)
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .graphicsLayer {
                                            if (liveRuntime.isRunning || isRecentlyCompleted) {
                                                scaleX = pulseScale
                                                scaleY = pulseScale
                                                alpha = pulseAlpha
                                            }
                                        }
                                        .clip(CircleShape)
                                        .background(statusDotColor)
                                )
                                Text(
                                    text = statusLabel,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = statusDotColor
                                )
                            }
                        }

                        // Window Controls: Next, Pin, Compact, Close
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (liveRuntime.isRunning) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (isDark) Color(0x33F59E0B) else Color(0x22F59E0B))
                                        .clickable {
                                            FreeLLMServerService.forceNextModel(context) { _, msg ->
                                                android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                        .padding(horizontal = 6.dp, vertical = 3.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "⏭️ Next",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFF59E0B)
                                    )
                                }
                            }

                            // Pin toggle
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(if (isPinned) Color(0x33F59E0B) else Color.Transparent)
                                    .clickable {
                                        isPinned = !isPinned
                                        AppPreferences.setFloatingPinned(context, isPinned)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "📌",
                                    fontSize = 11.sp
                                )
                            }

                            // Collapse to Compact
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        isCompact = true
                                        AppPreferences.setFloatingCompact(context, true)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "⤡",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = tint.accentColor
                                )
                            }

                            // Close button
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onClose),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "✕",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isDark) Color(0xFF9CA3AF) else Color(0xFF6B7280)
                                )
                            }
                        }
                    }

                    // Model Name & Provider Badge
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = displayModel,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) Color(0xFFF9FAFB) else Color(0xFF111827),
                                maxLines = 1
                            )
                            if (!liveRuntime.requestedModel.isNullOrBlank() && liveRuntime.requestedModel != liveRuntime.currentModel) {
                                Text(
                                    text = "🔀 Routed from: ${liveRuntime.requestedModel}",
                                    fontSize = 10.sp,
                                    color = Color(0xFFF59E0B),
                                    maxLines = 1
                                )
                            }
                        }

                        if (liveRuntime.currentPlatform.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (isDark) Color(0x44262A30) else Color(0x33E5E7EB))
                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = liveRuntime.currentPlatform.uppercase(),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = tint.accentColor
                                )
                            }
                        }
                    }

                    // Hop Trail Box (if hops are available)
                    if (liveRuntime.hops.isNotEmpty() && (liveRuntime.hops.size > 1 || isHopping || isInProgress)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isDark) Color(0x33000000) else Color(0x1F000000))
                                .padding(8.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = if (liveRuntime.hops.size > 1 || isHopping) {
                                        "FAILOVER & HOP TRAIL (${liveRuntime.hops.size} attempts)"
                                    } else {
                                        "ACTIVE ROUTE ATTEMPT"
                                    },
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isHopping) Color(0xFFF59E0B) else if (isInProgress) Color(0xFF06B6D4) else if (isDark) Color(0xFF9CA3AF) else Color(0xFF6B7280)
                                )

                                liveRuntime.hops.forEach { hop ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            val (badgeBg, badgeTextColor, badgeText) = when (hop.outcome) {
                                                "in_progress" -> Triple(Color(0x3306B6D4), Color(0xFF06B6D4), "⏳ Hop ${hop.attempt}")
                                                "failed" -> Triple(Color(0x33EF4444), Color(0xFFEF4444), "❌ Hop ${hop.attempt}")
                                                else -> Triple(Color(0x3310B981), Color(0xFF10B981), "✅ Hop ${hop.attempt}")
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(badgeBg)
                                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = badgeText,
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = badgeTextColor
                                                )
                                            }
                                            Column {
                                                Text(
                                                    text = "${hop.model} (${hop.platform})",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = if (isDark) Color(0xFFE5E7EB) else Color(0xFF1F2937),
                                                    maxLines = 1
                                                )
                                                if (!hop.error.isNullOrBlank()) {
                                                    Text(
                                                        text = hop.error.take(35),
                                                        fontSize = 8.sp,
                                                        color = Color(0xFFEF4444),
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }

                                        Column(horizontalAlignment = Alignment.End) {
                                            if (hop.durationMs != null) {
                                                Text(
                                                    text = "${hop.durationMs}ms",
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color(0xFF10B981)
                                                )
                                            } else if (hop.outcome == "in_progress") {
                                                Text(
                                                    text = "...",
                                                    fontSize = 9.sp,
                                                    color = Color(0xFF06B6D4)
                                                )
                                            }
                                            if (hop.inputTokens != null || hop.outputTokens != null) {
                                                Text(
                                                    text = "${formatTokenCount(hop.inputTokens ?: 0)}/${formatTokenCount(hop.outputTokens ?: 0)}",
                                                    fontSize = 8.sp,
                                                    color = if (isDark) Color(0xFF9CA3AF) else Color(0xFF6B7280)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Divider
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .size(1.dp)
                            .background(if (isDark) Color(0x22FFFFFF) else Color(0x1F000000))
                    )

                    // Metrics Grid (Latency, Tokens, Result, Hops)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(text = "LATENCY", fontSize = 9.sp, color = if (isDark) Color(0xFF9CA3AF) else Color(0xFF6B7280))
                            Text(
                                text = if (liveRuntime.isRunning) "⚡ ${elapsedSec}s" else "⚡ ${liveRuntime.latencyMs ?: 0}ms",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isDark) Color(0xFFF3F4F6) else Color(0xFF111827)
                            )
                        }
                        Column {
                            val liveIn = liveRuntime.inputTokens
                            val liveOut = liveRuntime.outputTokens
                            Text(text = "TOKENS", fontSize = 9.sp, color = if (isDark) Color(0xFF9CA3AF) else Color(0xFF6B7280))
                            Text(
                                text = when {
                                    liveRuntime.isRunning && liveIn != null -> "↓${formatTokenCount(liveIn)} •··"
                                    liveRuntime.isRunning -> "streaming..."
                                    liveIn != null || liveOut != null -> {
                                        val inStr = formatTokenCount(liveIn ?: 0)
                                        val outStr = formatTokenCount(liveOut ?: 0)
                                        "$inStr in / $outStr out"
                                    }
                                    else -> "—"
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isDark) Color(0xFFF3F4F6) else Color(0xFF111827)
                            )
                        }
                        Column {
                            Text(text = "RESULT", fontSize = 9.sp, color = if (isDark) Color(0xFF9CA3AF) else Color(0xFF6B7280))
                            Text(
                                text = when {
                                    isHopping -> "FAILOVER"
                                    isInProgress -> "STREAMING"
                                    liveRuntime.status == "COMPLETED" -> "200 OK"
                                    else -> "IDLE"
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = when {
                                    isHopping -> Color(0xFFF59E0B)
                                    isInProgress -> Color(0xFF06B6D4)
                                    liveRuntime.status == "COMPLETED" -> Color(0xFF10B981)
                                    else -> if (isDark) Color(0xFF9CA3AF) else Color(0xFF6B7280)
                                }
                            )
                        }
                        if (liveRuntime.hops.size > 1 || isHopping) {
                            Column {
                                Text(text = "HOPS", fontSize = 9.sp, color = if (isDark) Color(0xFF9CA3AF) else Color(0xFF6B7280))
                                Text(
                                    text = "${liveRuntime.hops.size} tries",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isHopping) Color(0xFFF59E0B) else Color(0xFF3B82F6)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
}

private fun formatTokenCount(tokens: Int): String {
    return if (tokens >= 100_000) {
        if (tokens >= 1_000_000) String.format(java.util.Locale.US, "%.1fM", tokens / 1_000_000.0)
        else String.format(java.util.Locale.US, "%.1fk", tokens / 1_000.0)
    } else {
        java.text.NumberFormat.getInstance(java.util.Locale.US).format(tokens)
    }
}
