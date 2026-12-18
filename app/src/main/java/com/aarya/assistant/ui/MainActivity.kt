package com.aarya.assistant.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.aarya.assistant.AaryaApp
import com.aarya.assistant.data.AaryaSettings
import com.aarya.assistant.data.AppLanguage
import com.aarya.assistant.data.LlmMode
import com.aarya.assistant.data.TriggerMode
import com.aarya.assistant.service.AaryaAccessibilityService
import com.aarya.assistant.service.AaryaAssistantService
import com.aarya.assistant.voice.SpeechRecognizerClient
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var refreshTick by mutableIntStateOf(0)
    private var autoListenTick by mutableIntStateOf(0)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        refreshTick++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (shouldAutoListen(intent)) autoListenTick++
        val app = application as AaryaApp

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF34D399),
                    background = Color(0xFF0D0F14),
                    surface = Color(0xFF171B23),
                ),
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AaryaRootScreen(
                        app = app,
                        refreshKey = refreshTick,
                        autoListenKey = autoListenTick,
                        onBumpRefresh = { refreshTick++ },
                        onRequestCorePermissions = { requestCorePermissions() },
                        onOpenNotificationAccess = {
                            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        },
                        onOpenAccessibility = {
                            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        },
                        onOpenOverlaySettings = {
                            startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:$packageName"),
                                ),
                            )
                        },
                        onIgnoreBatteryOptimizations = {
                            startActivity(
                                Intent(
                                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    Uri.parse("package:$packageName"),
                                ),
                            )
                        },
                        isMicGranted = {
                            ContextCompat.checkSelfPermission(
                                this,
                                Manifest.permission.RECORD_AUDIO,
                            ) == PackageManager.PERMISSION_GRANTED
                        },
                        isNotificationAccessGranted = { hasNotificationAccess() },
                        isAccessibilityEnabled = { AaryaAccessibilityService.instance != null },
                        isOverlayGranted = { Settings.canDrawOverlays(this) },
                        isBatteryUnrestricted = { isBatteryIgnored() },
                    )
                }
            }
        }
    }

    private fun requestCorePermissions() {
        val perms = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.CALL_PHONE,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms += Manifest.permission.BLUETOOTH_CONNECT
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms += Manifest.permission.POST_NOTIFICATIONS
        }
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        } else {
            refreshTick++
        }
    }

    private fun hasNotificationAccess(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
            .orEmpty()
        return flat.contains(packageName)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (shouldAutoListen(intent)) autoListenTick++
    }

    private fun shouldAutoListen(intent: Intent?): Boolean =
        intent?.getBooleanExtra(EXTRA_START_LISTENING, false) == true ||
            intent?.action == Intent.ACTION_ASSIST

    private fun isBatteryIgnored(): Boolean {
        val pm = getSystemService(PowerManager::class.java)
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    companion object {
        const val EXTRA_START_LISTENING = "com.aarya.assistant.EXTRA_START_LISTENING"
    }
}

@Composable
private fun AaryaRootScreen(
    app: AaryaApp,
    refreshKey: Int,
    autoListenKey: Int,
    onBumpRefresh: () -> Unit,
    onRequestCorePermissions: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onIgnoreBatteryOptimizations: () -> Unit,
    isMicGranted: () -> Boolean,
    isNotificationAccessGranted: () -> Boolean,
    isAccessibilityEnabled: () -> Boolean,
    isOverlayGranted: () -> Boolean,
    isBatteryUnrestricted: () -> Boolean,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) onBumpRefresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val settings by app.settingsStore.settings.collectAsState(initial = AaryaSettings())
    val serviceRunning by AaryaAssistantService.isRunning.collectAsState()
    val serviceStatus by AaryaAssistantService.statusText.collectAsState()
    val serviceLastHeard by AaryaAssistantService.lastHeard.collectAsState()
    val scope = rememberCoroutineScope()
    val ram = remember { app.deviceRamSummary() }

    var showSettings by remember { mutableStateOf(false) }
    var isListening by remember { mutableStateOf(false) }
    var lastHeard by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf("Tap the button and speak.") }
    var commandText by remember { mutableStateOf("") }
    var apiKeyDraft by remember(settings.geminiApiKey) { mutableStateOf(settings.geminiApiKey) }

    val micOk = remember(refreshKey) { isMicGranted() }
    val notifOk = remember(refreshKey) { isNotificationAccessGranted() }
    val accessOk = remember(refreshKey) { isAccessibilityEnabled() }
    val overlayOk = remember(refreshKey) { isOverlayGranted() }
    val batteryOk = remember(refreshKey) { isBatteryUnrestricted() }

    val speechClient = remember {
        SpeechRecognizerClient(
            context = app,
            onResult = { spoken ->
                app.neckbandAudioRouter.endCommandCapture()
                lastHeard = spoken
                commandText = spoken
                scope.launch {
                    val result = app.commandExecutor.handleTextCommand(spoken)
                    statusMessage = result.spokenReply
                    app.ttsSpeaker.speakSoft(result.spokenReply)
                    AaryaAssistantService.instance?.resumeAfterUi()
                }
            },
            onErrorMessage = { err ->
                app.neckbandAudioRouter.endCommandCapture()
                statusMessage = err
                AaryaAssistantService.instance?.resumeAfterUi()
            },
            onListeningChanged = { active ->
                isListening = active
                if (!active) app.neckbandAudioRouter.endCommandCapture()
            },
        )
    }

    LaunchedEffect(autoListenKey) {
        if (autoListenKey > 0 && micOk) {
            AaryaAssistantService.instance?.pauseForUi()
            if (settings.triggerMode == TriggerMode.NECKBAND_BUTTON) {
                app.neckbandAudioRouter.beginCommandCapture()
            }
            statusMessage = "Listening (${settings.language.label})..."
            speechClient.startListening(settings.language.tag)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            speechClient.stopListening()
            app.neckbandAudioRouter.endCommandCapture()
            AaryaAssistantService.instance?.resumeAfterUi()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        // Minimal top bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text("Aarya", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    settings.language.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            TextButton(onClick = { showSettings = !showSettings }) {
                Text(if (showSettings) "Done" else "Settings")
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (!showSettings) {
            SimpleHomeScreen(
                micOk = micOk,
                notifOk = notifOk,
                isListening = isListening,
                serviceRunning = serviceRunning,
                wakeWordEnabled = settings.wakeWordEnabled,
                lastHeard = lastHeard.ifEmpty { serviceLastHeard },
                statusMessage = if (isListening || serviceRunning) {
                    if (isListening) statusMessage else serviceStatus
                } else {
                    statusMessage
                },
                onRequestMic = onRequestCorePermissions,
                onOpenNotifAccess = onOpenNotificationAccess,
                onToggleListen = {
                    if (!micOk) {
                        onRequestCorePermissions()
                        return@SimpleHomeScreen
                    }
                    if (isListening) {
                        speechClient.stopListening()
                        app.neckbandAudioRouter.endCommandCapture()
                        AaryaAssistantService.instance?.resumeAfterUi()
                    } else {
                        AaryaAssistantService.instance?.pauseForUi()
                        if (settings.triggerMode == TriggerMode.NECKBAND_BUTTON) {
                            app.neckbandAudioRouter.beginCommandCapture()
                        }
                        statusMessage = "Listening (${settings.language.label})..."
                        speechClient.startListening(settings.language.tag)
                    }
                },
                onToggleWakeWord = { enabled ->
                    scope.launch {
                        app.settingsStore.setWakeWordEnabled(enabled)
                        if (enabled && !serviceRunning) {
                            AaryaAssistantService.start(app)
                        }
                        statusMessage = if (enabled) {
                            "Hands-free \"Aarya\" wake word ON."
                        } else {
                            "Wake word OFF — use Tap to Speak or notification button."
                        }
                    }
                },
                onToggleService = {
                    if (serviceRunning) {
                        AaryaAssistantService.stop(app)
                        statusMessage = "Background mode paused."
                    } else {
                        AaryaAssistantService.start(app)
                        statusMessage = "Background mode active."
                    }
                },
                onQuickMedia = { reply ->
                    statusMessage = reply
                },
                onOpenNepTune = { app.mediaSkill.openNepTune().spokenReply },
                onPlayPause = { app.mediaSkill.togglePlayPause().spokenReply },
                onNext = { app.mediaSkill.next().spokenReply },
            )
        } else {
            SettingsScreen(
                app = app,
                settings = settings,
                ramSummary = "Android ${ram.androidRelease} • %.1f GB RAM".format(ram.totalRamGb),
                recommendedBrain = ram.recommendedBrain,
                commandText = commandText,
                onCommandTextChange = { commandText = it },
                onRunCommand = {
                    val text = commandText.trim()
                    if (text.isNotEmpty()) {
                        lastHeard = text
                        scope.launch {
                            val result = app.commandExecutor.handleTextCommand(text)
                            statusMessage = result.spokenReply
                            app.ttsSpeaker.speakSoft(result.spokenReply)
                        }
                    }
                },
                apiKeyDraft = apiKeyDraft,
                onApiKeyDraftChange = { apiKeyDraft = it },
                onStatusMessage = { statusMessage = it },
                micOk = micOk,
                notifOk = notifOk,
                accessOk = accessOk,
                overlayOk = overlayOk,
                batteryOk = batteryOk,
                onRequestCorePermissions = onRequestCorePermissions,
                onOpenNotificationAccess = onOpenNotificationAccess,
                onOpenAccessibility = onOpenAccessibility,
                onOpenOverlaySettings = onOpenOverlaySettings,
                onIgnoreBatteryOptimizations = onIgnoreBatteryOptimizations,
            )
        }
    }
}

@Composable
private fun SimpleHomeScreen(
    micOk: Boolean,
    notifOk: Boolean,
    isListening: Boolean,
    serviceRunning: Boolean,
    wakeWordEnabled: Boolean,
    lastHeard: String,
    statusMessage: String,
    onRequestMic: () -> Unit,
    onOpenNotifAccess: () -> Unit,
    onToggleListen: () -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onToggleService: () -> Unit,
    onQuickMedia: (String) -> Unit,
    onOpenNepTune: () -> String,
    onPlayPause: () -> String,
    onNext: () -> String,
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // Show setup banner ONLY when something essential is missing
        if (!micOk || !notifOk) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF2B2314)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Quick setup needed", fontWeight = FontWeight.SemiBold, color = Color(0xFFFBBF24))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!micOk) {
                            OutlinedButton(onClick = onRequestMic, modifier = Modifier.weight(1f)) {
                                Text("Allow Mic")
                            }
                        }
                        if (!notifOk) {
                            OutlinedButton(onClick = onOpenNotifAccess, modifier = Modifier.weight(1f)) {
                                Text("Allow Alerts")
                            }
                        }
                    }
                }
            }
        } else {
            Spacer(modifier = Modifier.height(4.dp))
        }

        // Giant single focal button
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Box(
                modifier = Modifier
                    .size(196.dp)
                    .clip(CircleShape)
                    .background(if (isListening) Color(0xFF10B981) else Color(0xFF1E293B))
                    .clickable(onClick = onToggleListen),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (isListening) "Listening" else "Tap to Speak",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isListening) Color(0xFF06150E) else Color.White,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (isListening) "Tap to stop" else "\"NepTune kholo\"",
                        fontSize = 13.sp,
                        color = if (isListening) Color(0xFF064E3B) else Color(0xFF94A3B8),
                    )
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (lastHeard.isNotEmpty()) {
                    Text(
                        text = "\"$lastHeard\"",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFF94A3B8),
                        textAlign = TextAlign.Center,
                    )
                }
                Text(
                    text = statusMessage,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }

        // Simple bottom controls
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { onQuickMedia(onOpenNepTune()) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("NepTune") }
                OutlinedButton(
                    onClick = { onQuickMedia(onPlayPause()) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("Play / Pause") }
                OutlinedButton(
                    onClick = { onQuickMedia(onNext()) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("Next") }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    ToggleRow("Wake word: \"Aarya\"", wakeWordEnabled, onToggleWakeWord)
                    Text(
                        "Uses phone mic (keeps neckband music in stereo). Or pull down notification and tap Speak.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF94A3B8),
                    )
                }
            }

            Button(
                onClick = onToggleService,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(if (serviceRunning) "Background Mode: ON (Tap to Pause)" else "Turn On Background Mode")
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
private fun SettingsScreen(
    app: AaryaApp,
    settings: AaryaSettings,
    ramSummary: String,
    recommendedBrain: String,
    commandText: String,
    onCommandTextChange: (String) -> Unit,
    onRunCommand: () -> Unit,
    apiKeyDraft: String,
    onApiKeyDraftChange: (String) -> Unit,
    onStatusMessage: (String) -> Unit,
    micOk: Boolean,
    notifOk: Boolean,
    accessOk: Boolean,
    overlayOk: Boolean,
    batteryOk: Boolean,
    onRequestCorePermissions: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onIgnoreBatteryOptimizations: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val languages = remember { AppLanguage.entries.chunked(2) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Wake Word (\"Aarya\")", fontWeight = FontWeight.SemiBold)
                ToggleRow("Listen for \"Aarya\" in background", settings.wakeWordEnabled) { enabled ->
                    scope.launch {
                        app.settingsStore.setWakeWordEnabled(enabled)
                        if (enabled) AaryaAssistantService.start(app)
                        onStatusMessage(
                            if (enabled) "Wake word \"Aarya\" enabled." else "Wake word disabled.",
                        )
                    }
                }
                Text(
                    "Note: On some Samsung/Android phones, continuous Android SpeechRecognizer restarts may play a soft chime. Turn off anytime and use the notification Speak button.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF94A3B8),
                )
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Language (Voice & Speech)", fontWeight = FontWeight.SemiBold)
                languages.forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        row.forEach { lang ->
                            FilterChip(
                                selected = settings.language == lang,
                                onClick = {
                                    scope.launch {
                                        app.settingsStore.setLanguage(lang)
                                        onStatusMessage("Language set to ${lang.label}.")
                                    }
                                },
                                label = { Text(lang.label, maxLines = 1) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Notifications & Voice", fontWeight = FontWeight.SemiBold)
                ToggleRow("Read alerts softly", settings.notificationReadoutEnabled) {
                    scope.launch { app.settingsStore.setReadoutEnabled(it) }
                }
                ToggleRow("Hide OTP & banking text", settings.skipOtpAlerts) {
                    scope.launch { app.settingsStore.setSkipOtpAlerts(it) }
                }
                Text("Soft voice volume: ${(settings.ttsVolume * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = settings.ttsVolume,
                    onValueChange = { vol -> scope.launch { app.settingsStore.setTtsVolume(vol) } },
                    valueRange = 0.15f..1.0f,
                )
                OutlinedButton(
                    onClick = {
                        app.ttsSpeaker.speakSoft("Aarya ready. Notifications will be read softly.")
                        onStatusMessage("Played voice test.")
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Test Soft Voice") }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Test by Typing", fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = commandText,
                    onValueChange = onCommandTextChange,
                    label = { Text("neptune kholo, battery, torch on...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(onClick = onRunCommand, modifier = Modifier.fillMaxWidth()) {
                    Text("Run Command")
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Neckband Trigger Mode", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.triggerMode == TriggerMode.PHONE_MIC_WAKE_WORD,
                        onClick = { scope.launch { app.settingsStore.setTriggerMode(TriggerMode.PHONE_MIC_WAKE_WORD) } },
                        label = { Text("Phone Mic") },
                    )
                    FilterChip(
                        selected = settings.triggerMode == TriggerMode.NECKBAND_BUTTON,
                        onClick = { scope.launch { app.settingsStore.setTriggerMode(TriggerMode.NECKBAND_BUTTON) } },
                        label = { Text("Button") },
                    )
                    FilterChip(
                        selected = settings.triggerMode == TriggerMode.ASSISTANT_ROLE,
                        onClick = { scope.launch { app.settingsStore.setTriggerMode(TriggerMode.ASSISTANT_ROLE) } },
                        label = { Text("Assist") },
                    )
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Brain Mode", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.llmMode == LlmMode.FAST_RULES_ONLY,
                        onClick = { scope.launch { app.settingsStore.setLlmMode(LlmMode.FAST_RULES_ONLY) } },
                        label = { Text("Fast") },
                    )
                    FilterChip(
                        selected = settings.llmMode == LlmMode.CLOUD_GEMINI,
                        onClick = { scope.launch { app.settingsStore.setLlmMode(LlmMode.CLOUD_GEMINI) } },
                        label = { Text("Gemini") },
                    )
                    FilterChip(
                        selected = settings.llmMode == LlmMode.LOCAL_LLM_LAZY,
                        onClick = {
                            scope.launch { app.settingsStore.setLlmMode(LlmMode.LOCAL_LLM_LAZY) }
                            onStatusMessage("Local LLM is planned for the next phase.")
                        },
                        label = { Text("Local") },
                    )
                }
                if (settings.llmMode == LlmMode.CLOUD_GEMINI) {
                    OutlinedTextField(
                        value = apiKeyDraft,
                        onValueChange = onApiKeyDraftChange,
                        label = { Text("Gemini API key (stays on phone)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                app.settingsStore.setGeminiApiKey(apiKeyDraft)
                                onStatusMessage("Saved Gemini API key on device.")
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Save Key") }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Permissions", fontWeight = FontWeight.SemiBold)
                PermissionRow("Mic / Contacts / Calls / BT", micOk, onRequestCorePermissions)
                PermissionRow("Notification & Media Access", notifOk, onOpenNotificationAccess)
                PermissionRow("Accessibility Screen Agent", accessOk, onOpenAccessibility)
                PermissionRow("Floating Overlay (Optional)", overlayOk, onOpenOverlaySettings)
                PermissionRow("Battery Unrestricted", batteryOk, onIgnoreBatteryOptimizations)
            }
        }

        Text(
            text = "$ramSummary • $recommendedBrain",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFF94A3B8),
            modifier = Modifier.padding(bottom = 20.dp),
        )
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun PermissionRow(label: String, granted: Boolean, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label)
            Text(
                if (granted) "ON" else "SETUP",
                color = if (granted) Color(0xFF34D399) else Color(0xFFFBBF24),
            )
        }
    }
}
