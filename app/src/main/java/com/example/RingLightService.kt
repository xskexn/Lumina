package com.example

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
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

class RingLightService : Service(), LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {

    companion object {
        const val CHANNEL_ID = "RingLightServiceChannel"
        const val NOTIFICATION_ID = 8881
        const val ACTION_STOP_LIGHT = "com.example.ACTION_STOP_LIGHT"
        const val PREFS_NAME = "ring_light_prefs"
    }

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val myViewModelStore = ViewModelStore()

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    override val viewModelStore: ViewModelStore
        get() = myViewModelStore

    private lateinit var windowManager: WindowManager
    private lateinit var prefs: SharedPreferences
    private var composeView: ComposeView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    // Compose states driving the overlay reactivity
    private var lightType by mutableStateOf("BORDER")
    private var lightColorHex by mutableStateOf("#FFFFFF")
    private var opacity by mutableStateOf(0.8f)
    private var sizeDp by mutableStateOf(30)
    private var floatStyle by mutableStateOf("DONUT")

    // Location coordinates of the floating bubble overlay
    private var floatX by mutableIntStateOf(100)
    private var floatY by mutableIntStateOf(200)

    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { sharedPreferences, key ->
        when (key) {
            "pref_light_active" -> {
                val active = sharedPreferences.getBoolean("pref_light_active", false)
                if (!active) {
                    stopSelf()
                }
            }
            "pref_light_type", "pref_light_color_hex", "pref_light_opacity", "pref_light_size", "pref_float_style" -> {
                readPrefsAndUpdateState()
                updateOverlayWindow()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
        lifecycleRegistry.currentState = Lifecycle.State.STARTED

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.registerOnSharedPreferenceChangeListener(preferenceListener)

        readPrefsAndUpdateState()
        startForegroundServiceCompat()
        showOverlay()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_LIGHT) {
            prefs.edit().putBoolean("pref_light_active", false).apply()
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        prefs.unregisterOnSharedPreferenceChangeListener(preferenceListener)
        removeOverlay()
        super.onDestroy()
    }

    private fun readPrefsAndUpdateState() {
        lightType = prefs.getString("pref_light_type", "BORDER") ?: "BORDER"
        lightColorHex = prefs.getString("pref_light_color_hex", "#FFFFFF") ?: "#FFFFFF"
        opacity = prefs.getFloat("pref_light_opacity", 0.8f)
        sizeDp = prefs.getInt("pref_light_size", if (lightType == "BORDER") 30 else 160)
        floatStyle = prefs.getString("pref_float_style", "DONUT") ?: "DONUT"
        
        floatX = prefs.getInt("pref_float_x", 100)
        floatY = prefs.getInt("pref_float_y", 200)
    }

    private fun startForegroundServiceCompat() {
        createNotificationChannel()

        val notificationIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, notificationIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val turnOffIntent = Intent(this, RingLightService::class.java).apply {
            action = ACTION_STOP_LIGHT
        }
        val turnOffPendingIntent = PendingIntent.getService(
            this, 1, turnOffIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Screen Ring Light Active")
            .setContentText("Illuminating your face. Tap to customize.")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentIntent(pendingIntent)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Turn Off",
                turnOffPendingIntent
            )
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Screen Ring Light",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps the screen ring light overlay active in the background."
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun showOverlay() {
        if (composeView != null) return

        val params = getWindowLayoutParams()
        layoutParams = params

        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@RingLightService)
            setViewTreeSavedStateRegistryOwner(this@RingLightService)
            setViewTreeViewModelStoreOwner(this@RingLightService)
            setContent {
                RingLightOverlayContent()
            }
        }

        try {
            windowManager.addView(view, params)
            composeView = view
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun updateOverlayWindow() {
        val view = composeView ?: return
        val currentParams = layoutParams ?: return
        val newParams = getWindowLayoutParams()

        // If the light type changed (MATCH_PARENT vs specific size), we MUST recreate the overlay
        // to avoid ComposeView remaining measured at the wrong size.
        val isCurrentBorder = currentParams.width == WindowManager.LayoutParams.MATCH_PARENT
        val isNewBorder = newParams.width == WindowManager.LayoutParams.MATCH_PARENT

        if (isCurrentBorder != isNewBorder) {
            removeOverlay()
            showOverlay()
        } else if (!isNewBorder) {
            // It's FLOAT mode, and position or size changed, so update existing layout
            layoutParams = newParams
            try {
                windowManager.updateViewLayout(view, newParams)
            } catch (e: Exception) {
                removeOverlay()
                showOverlay()
            }
        }
    }

    private fun removeOverlay() {
        composeView?.let {
            try {
                windowManager.removeView(it)
            } catch (e: Exception) {
                e.printStackTrace()
            }
            composeView = null
            layoutParams = null
        }
    }

    private fun getWindowLayoutParams(): WindowManager.LayoutParams {
        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        return if (lightType == "BORDER") {
            WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                windowType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            )
        } else {
            val density = resources.displayMetrics.density
            val sizePx = (sizeDp * density).toInt()

            WindowManager.LayoutParams(
                sizePx,
                sizePx,
                windowType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = floatX
                y = floatY
            }
        }
    }

    @Composable
    private fun RingLightOverlayContent() {
        val parsedColor = remember(lightColorHex) {
            try {
                Color(android.graphics.Color.parseColor(lightColorHex))
            } catch (e: Exception) {
                Color.White
            }
        }

        if (lightType == "BORDER") {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Transparent)
                    .border(
                        width = sizeDp.dp,
                        color = parsedColor.copy(alpha = opacity)
                    )
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Transparent)
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = {},
                            onDragEnd = {
                                prefs.edit()
                                    .putInt("pref_float_x", floatX)
                                    .putInt("pref_float_y", floatY)
                                    .apply()
                            },
                            onDragCancel = {
                                prefs.edit()
                                    .putInt("pref_float_x", floatX)
                                    .putInt("pref_float_y", floatY)
                                    .apply()
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                floatX += dragAmount.x.toInt()
                                floatY += dragAmount.y.toInt()

                                layoutParams?.let { params ->
                                    params.x = floatX
                                    params.y = floatY
                                    try {
                                        windowManager.updateViewLayout(composeView, params)
                                    } catch (e: Exception) {
                                        e.printStackTrace()
                                    }
                                }
                            }
                        )
                    }
            ) {
                if (floatStyle == "DONUT") {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Transparent)
                            .border(
                                width = (sizeDp / 4).dp,
                                color = parsedColor.copy(alpha = opacity),
                                shape = CircleShape
                            )
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                color = parsedColor.copy(alpha = opacity),
                                shape = CircleShape
                            )
                    )
                }
            }
        }
    }
}
