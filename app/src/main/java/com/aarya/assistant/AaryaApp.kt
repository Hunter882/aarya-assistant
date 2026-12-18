package com.aarya.assistant

import android.app.Application
import com.aarya.assistant.audio.AudioDuckController
import com.aarya.assistant.audio.NeckbandAudioRouter
import com.aarya.assistant.audio.TtsSpeaker
import com.aarya.assistant.brain.CommandExecutor
import com.aarya.assistant.brain.FastCommandRouter
import com.aarya.assistant.brain.GeminiRestBrain
import com.aarya.assistant.brain.RiskTierGate
import com.aarya.assistant.data.SettingsStore
import com.aarya.assistant.skills.CallsContactsSkill
import com.aarya.assistant.skills.MediaSkill
import com.aarya.assistant.skills.ScreenAgentSkill
import com.aarya.assistant.skills.SystemSkill
import com.aarya.assistant.util.DeviceRamInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Shared lightweight singleton container.
 * Kept intentionally lean for 4 GB minimum RAM devices (Android 9 / API 28+).
 */
class AaryaApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var cachedGeminiKey: String = ""

    lateinit var settingsStore: SettingsStore
        private set

    lateinit var audioDuckController: AudioDuckController
        private set

    lateinit var neckbandAudioRouter: NeckbandAudioRouter
        private set

    lateinit var ttsSpeaker: TtsSpeaker
        private set

    lateinit var mediaSkill: MediaSkill
        private set

    lateinit var systemSkill: SystemSkill
        private set

    lateinit var callsSkill: CallsContactsSkill
        private set

    lateinit var screenAgentSkill: ScreenAgentSkill
        private set

    lateinit var commandRouter: FastCommandRouter
        private set

    lateinit var riskTierGate: RiskTierGate
        private set

    lateinit var geminiBrain: GeminiRestBrain
        private set

    lateinit var commandExecutor: CommandExecutor
        private set

    override fun onCreate() {
        super.onCreate()
        settingsStore = SettingsStore(this)
        audioDuckController = AudioDuckController(this)
        neckbandAudioRouter = NeckbandAudioRouter(this)
        ttsSpeaker = TtsSpeaker(this, audioDuckController, settingsStore)
        mediaSkill = MediaSkill(this)
        systemSkill = SystemSkill(this)
        callsSkill = CallsContactsSkill(this)
        screenAgentSkill = ScreenAgentSkill()
        commandRouter = FastCommandRouter()
        riskTierGate = RiskTierGate()
        geminiBrain = GeminiRestBrain(apiKeyProvider = { cachedGeminiKey })
        commandExecutor = CommandExecutor(
            context = this,
            settingsStore = settingsStore,
            fastRouter = commandRouter,
            riskGate = riskTierGate,
            mediaSkill = mediaSkill,
            systemSkill = systemSkill,
            callsSkill = callsSkill,
            screenAgentSkill = screenAgentSkill,
            geminiBrain = geminiBrain,
        )

        appScope.launch {
            settingsStore.settings.collectLatest { prefs ->
                cachedGeminiKey = prefs.geminiApiKey
            }
        }
    }

    fun deviceRamSummary(): DeviceRamInfo.Summary = DeviceRamInfo.inspect(this)
}
