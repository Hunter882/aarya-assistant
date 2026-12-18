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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.aarya.assistant.AaryaApp
import com.aarya.assistant.data.AaryaSettings
import com.aarya.assistant.data.LlmMode
import com.aarya.assistant.data.TriggerMode
import com.aarya.assistant.service.AaryaAccessibilityService
import com.aarya.assistant.service.AaryaAssistantService
import com.aarya.assistant.voice.SpeechRecognizerClient
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        // UI refreshes on recomposition / resume.
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as AaryaApp

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF34D399),
                    background = Color(0xFF0F1115),
                    surface = Color(0xFF171A21),
                ),
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AaryaDashboard(
                        app = app,
                        onRequestRuntimePermissions = { requestCorePermissions() },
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
        }
    }

    private fun hasNotificationAccess(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
            .orEmpty()
        return flat.contains(packageName)
    }

    private fun isBatteryIgnored(): Boolean {
        val pm = getSystemService(PowerManager::class.java)
        return pm.isIgnoringBatteryOptimizations(packageName)
    }
}

@Composable
private fun AaryaDashboard(
    app: AaryaApp,
    onRequestRuntimePermissions: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onIgnoreBatteryOptimizations: () -> Unit,
    isNotificationAccessGranted: () -> Boolean,
    isAccessibilityEnabled: () -> Boolean,
    isOverlayGranted: () -> Boolean,
    isBatteryUnrestricted: () -> Boolean,
) {
    val settings by app.settingsStore.settings.collectAsState(initial = AaryaSettings())
    val scope = rememberCoroutineScope()
    val ram = remember { app.deviceRamSummary() }

    var statusMessage by remember { mutableStateOf("Ready to test") }
    var commandText by remember { mutableStateOf("") }
    var apiKeyDraft by remember(settings.geminiApiKey) { mutableStateOf(settings.geminiApiKey) }
    var isListening by remember { mutableStateOf(false) }

    val speechClient = remember {
        SpeechRecognizerClient(
            context = app,
            onResult = { spoken ->
                app.neckbandAudioRouter.endCommandCapture()
                commandText = spoken
                statusMessage = "Heard: \"$spoken\""
                scope.launch {
                    val result = app.commandExecutor.handleTextCommand(spoken)
                    statusMessage = result.spokenReply
                    app.ttsSpeaker.speakSoft(result.spokenReply)
                }
            },
            onErrorMessage = { err ->
                app.neckbandAudioRouter.endCommandCapture()
                statusMessage = err
            },
            onListeningChanged = { active ->
                isListening = active
                if (!active) app.neckbandAudioRouter.endCommandCapture()
            },
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            speechClient.stopListening()
            app.neckbandAudioRouter.endCommandCapture()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Aarya",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = "Standalone phone-wide assistant • Android 9+ • 4 GB min RAM",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFF9CA3AF),
        )

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Talk to Aarya", fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = commandText,
                    onValueChange = { commandText = it },
                    label = { Text("Try: neptune kholo, next, torch on, battery") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            if (isListening) {
                                speechClient.stopListening()
                                app.neckbandAudioRouter.endCommandCapture()
                            } else {
                                if (settings.triggerMode == TriggerMode.NECKBAND_BUTTON) {
                                    app.neckbandAudioRouter.beginCommandCapture()
                                }
                                speechClient.startListening("en-IN")
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(if (isListening) "Listening..." else "Speak") }
                    OutlinedButton(
                        onClick = {
                            val text = commandText.trim()
                            if (text.isNotEmpty()) {
                                scope.launch {
                                    val result = app.commandExecutor.handleTextCommand(text)
                                    statusMessage = result.spokenReply
                                    app.ttsSpeaker.speakSoft(result.spokenReply)
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("Run") }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Device Profile", fontWeight = FontWeight.SemiBold)
                Text(
                    "Android ${ram.androidRelease} (API ${ram.apiLevel}) • " +
                        "%.1f GB RAM (%.1f GB free)".format(ram.totalRamGb, ram.availableRamGb),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "Recommended brain: ${ram.recommendedBrain}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Brain Mode", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TriggerChip("Fast Only", settings.llmMode == LlmMode.FAST_RULES_ONLY) {
                        scope.launch { app.settingsStore.setLlmMode(LlmMode.FAST_RULES_ONLY) }
                    }
                    TriggerChip("Gemini Cloud", settings.llmMode == LlmMode.CLOUD_GEMINI) {
                        scope.launch { app.settingsStore.setLlmMode(LlmMode.CLOUD_GEMINI) }
                    }
                    TriggerChip("Local 0.5B", settings.llmMode == LlmMode.LOCAL_LLM_LAZY) {
                        scope.launch { app.settingsStore.setLlmMode(LlmMode.LOCAL_LLM_LAZY) }
                        statusMessage = "Local llama.cpp backend is planned for the next phase."
                    }
                }
                if (settings.llmMode == LlmMode.CLOUD_GEMINI) {
                    OutlinedTextField(
                        value = apiKeyDraft,
                        onValueChange = { apiKeyDraft = it },
                        label = { Text("Gemini API key (stored locally on phone)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                app.settingsStore.setGeminiApiKey(apiKeyDraft)
                                statusMessage = "Saved Gemini API key on device."
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Save Key On Device") }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Trigger Mode (Neckband Audio)", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TriggerChip("Phone Mic", settings.triggerMode == TriggerMode.PHONE_MIC_WAKE_WORD) {
                        scope.launch { app.settingsStore.setTriggerMode(TriggerMode.PHONE_MIC_WAKE_WORD) }
                    }
                    TriggerChip("Button", settings.triggerMode == TriggerMode.NECKBAND_BUTTON) {
                        scope.launch { app.settingsStore.setTriggerMode(TriggerMode.NECKBAND_BUTTON) }
                    }
                    TriggerChip("Assist", settings.triggerMode == TriggerMode.ASSISTANT_ROLE) {
                        scope.launch { app.settingsStore.setTriggerMode(TriggerMode.ASSISTANT_ROLE) }
                    }
                }
                Text(
                    "Phone Mic and Button modes keep your neckband in crisp A2DP stereo music.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF9CA3AF),
                )
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Notification Readout & Privacy", fontWeight = FontWeight.SemiBold)
                ToggleRow("Read alerts softly", settings.notificationReadoutEnabled) {
                    scope.launch { app.settingsStore.setReadoutEnabled(it) }
                }
                ToggleRow("Hide OTP & banking text", settings.skipOtpAlerts) {
                    scope.launch { app.settingsStore.setSkipOtpAlerts(it) }
                }
                Text("Soft TTS volume: ${(settings.ttsVolume * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = settings.ttsVolume,
                    onValueChange = { vol -> scope.launch { app.settingsStore.setTtsVolume(vol) } },
                    valueRange = 0.15f..1.0f,
                )
                Button(
                    onClick = {
                        app.ttsSpeaker.speakSoft("Aarya ready. Music volume will duck gently during notifications.")
                        statusMessage = "Played soft TTS readout test."
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Test Soft Readout")
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("NepTune & Media Quick Test", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { statusMessage = app.mediaSkill.openNepTune().spokenReply },
                        modifier = Modifier.weight(1f),
                    ) { Text("Open") }
                    OutlinedButton(
                        onClick = { statusMessage = app.mediaSkill.togglePlayPause().spokenReply },
                        modifier = Modifier.weight(1f),
                    ) { Text("Play/Pause") }
                    OutlinedButton(
                        onClick = { statusMessage = app.mediaSkill.next().spokenReply },
                        modifier = Modifier.weight(1f),
                    ) { Text("Next") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            AaryaAssistantService.start(app)
                            statusMessage = "Background service started."
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("Start Service") }
                    OutlinedButton(
                        onClick = {
                            AaryaAssistantService.stop(app)
                            statusMessage = "Background service stopped."
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("Stop") }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Permissions Checklist", fontWeight = FontWeight.SemiBold)
                PermissionButton("Grant Mic / Contacts / Calls / BT", false, onRequestRuntimePermissions)
                PermissionButton("Notification & Media Access", isNotificationAccessGranted(), onOpenNotificationAccess)
                PermissionButton("Accessibility Screen Agent", isAccessibilityEnabled(), onOpenAccessibility)
                PermissionButton("Floating Overlay (Optional)", isOverlayGranted(), onOpenOverlaySettings)
                PermissionButton("Disable Battery Optimization", isBatteryUnrestricted(), onIgnoreBatteryOptimizations)
            }
        }

        Text(
            text = "Status: $statusMessage",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFF9CA3AF),
        )
        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun TriggerChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(label) })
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
private fun PermissionButton(label: String, granted: Boolean, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label)
            Text(
                if (granted) "ON" else "SETUP",
                color = if (granted) Color(0xFF34D399) else Color(0xFFFBBF24),
            )
        }
    }
}
