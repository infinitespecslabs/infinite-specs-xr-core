/*
 * MainActivity.kt
 * infinite-specs-xr-core — App entry point
 *
 * Android XR host activity. Initialises the Jetpack Compose content and
 * connects the perception pipeline to the spatial HUD panel.
 *
 * Jetpack XR SDK 1.0 (Compose for XR 1.0 beta)
 * See: https://developer.android.com/xr
 */

package com.infinitespecs.xr

import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.xr.arcore.ArDevice
import androidx.xr.arcore.hitTest
import androidx.xr.compose.platform.LocalSession
import androidx.xr.compose.spatial.Subspace
import androidx.xr.compose.subspace.SpatialPanel
import androidx.xr.compose.subspace.layout.SubspaceModifier
import androidx.xr.compose.subspace.layout.height
import androidx.xr.compose.subspace.layout.movable
import androidx.xr.compose.subspace.layout.resizable
import androidx.xr.compose.subspace.layout.width
import androidx.xr.compose.unit.DpVolumeSize
import androidx.xr.runtime.DeviceTrackingMode
import androidx.xr.runtime.PlaneTrackingMode
import androidx.xr.runtime.Session
import androidx.xr.runtime.math.Ray
import com.infinitespecs.xr.audio.AgentCueLogic
import com.infinitespecs.xr.audio.AudioCuePlayer
import com.infinitespecs.xr.bridge.McpSpecificationBridge
import com.infinitespecs.xr.perception.LocalAndroidSpeechEngine
import com.infinitespecs.xr.perception.SpatialIntentParser
import com.infinitespecs.xr.perception.SpeechTranscriptionEngine
import com.infinitespecs.xr.ui.InfiniteSpecsTerminalHudPanel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Root activity for the Infinite Specs XR application.
 *
 * Simulates a closed-loop system where physical observer telemetry (voice & gaze)
 * resolves to an architectural intent, gets published over MCP, and streams back
 * to update the display panel states.
 */
class MainActivity : ComponentActivity() {

    // ── Pipeline components ──────────────────────────────────────────────────

    private val parser = SpatialIntentParser()
    private val bridge = McpSpecificationBridge()
    private lateinit var speechEngine: SpeechTranscriptionEngine

    // ── UI state ─────────────────────────────────────────────────────────────

    /** Shared by every presenter; see [TerminalUiStateHolder]. */
    private val ui = TerminalUiStateHolder()

    private var cuePlayer: AudioCuePlayer? = null
    private val cueGate = AgentCueLogic.Gate()
    private var pendingSendJob: Job? = null

    private var session: Session? = null

    private val planePermission = "android.permission.SCENE_UNDERSTANDING"
    private val planeCoarsePermission = "android.permission.SCENE_UNDERSTANDING_COARSE"
    private val cameraPermission = "android.permission.CAMERA"
    private val eyePermission = "android.permission.EYE_TRACKING_FINE"
    private val handPermission = "android.permission.HAND_TRACKING"
    private val audioPermission = "android.permission.RECORD_AUDIO"

    /** Only the gaze pipeline needs these, so they are requested when it first runs, not at launch. */
    private val sensorPermissions = arrayOf(
        planePermission,
        planeCoarsePermission,
        cameraPermission,
        eyePermission,
        handPermission,
    )
    private var sensorPermissionsRequested = false

    private fun hasPermission(permission: String): Boolean = ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun hasPlanePermission(): Boolean = hasPermission(planePermission) || hasPermission(planeCoarsePermission)

    private val micPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                ui.appendLog("Permission granted: Audio recording active")
                startVoiceDictation()
            } else {
                ui.showNotice("Microphone is off. Type your prompt instead.")
            }
        }

    private val sensorPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
            val planeGranted = permissions[planePermission] ?: permissions[planeCoarsePermission] ?: false
            val cameraGranted = permissions[cameraPermission] ?: false
            val eyeGranted = permissions[eyePermission] ?: false
            val handGranted = permissions[handPermission] ?: false

            if (planeGranted) {
                ui.appendLog("Permission granted: Plane tracking active")
            }
            if (cameraGranted) {
                ui.appendLog("Permission granted: Camera tracking active")
            }
            if (eyeGranted) {
                ui.appendLog("Permission granted: Eye tracking active")
            }
            if (handGranted) {
                ui.appendLog("Permission granted: Hand tracking active")
            }

            configureSession(enablePlanes = planeGranted)
            // Run with whatever was granted; the pipeline degrades to a floating context.
            triggerPerceptionPipeline()
        }

    private fun configureSession(enablePlanes: Boolean = true) {
        val s = session ?: return

        val newConfig = s.config.copy(
            deviceTracking = DeviceTrackingMode.SPATIAL,
            planeTracking = if (enablePlanes) {
                PlaneTrackingMode.HORIZONTAL_AND_VERTICAL
            } else {
                PlaneTrackingMode.DISABLED
            },
        )

        lifecycleScope.launch {
            try {
                s.configure(newConfig)
            } catch (e: SecurityException) {
                Log.e("MainActivity", "Security Exception during session configuration", e)
                ui.appendLog("Security Error: Missing permissions")
                // Fallback to basic tracking if planes fail
                if (enablePlanes) configureSession(enablePlanes = false)
            } catch (e: Exception) {
                Log.e("MainActivity", "Error configuring session", e)
                ui.appendLog("Error configuring session: ${e.message}")
            }
        }
    }

    /**
     * Triggers the mock perception pipeline.
     * Maps physical telemetry to architectural intent and streams it over MCP.
     */
    private fun triggerPerceptionPipeline() {
        Log.d("MainActivity", "triggerPerceptionPipeline called")
        if (!sensorPermissionsRequested && sensorPermissions.any { !hasPermission(it) }) {
            sensorPermissionsRequested = true
            ui.showNotice(SENSOR_RATIONALE)
            ui.appendLog(SENSOR_RATIONALE)
            sensorPermissionLauncher.launch(sensorPermissions)
            return
        }
        val currentSession = session ?: run {
            Log.e("MainActivity", "Session is null")
            return
        }

        // Ensure tracking is active before proceeding
        val arDevice = try {
            ArDevice.getInstance(currentSession)
        } catch (_: IllegalStateException) {
            Log.w("MainActivity", "Tracking not active")
            ui.appendLog("Error: Tracking not active")
            return
        }

        val headPose = arDevice.state.value.devicePose
        val gazeRay = Ray(headPose.translation, headPose.forward)

        // Perform a spatial hit-test against the environment if plane tracking is active
        val planeTrackingActive = currentSession.config.planeTracking != PlaneTrackingMode.DISABLED
        val primaryHit = if (planeTrackingActive) {
            try {
                hitTest(currentSession, gazeRay).firstOrNull()
            } catch (e: Exception) {
                Log.w("MainActivity", "Hit-test failed", e)
                null
            }
        } else {
            Log.d("MainActivity", "Plane tracking is disabled; skipping hitTest")
            null
        }

        val physicalAnchorId = primaryHit?.let { "anchor_${it.trackable.hashCode()}" } ?: "floating_context"

        if (primaryHit != null) {
            ui.appendLog("Hit detected: ${primaryHit.distance.format(2)}m")
        } else if (!planeTrackingActive) {
            ui.appendLog("Planes disabled: using floating context")
        }

        lifecycleScope.launch {
            ui.setAgentState("THINKING")
            ui.clearPendingInput()
            delay(1500.milliseconds) // Simulate some telemetry processing latency

            val intent = parser.parseTokensToSchemaConstraint(
                voiceTranscript = "Declare an asynchronous consumer tracking the stage rig left",
                gazeRay = gazeRay,
            ).copy(physicalAnchorId = physicalAnchorId)

            bridge.streamIntentToAutonomousAgentWorktree(intent)
        }
    }

    private fun submitAgentInput(selectedOption: String) {
        ui.appendLog("Submitting choice: $selectedOption")
        when (
            val action = TerminalInteractionLogic.resolveAgentInputAction(
                selectedOption = selectedOption,
                hasPendingPermissionRequest = bridge.lastPermissionRequest != null,
                hasPendingQuestionRequest = bridge.lastQuestionRequest != null,
            )
        ) {
            is TerminalInteractionLogic.AgentInputAction.SubmitPermission ->
                bridge.submitPermissionResponse(action.decision)

            is TerminalInteractionLogic.AgentInputAction.SubmitQuestion ->
                bridge.submitQuestionResponse(action.answer)

            TerminalInteractionLogic.AgentInputAction.None -> Unit
        }
    }

    /** Entry point for the dictate/speak control: asks for the microphone the first time it is needed. */
    private fun onDictationRequested() {
        if (!hasPermission(audioPermission)) {
            ui.showNotice(MIC_RATIONALE)
            ui.appendLog(MIC_RATIONALE)
            micPermissionLauncher.launch(audioPermission)
            return
        }
        startVoiceDictation()
    }

    private fun startVoiceDictation() {
        cancelPendingSend()
        ui.setListening(true)
        speechEngine.startListening(
            onResult = { text ->
                ui.setListening(false)
                if (text.isNotEmpty()) {
                    ui.appendLog("Dictated: \"$text\"")
                    handleTranscript(text)
                }
            },
            onError = { err ->
                ui.setListening(false)
                ui.appendLog("STT: $err")

                // Inject fallback simulated text on emulator if STT is not supported/configured.
                // It only fills the field: canned text is never sent to the agent on its own.
                val fallbackText = TerminalInteractionLogic.resolveSttFallbackText(err)
                if (fallbackText != null) {
                    ui.setPromptInput(fallbackText)
                    ui.appendLog("Emulator STT: \"$fallbackText\"")
                }
            },
        )
    }

    private fun stopVoiceDictation() {
        speechEngine.stopListening()
        ui.setListening(false)
    }

    /** Voice completes the action: it answers a pending choice, stops the agent, or sends a prompt. */
    private fun handleTranscript(text: String) {
        when (
            val action = TerminalInteractionLogic.resolveVoiceAction(
                transcript = text,
                agentState = ui.agentState.value,
                options = ui.inputOptions.value,
            )
        ) {
            is TerminalInteractionLogic.VoiceAction.SelectOption -> submitAgentInput(action.option)

            TerminalInteractionLogic.VoiceAction.Interrupt -> bridge.submitInterrupt()

            is TerminalInteractionLogic.VoiceAction.SubmitPrompt -> {
                ui.setPromptInput(action.text)
                schedulePromptSend()
            }

            TerminalInteractionLogic.VoiceAction.Unmatched ->
                ui.showNotice("Didn't match a choice. Say: ${ui.inputOptions.value.joinToString(" / ")}")

            TerminalInteractionLogic.VoiceAction.None -> Unit
        }
    }

    /** Sends the dictated prompt after a short window in which it can be cancelled or edited. */
    private fun schedulePromptSend() {
        pendingSendJob?.cancel()
        pendingSendJob = lifecycleScope.launch {
            for (remaining in SEND_CANCEL_WINDOW_SECONDS downTo 1) {
                ui.setPendingSendSeconds(remaining)
                delay(1.seconds)
            }
            ui.setPendingSendSeconds(null)
            submitPromptNow(ui.promptInput.value)
        }
    }

    private fun cancelPendingSend() {
        pendingSendJob?.cancel()
        pendingSendJob = null
        ui.setPendingSendSeconds(null)
    }

    private fun submitPromptNow(text: String) {
        cancelPendingSend()
        if (text.isBlank()) return
        bridge.submitPrompt(text)
        ui.setPromptInput("")
    }

    private fun Float.format(digits: Int) = "%.${digits}f".format(this)

    override fun onDestroy() {
        super.onDestroy()
        cuePlayer?.release()
        bridge.stop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installAppCheckProvider()
        enableEdgeToEdge()

        speechEngine = LocalAndroidSpeechEngine(this)
        cuePlayer = AudioCuePlayer()

        // Start the MCP daemon server
        bridge.start()
        ui.setAgentState("IDLE")

        // Listen for inbound state stream from external agents
        bridge.inboundStateStream
            .onEach { payload ->
                ui.applyAgentPayload(payload)
                val cue = AgentCueLogic.cueFor(payload.state, payload.options)
                if (cue != null && cueGate.tryAcquire(SystemClock.elapsedRealtime())) {
                    cuePlayer?.play(cue)
                }
            }
            .launchIn(lifecycleScope)

        // Listen for inbound logs from external agents
        bridge.inboundLogStream
            .onEach { log -> ui.appendLog(log) }
            .launchIn(lifecycleScope)

        // The conversation itself: streamed text accumulates into whole messages.
        bridge.inboundTranscriptStream
            .onEach { event ->
                when (event) {
                    is McpSpecificationBridge.TranscriptEvent.AgentText -> ui.appendAgentText(event.delta)
                    McpSpecificationBridge.TranscriptEvent.AgentTextEnd -> ui.endAgentText()
                    is McpSpecificationBridge.TranscriptEvent.UserPrompt -> ui.appendUserPrompt(event.text)
                    is McpSpecificationBridge.TranscriptEvent.Result -> ui.appendResult(event.success, event.text)
                }
            }
            .launchIn(lifecycleScope)

        // Connecting replays the session's history; keep that replay silent.
        bridge.connectionState
            .onEach { state ->
                if (state == "CONNECTED") cueGate.onConnected(SystemClock.elapsedRealtime())
            }
            .launchIn(lifecycleScope)

        // Notices are transient: each one recedes on its own.
        lifecycleScope.launch {
            ui.notice.collectLatest { notice ->
                if (notice != null) {
                    delay(NOTICE_VISIBLE_SECONDS.seconds)
                    ui.clearNotice(notice)
                }
            }
        }

        setContent {
            session = LocalSession.current
            LaunchedEffect(session) {
                if (session != null) {
                    // No permission prompts at launch: the terminal works without sensors,
                    // and each permission is requested when its feature is first used.
                    configureSession(enablePlanes = hasPlanePermission())
                }
            }

            MaterialTheme {
                Subspace {
                    val agentState by ui.agentState.collectAsState()
                    val prompt by ui.inputPrompt.collectAsState()
                    val options by ui.inputOptions.collectAsState()
                    val detail by ui.inputDetail.collectAsState()
                    val isListening by ui.isListening.collectAsState()
                    val promptInput by ui.promptInput.collectAsState()
                    val viewMode by ui.viewMode.collectAsState()
                    val transcript by ui.transcript.collectAsState()
                    val activity by ui.activity.collectAsState()
                    val notice by ui.notice.collectAsState()
                    val pendingSendSeconds by ui.pendingSendSeconds.collectAsState()
                    val connectionState by bridge.connectionState.collectAsState()
                    val sessions by bridge.sessionsFlow.collectAsState()
                    val sessionsFetched by bridge.sessionsFetched.collectAsState()

                    // The glance HUD is a strip that grows only while a choice is pending.
                    val glance = viewMode == TerminalUiStateHolder.VIEW_MODE_HUD &&
                        connectionState == "CONNECTED" &&
                        bridge.currentSessionId != null
                    val panelWidth = if (glance) GlancePresentation.PANEL_WIDTH_DP else FULL_PANEL_WIDTH_DP
                    val panelHeight = if (glance) {
                        GlancePresentation.panelHeightDp(
                            GlancePresentation.content(
                                agentState = agentState,
                                prompt = prompt,
                                detail = detail,
                                options = options,
                                activity = activity,
                                isListening = isListening,
                                notice = notice,
                                pendingSendSeconds = pendingSendSeconds,
                                promptInput = promptInput,
                            ),
                        )
                    } else {
                        FULL_PANEL_HEIGHT_DP
                    }

                    val panelModifier = SubspaceModifier
                        .width(panelWidth.dp)
                        .height(panelHeight.dp)
                        .let { modifier ->
                            if (viewMode == TerminalUiStateHolder.VIEW_MODE_SPACE) {
                                // The default is a starting point: the user can drag the panel larger.
                                modifier
                                    .resizable(minimumSize = DpVolumeSize(MIN_PANEL_WIDTH_DP.dp, MIN_PANEL_HEIGHT_DP.dp, 0.dp))
                                    .movable()
                            } else {
                                modifier
                            }
                        }

                    SpatialPanel(
                        modifier = panelModifier,
                    ) {
                        InfiniteSpecsTerminalHudPanel(
                            agentState = agentState,
                            prompt = prompt,
                            detail = detail,
                            options = options,
                            transcript = transcript,
                            connectionState = connectionState,
                            sessions = sessions,
                            sessionsFetched = sessionsFetched,
                            activeSessionId = bridge.currentSessionId,
                            isListening = isListening,
                            viewMode = viewMode,
                            promptInput = promptInput,
                            activity = activity,
                            notice = notice,
                            pendingSendSeconds = pendingSendSeconds,
                            onPromptInputChange = { text ->
                                // Editing a dictated prompt takes it back from the auto-send.
                                cancelPendingSend()
                                ui.setPromptInput(text)
                            },
                            onViewModeToggle = { ui.toggleViewMode() },
                            onStartDictation = { onDictationRequested() },
                            onStopDictation = { stopVoiceDictation() },
                            onConnect = { host, token ->
                                bridge.activeHost = host
                                bridge.activeToken = token
                                bridge.refreshSessions()
                            },
                            onSelectSession = { sessionId ->
                                bridge.connectToSession(sessionId)
                            },
                            onDisconnect = {
                                cancelPendingSend()
                                bridge.disconnect()
                                ui.setAgentState("IDLE")
                            },
                            onInterrupt = {
                                bridge.submitInterrupt()
                            },
                            onSubmitPrompt = { text -> submitPromptNow(text) },
                            onCancelPendingSend = { cancelPendingSend() },
                            onOptionSelected = { option -> submitAgentInput(option) },
                            onTrigger = { triggerPerceptionPipeline() },
                        )
                    }
                }
            }
        }
    }

    private companion object {
        const val FULL_PANEL_WIDTH_DP = 960
        const val FULL_PANEL_HEIGHT_DP = 680
        const val MIN_PANEL_WIDTH_DP = 520
        const val MIN_PANEL_HEIGHT_DP = 380

        /** How long a dictated prompt waits, cancellable, before it is sent. */
        const val SEND_CANCEL_WINDOW_SECONDS = 3
        const val NOTICE_VISIBLE_SECONDS = 6

        const val MIC_RATIONALE =
            "Microphone: used only while you dictate. The transcript goes to your paired workstation."
        const val SENSOR_RATIONALE =
            "Gaze, hand, camera and scene data anchor a spoken request. The transcript and gaze ray go to Gemini."
    }
}
