package com.aarya.assistant

import android.app.Application
import com.aarya.assistant.audio.AudioDuckController
import com.aarya.assistant.audio.TtsSpeaker
import com.aarya.assistant.brain.FastCommandRouter
import com.aarya.assistant.brain.RiskTierGate
import com.aarya.assistant.data.SettingsStore
import com.aarya.assistant.skills.MediaSkill
import com.aarya.assistant.skills.SystemSkill
import com.aarya.assistant.util.DeviceRamInfo

/**
 * Shared lightweight singleton container.
 * Kept intentionally lean for 4 GB minimum RAM devices (Android 9 / API 28+).
 */
class AaryaApp : Application() {

    lateinit var settingsStore: SettingsStore
        private set

    lateinit var audioDuckController: AudioDuckController
        private set

    lateinit var ttsSpeaker: TtsSpeaker
        private set

    lateinit var mediaSkill: MediaSkill
        private set

    lateinit var systemSkill: SystemSkill
        private set

    lateinit var commandRouter: FastCommandRouter
        private set

    lateinit var riskTierGate: RiskTierGate
        private set

    override fun onCreate() {
        super.onCreate()
        settingsStore = SettingsStore(this)
        audioDuckController = AudioDuckController(this)
        ttsSpeaker = TtsSpeaker(this, audioDuckController, settingsStore)
        mediaSkill = MediaSkill(this)
        systemSkill = SystemSkill(this)
        commandRouter = FastCommandRouter()
        riskTierGate = RiskTierGate()
    }

    fun deviceRamSummary(): DeviceRamInfo.Summary = DeviceRamInfo.inspect(this)
}
