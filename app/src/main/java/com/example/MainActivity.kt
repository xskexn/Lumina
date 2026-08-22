package com.example

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {

    private lateinit var prefs: SharedPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        prefs = getSharedPreferences(RingLightService.PREFS_NAME, Context.MODE_PRIVATE)

        setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(planetaryDarkColor) // #121212 Immersive Dark
                ) {
                    RingLightDashboard(
                        prefs = prefs,
                        onToggleActive = { active ->
                            if (active) {
                                checkAndStartService()
                            } else {
                                stopRingLightService()
                            }
                        },
                        onRequestPermission = {
                            requestOverlayPermission()
                        },
                        onRequestNotificationPermission = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                requestPermissions(
                                    arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                                    101
                                )
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Trigger recomposition on resume to check permission state
        // We write/read SharedPreferences to sync compose state if it changed
    }

    private fun checkAndStartService() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Draw Over Apps Permission is required", Toast.LENGTH_LONG).show()
            requestOverlayPermission()
            prefs.edit().putBoolean("pref_light_active", false).apply()
            return
        }

        val serviceIntent = Intent(this, RingLightService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent)
        } else {
            startService(serviceIntent)
        }
    }

    private fun stopRingLightService() {
        val serviceIntent = Intent(this, RingLightService::class.java)
        stopService(serviceIntent)
    }

    private fun requestOverlayPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }
    }
}

// Global visual palette mappings for Immersive theme
private const val planetaryDarkColor = 0xFF121212
private val CardBackground = Color(0xFF1C1B1F)
private val AccentColor = Color(0xFFD0BCFF) // Purple Glow
private val ContainerBackground = Color(0xFF2B2930)
private val AccentBorder = Color(0xFF49454F)
private val TextPrimary = Color(0xFFE6E1E5)
private val TextSecondary = Color(0xFF938F99)
private val WarmGlowColor = Color(0xFFFFD8B1)

data class LightColorPreset(val name: String, val hex: String, val color: Color)

val ColorPresets = listOf(
    LightColorPreset("Warm Amber", "#FFD8B1", Color(0xFFFFD8B1)),
    LightColorPreset("Soft Ivory", "#FFF9C4", Color(0xFFFFF9C4)),
    LightColorPreset("Cool Daylight", "#E0F7FA", Color(0xFFE0F7FA)),
    LightColorPreset("Pure White", "#FFFFFF", Color(0xFFFFFFFF)),
    LightColorPreset("Solar Peach", "#FFE0B2", Color(0xFFFFE0B2)),
    LightColorPreset("Neon Purple", "#D0BCFF", Color(0xFFD0BCFF)),
    LightColorPreset("Pink Sunset", "#FFCDD2", Color(0xFFFFCDD2)),
    LightColorPreset("Emerald Mint", "#E8F5E9", Color(0xFFE8F5E9))
)

@Composable
fun RingLightDashboard(
    prefs: SharedPreferences,
    onToggleActive: (Boolean) -> Unit,
    onRequestPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    var showQuickTourDialog by remember { mutableStateOf(false) }

    // Observe permission status reactively
    var hasOverlayPermission by remember {
        mutableStateOf(Settings.canDrawOverlays(context))
    }

    // Polling effect or Lifecycle resumed check to update permission state seamlessly
    LaunchedEffect(Unit) {
        while (true) {
            val current = Settings.canDrawOverlays(context)
            if (current != hasOverlayPermission) {
                hasOverlayPermission = current
            }
            kotlinx.coroutines.delay(1000)
        }
    }

    // State bindings matching RingLightService expectations
    var isLightActive by remember {
        mutableStateOf(prefs.getBoolean("pref_light_active", false))
    }
    var lightType by remember {
        mutableStateOf(prefs.getString("pref_light_type", "BORDER") ?: "BORDER")
    }
    var selectedColorHex by remember {
        mutableStateOf(prefs.getString("pref_light_color_hex", "#FFFFFF") ?: "#FFFFFF")
    }
    var opacity by remember {
        mutableFloatStateOf(prefs.getFloat("pref_light_opacity", 0.8f))
    }
    var sizeValue by remember {
        mutableIntStateOf(prefs.getInt("pref_light_size", if (lightType == "BORDER") 30 else 160))
    }
    var floatStyle by remember {
        mutableStateOf(prefs.getString("pref_float_style", "SOLID") ?: "SOLID")
    }

    // Ensure the slider is sensitive to the current Light Type changes
    LaunchedEffect(lightType) {
        // Correct standard slider bounds when lightType shifts
        val currentSize = prefs.getInt("pref_light_size", -1)
        if (currentSize == -1) {
            sizeValue = if (lightType == "BORDER") 30 else 160
            prefs.edit().putInt("pref_light_size", sizeValue).apply()
        } else {
            sizeValue = currentSize
        }
    }

    fun updatePref(key: String, block: SharedPreferences.Editor.() -> Unit) {
        val editor = prefs.edit()
        editor.block()
        editor.apply()
    }

    // Pulsing/Glowing animation for Lumina header logo
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    if (showQuickTourDialog) {
        QuickTourDialog(
            onDismiss = { showQuickTourDialog = false }
        )
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = true,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = Color(0xFF202023),
                drawerContentColor = Color.White,
                modifier = Modifier.width(300.dp)
            ) {
                LuminaDrawerContent(
                    onShareClick = {
                        coroutineScope.launch { drawerState.close() }
                        val sendIntent = Intent().apply {
                            action = Intent.ACTION_SEND
                            putExtra(
                                Intent.EXTRA_TEXT,
                                "Illuminate your video calls and selfies with Lumina - Screen & Ring Light Overlay for Android!"
                            )
                            type = "text/plain"
                        }
                        val shareIntent = Intent.createChooser(sendIntent, "Share Lumina")
                        context.startActivity(shareIntent)
                    },
                    onQuickTourClick = {
                        coroutineScope.launch { drawerState.close() }
                        showQuickTourDialog = true
                    },
                    onContactUsClick = {
                        coroutineScope.launch { drawerState.close() }
                        val emailIntent = Intent(Intent.ACTION_SENDTO).apply {
                            data = Uri.parse("mailto:support@lumina.app?subject=Lumina%20Support%20%26%20Feedback")
                        }
                        try {
                            context.startActivity(emailIntent)
                        } catch (e: Exception) {
                            Toast.makeText(context, "Contact: support@lumina.app", Toast.LENGTH_LONG).show()
                        }
                    },
                    onExitClick = {
                        coroutineScope.launch { drawerState.close() }
                        (context as? Activity)?.finish()
                    }
                )
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .background(Color(planetaryDarkColor))
        ) {
            // Header Section with Menu button on the top left
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 24.dp, top = 16.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        coroutineScope.launch { drawerState.open() }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("menu_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Menu,
                        contentDescription = "Open menu",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Lumina",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        letterSpacing = (-0.5).sp,
                        fontFamily = FontFamily.SansSerif
                    )
                    Text(
                        text = "YOUR NIGHT LIGHT",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextSecondary,
                        letterSpacing = 1.5.sp
                    )
                }
            }

        // Visual Realistic Interactive Preview Section
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(280.dp)
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            // Soft Radial Glow background
            val parsedColor = remember(selectedColorHex) {
                try {
                    Color(android.graphics.Color.parseColor(selectedColorHex))
                } catch (e: Exception) {
                    Color.White
                }
            }

            // Clickable text-only container with no borders, backgrounds, or background glow elements
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable {
                        if (hasOverlayPermission) {
                            val nextState = !isLightActive
                            isLightActive = nextState
                            updatePref("pref_light_active") { putBoolean("pref_light_active", nextState) }
                            onToggleActive(nextState)
                        } else {
                            onRequestPermission()
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                // Lumina indicator (Unlit sleek branding when OFF, dynamic glowing neon when ON)
                LuminaView(
                    isLightActive = isLightActive,
                    selectedColor = parsedColor,
                    opacity = opacity,
                    modifier = Modifier.fillMaxWidth()
                )

                // Subtitle/Status overlay at bottom of Lumina container
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    Text(
                        text = if (isLightActive) "${(opacity * 100).toInt()}% INTENSITY" else "TOUCH TO START",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isLightActive) parsedColor.copy(alpha = 0.9f) else TextSecondary.copy(alpha = 0.7f),
                        letterSpacing = 1.5.sp,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }
            }
        }

        // Info prompt
        Text(
            text = if (lightType == "BORDER") {
                "Full Edge Screen Border frames other applications to completely light up your face."
            } else {
                "Draggable Ring can be placed directly next to your front camera for focused lens illumination."
            },
            fontSize = 13.sp,
            color = TextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp, vertical = 12.dp)
        )

        // Floating Settings Panel Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                .background(CardBackground)
                .border(
                    BorderStroke(1.dp, Brush.verticalGradient(listOf(AccentBorder, Color.Transparent))),
                    RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
                )
                .padding(horizontal = 24.dp, vertical = 28.dp)
        ) {
            // Draw over other apps permission status
            PermissionBanner(
                hasPermission = hasOverlayPermission,
                onRequestPermission = onRequestPermission,
                onRequestNotificationPermission = onRequestNotificationPermission
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Large Start/Stop Button
            Button(
                onClick = {
                    if (!hasOverlayPermission) {
                        onRequestPermission()
                        return@Button
                    }
                    val nextState = !isLightActive
                    isLightActive = nextState
                    updatePref("pref_light_active") { putBoolean("pref_light_active", nextState) }
                    onToggleActive(nextState)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .testTag("start_stop_button"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isLightActive) Color(0xFFCF6679) else AccentColor,
                    contentColor = if (isLightActive) Color.White else Color(0xFF381E72)
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp)
            ) {
                Icon(
                    imageVector = if (isLightActive) Icons.Rounded.Close else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isLightActive) "STOP LUMINA" else "START LUMINA",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp
                )
            }

            Spacer(modifier = Modifier.height(28.dp))

            // Settings Controls
            Text(
                text = "LIGHT MODE CONFIGURATION",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = AccentColor,
                letterSpacing = 1.5.sp,
                modifier = Modifier.padding(bottom = 12.dp)
            )

            // Light Type Toggle: Edge Border vs Floating Ring
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(ContainerBackground)
                    .padding(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (lightType == "BORDER") CardBackground else Color.Transparent)
                        .clickable {
                            lightType = "BORDER"
                            // adjust size accordingly
                            sizeValue = 30
                            updatePref("pref_light_type") {
                                putString("pref_light_type", "BORDER")
                                putInt("pref_light_size", 30)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Edge Border",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (lightType == "BORDER") Color.White else TextSecondary
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (lightType == "FLOAT") CardBackground else Color.Transparent)
                        .clickable {
                            lightType = "FLOAT"
                            sizeValue = 160
                            updatePref("pref_light_type") {
                                putString("pref_light_type", "FLOAT")
                                putInt("pref_light_size", 160)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Floating Lens Ring",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (lightType == "FLOAT") Color.White else TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Brightness (Opacity) Slider
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Brightness",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                Text(
                    text = "${(opacity * 100).toInt()}%",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = AccentColor
                )
            }
            Slider(
                value = opacity,
                onValueChange = { newValue ->
                    opacity = newValue
                    updatePref("pref_light_opacity") { putFloat("pref_light_opacity", newValue) }
                },
                valueRange = 0.1f..1.0f,
                colors = SliderDefaults.colors(
                    thumbColor = AccentColor,
                    activeTrackColor = AccentColor,
                    inactiveTrackColor = ContainerBackground
                ),
                modifier = Modifier.padding(vertical = 4.dp).testTag("brightness_slider")
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Size / Thickness Slider
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (lightType == "BORDER") "Border Thickness" else "Overlay Lens Diameter",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                Text(
                    text = "${sizeValue}dp",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = AccentColor
                )
            }
            Slider(
                value = sizeValue.toFloat(),
                onValueChange = { newValue ->
                    sizeValue = newValue.toInt()
                    updatePref("pref_light_size") { putInt("pref_light_size", newValue.toInt()) }
                },
                valueRange = if (lightType == "BORDER") 10f..80f else 80f..320f,
                colors = SliderDefaults.colors(
                    thumbColor = AccentColor,
                    activeTrackColor = AccentColor,
                    inactiveTrackColor = ContainerBackground
                ),
                modifier = Modifier.padding(vertical = 4.dp).testTag("thickness_slider")
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Color presets
            Text(
                text = "Color Tone Preset",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                modifier = Modifier.padding(bottom = 12.dp)
            )

            // Horizontal scrolling layout for premium custom color palettes
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ColorPresets.forEach { preset ->
                    val isSelected = selectedColorHex.lowercase() == preset.hex.lowercase()
                    val borderGlow = animateColorAsState(
                        targetValue = if (isSelected) AccentColor else Color.Transparent,
                        label = "borderGlow"
                    )

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(ContainerBackground)
                            .border(1.5.dp, borderGlow.value, RoundedCornerShape(12.dp))
                            .clickable {
                                selectedColorHex = preset.hex
                                updatePref("pref_light_color_hex") { putString("pref_light_color_hex", preset.hex) }
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .width(82.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(preset.color)
                                .border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = preset.name,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (isSelected) Color.White else TextSecondary,
                            textAlign = TextAlign.Center,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Low Power Warning text
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ContainerBackground)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = AccentColor,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Optimized for extreme low CPU overhead. Does not wake up background processes when the light is active.",
                    fontSize = 11.sp,
                    color = TextSecondary,
                    lineHeight = 15.sp,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
    }
}

@Composable
fun PermissionBanner(
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit
) {
    if (hasPermission) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF1B3B2B)) // Safe Green Forest
                .border(1.dp, Color(0xFF2E7D32), RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = Color(0xFF81C784),
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = "System Overlay Ready",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF3E2723)) // Rich Burgundy/Brown
                .border(1.dp, Color(0xFFD84315), RoundedCornerShape(16.dp))
                .clickable {
                    onRequestPermission()
                    onRequestNotificationPermission()
                }
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Warning,
                contentDescription = null,
                tint = Color(0xFFFF8A65),
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Permission Action Required",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    text = "Lumina needs permission to Draw Over Other Apps to display the overlay light. Tap here to set up.",
                    fontSize = 12.sp,
                    color = Color(0xFFFFCCBC),
                    lineHeight = 16.sp
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = Color(0xFFFFCCBC),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

fun Modifier.shadowIfActive(active: Boolean, color: Color): Modifier = this.then(
    if (active) {
        Modifier.drawWithContent {
            drawContent()
        }
    } else {
        Modifier
    }
)

@Composable
fun LuminaView(
    isLightActive: Boolean,
    selectedColor: Color,
    opacity: Float,
    modifier: Modifier = Modifier
) {
    // Glow scale pulsing
    val glowPulseTransition = rememberInfiniteTransition(label = "glowPulse")
    val glowScale by glowPulseTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glowScale"
    )

    // Smooth color state transitions for unlit vs lit color
    val animatedTextColor by animateColorAsState(
        targetValue = if (isLightActive) selectedColor else Color(0xFF424242),
        animationSpec = tween(800),
        label = "textColor"
    )

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        // 1. Neon/LED glow backdrop layers for "Lumina" (only when active)
        if (isLightActive) {
            // First outer glow
            Text(
                text = "LUMINA",
                fontSize = 44.sp,
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Bold,
                color = selectedColor.copy(alpha = opacity * 0.25f),
                letterSpacing = 8.sp,
                modifier = Modifier
                    .graphicsLayer(
                        scaleX = glowScale * 1.15f,
                        scaleY = glowScale * 1.15f,
                        alpha = opacity * 0.5f
                    )
                    .blur(16.dp)
            )
            // Second inner glow
            Text(
                text = "LUMINA",
                fontSize = 44.sp,
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Bold,
                color = selectedColor.copy(alpha = opacity * 0.55f),
                letterSpacing = 8.sp,
                modifier = Modifier
                    .graphicsLayer(
                        scaleX = glowScale * 1.05f,
                        scaleY = glowScale * 1.05f,
                        alpha = opacity * 0.8f
                    )
                    .blur(6.dp)
            )
        }

        // 2. Foreground sleek text layer
        Text(
            text = "LUMINA",
            fontSize = 44.sp,
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Bold,
            color = animatedTextColor,
            letterSpacing = 8.sp,
            style = LocalTextStyle.current.copy(
                shadow = if (isLightActive) {
                    androidx.compose.ui.graphics.Shadow(
                        color = selectedColor.copy(alpha = opacity),
                        blurRadius = 15f
                    )
                } else null
            )
        )
    }
}

@Composable
fun LuminaDrawerContent(
    onShareClick: () -> Unit,
    onQuickTourClick: () -> Unit,
    onContactUsClick: () -> Unit,
    onExitClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF202023))
    ) {
        // Top Header Section with geometric angular artwork (matching reference design)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .drawBehind {
                    // Dark geometric polygon background styling
                    drawRect(Color(0xFF25252A))

                    val path1 = Path().apply {
                        moveTo(0f, 0f)
                        lineTo(size.width * 0.85f, 0f)
                        lineTo(size.width * 0.35f, size.height)
                        lineTo(0f, size.height)
                        close()
                    }
                    drawPath(path1, Color(0xFF2D2D34))

                    val path2 = Path().apply {
                        moveTo(size.width * 0.45f, 0f)
                        lineTo(size.width, 0f)
                        lineTo(size.width, size.height * 0.70f)
                        lineTo(size.width * 0.15f, size.height)
                        close()
                    }
                    drawPath(path2, Color(0xFF34343D).copy(alpha = 0.6f))

                    val path3 = Path().apply {
                        moveTo(size.width * 0.65f, 0f)
                        lineTo(size.width, size.height * 0.30f)
                        lineTo(size.width, size.height)
                        lineTo(size.width * 0.50f, size.height)
                        close()
                    }
                    drawPath(path3, Color(0xFF3C3C46).copy(alpha = 0.5f))
                }
                .padding(start = 24.dp, end = 20.dp, top = 48.dp, bottom = 20.dp),
            contentAlignment = Alignment.BottomStart
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NightsStay,
                        contentDescription = null,
                        tint = Color(0xFFFFB74D), // Golden Amber
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Lumina",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFFFB74D),
                        letterSpacing = 0.5.sp
                    )
                }

                Text(
                    text = "Smart Screen & Lens Glow",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    letterSpacing = (-0.2).sp
                )
                Text(
                    text = "Illuminates calls & selfies",
                    fontSize = 12.sp,
                    color = Color(0xFFB0B0B8)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Navigation Items
        DrawerMenuItem(
            icon = Icons.Rounded.Share,
            title = "Share",
            testTag = "drawer_item_share",
            onClick = onShareClick
        )

        DrawerMenuItem(
            icon = Icons.Rounded.Info,
            title = "Quick Tour",
            testTag = "drawer_item_quick_tour",
            onClick = onQuickTourClick
        )

        DrawerMenuItem(
            icon = Icons.Rounded.Email,
            title = "Contact us",
            testTag = "drawer_item_contact_us",
            onClick = onContactUsClick
        )

        DrawerMenuItem(
            icon = Icons.Rounded.Close,
            title = "Exit",
            testTag = "drawer_item_exit",
            onClick = onExitClick
        )
    }
}

@Composable
fun DrawerMenuItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clickable(onClick = onClick)
            .testTag(testTag)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = Color(0xFFD0D0D8),
            modifier = Modifier.size(24.dp)
        )
        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White
        )
    }
}

@Composable
fun QuickTourDialog(
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF26262A),
        titleContentColor = Color.White,
        textContentColor = Color(0xFFD0D0D8),
        icon = {
            Icon(
                imageVector = Icons.Rounded.NightsStay,
                contentDescription = null,
                tint = Color(0xFFFFB74D),
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Text(
                text = "Welcome to Lumina",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                QuickTourFeatureRow(
                    icon = Icons.Rounded.CropFree,
                    title = "Screen Border Light",
                    description = "Draws a glowing border along your display perimeter to illuminate your face over Skype, WhatsApp, Meet, or FaceTime."
                )
                QuickTourFeatureRow(
                    icon = Icons.Rounded.ControlCamera,
                    title = "Draggable Lens Ring",
                    description = "Position a compact glow light directly adjacent to your front-facing camera lens for targeted selfie fill light."
                )
                QuickTourFeatureRow(
                    icon = Icons.Rounded.Tune,
                    title = "Tone & Brightness",
                    description = "Adjust light intensity and switch between warm amber, soft ivory, cool daylight, and vibrant tones."
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentColor,
                    contentColor = Color(0xFF381E72)
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("quick_tour_got_it_button")
            ) {
                Text(
                    text = "Got it",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    )
}

@Composable
fun QuickTourFeatureRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF34343A)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color(0xFFFFB74D),
                modifier = Modifier.size(20.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                fontSize = 12.sp,
                color = Color(0xFFB0B0B8),
                lineHeight = 16.sp
            )
        }
    }
}

