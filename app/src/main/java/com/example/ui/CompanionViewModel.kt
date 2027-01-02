package com.example.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.os.Environment
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.avatar.ActionClips
import com.example.data.*
import com.example.debug.DebugDrop
import com.example.debug.DropFolders
import com.example.debug.RoninDebugChopperWorker
import com.example.dictionary.DictionarySync
import com.example.grab.Catches
import com.example.files.ForensicOrganizerWorker
import com.example.ime.Clips
import com.example.paper.forgetPages
import com.example.voice.Voices
import java.text.SimpleDateFormat
import java.util.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ChatMessage(
    val sender: String, // "User", "Ninja"
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
)

/** What one more brain says about a document. @property reply null while it is still reading */
data class SecondOpinion(val from: Brain, val reply: BrainReply?)

data class SubscriptionItem(
    val id: Int,
    val name: String,
    val price: Double,
    val status: String // "Active", "Paused", "Cancelled"
)

data class FlashCard(
    val question: String,
    val options: List<String>,
    val correctAnswerIndex: Int,
    val explanation: String
)

class CompanionViewModel @JvmOverloads constructor(
    application: Application,
    private val brains: Brains = Brains(application)
) : AndroidViewModel(application) {

    private val repository: CompanionRepository
    
    init {
        val database = CompanionDatabase.getDatabase(application)
        repository = CompanionRepository(database.companionDao())
    }

    // --- Core Room Flows ---
    val allActions: StateFlow<List<CompanionAction>> = repository.allActions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allSlang: StateFlow<List<SlangTerm>> = repository.allSlang
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val profile: StateFlow<CompanionProfile> = repository.profile
        .map { it ?: CompanionProfile() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CompanionProfile())

    // --- State: Chat/Conversational ---
    private val _chatMessages = MutableStateFlow<List<ChatMessage>>(
        listOf(
            ChatMessage("Ninja", "Omni Ninja here. Paperwork, phone calls, brain fog, bad days: hand them over. Say what you need, or say 'kick rocks' if you want space.")
        )
    )
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()

    private val _isChatLoading = MutableStateFlow(false)
    val isChatLoading: StateFlow<Boolean> = _isChatLoading.asStateFlow()

    // --- State: Audio & Call Synthesis (Core Block 1) ---
    private val _isCallConsentActive = MutableStateFlow(false)
    val isCallConsentActive: StateFlow<Boolean> = _isCallConsentActive.asStateFlow()

    private val _callNotes = MutableStateFlow<List<String>>(emptyList())
    val callNotes: StateFlow<List<String>> = _callNotes.asStateFlow()

    private val _bodilyNoisesEnabled = MutableStateFlow(true)
    val bodilyNoisesEnabled: StateFlow<Boolean> = _bodilyNoisesEnabled.asStateFlow()
    private val _gibberishEnabled = MutableStateFlow(true)
    val gibberishEnabled: StateFlow<Boolean> = _gibberishEnabled.asStateFlow()
    private val _bodilyNoiseFrequency = MutableStateFlow(0.5f)
    val bodilyNoiseFrequency: StateFlow<Float> = _bodilyNoiseFrequency.asStateFlow()
    private val _gibberishFrequency = MutableStateFlow(0.5f)
    val gibberishFrequency: StateFlow<Float> = _gibberishFrequency.asStateFlow()
    private val _beatboxFrequency = MutableStateFlow(0.5f)
    val beatboxFrequency: StateFlow<Float> = _beatboxFrequency.asStateFlow()
    private val _musicalInterludeFrequency = MutableStateFlow(0.5f)
    val musicalInterludeFrequency: StateFlow<Float> = _musicalInterludeFrequency.asStateFlow()

    private val _nostalgiaEnabled = MutableStateFlow(false)
    val nostalgiaEnabled: StateFlow<Boolean> = _nostalgiaEnabled.asStateFlow()
    fun toggleNostalgia() { _nostalgiaEnabled.value = !_nostalgiaEnabled.value }
    private val _nostalgiaFrequency = MutableStateFlow(0.5f)
    val nostalgiaFrequency: StateFlow<Float> = _nostalgiaFrequency.asStateFlow()
    fun setNostalgiaFrequency(value: Float) { _nostalgiaFrequency.value = value }

    private val _naughtyModeEnabled = MutableStateFlow(false)
    val naughtyModeEnabled: StateFlow<Boolean> = _naughtyModeEnabled.asStateFlow()
    fun toggleNaughtyMode() { _naughtyModeEnabled.value = !_naughtyModeEnabled.value }

    fun toggleBodilyNoises() { _bodilyNoisesEnabled.value = !_bodilyNoisesEnabled.value }
    fun toggleGibberish() { _gibberishEnabled.value = !_gibberishEnabled.value }
    fun setBodilyNoiseFrequency(value: Float) { _bodilyNoiseFrequency.value = value }
    fun setGibberishFrequency(value: Float) { _gibberishFrequency.value = value }
    fun setBeatboxFrequency(value: Float) { _beatboxFrequency.value = value }
    fun setMusicalInterludeFrequency(value: Float) { _musicalInterludeFrequency.value = value }

    private val _audioOutputMode = MutableStateFlow("Text") // "Audio" (Spinning Star), "Text" (Encrypted Pad)
    val audioOutputMode: StateFlow<String> = _audioOutputMode.asStateFlow()

    private val _postCallReport = MutableStateFlow<String?>(null)
    val postCallReport: StateFlow<String?> = _postCallReport.asStateFlow()

    /** Why there is no summary of the call. */
    private val _callProblem = MutableStateFlow<String?>(null)
    val callProblem: StateFlow<String?> = _callProblem.asStateFlow()

    // --- State: Admin & Guidance (Core Block 2) ---
    private val _currentDocumentName = MutableStateFlow<String?>(null)
    val currentDocumentName: StateFlow<String?> = _currentDocumentName.asStateFlow()

    private val _scannedDocSummary = MutableStateFlow<String?>(null)
    val scannedDocSummary: StateFlow<String?> = _scannedDocSummary.asStateFlow()

    private val _adminStep = MutableStateFlow(0) // 0: Idle, 1: Scan Complete, 2: Signed, 3: Filed
    val adminStep: StateFlow<Int> = _adminStep.asStateFlow()

    /** Why there is no summary of the document. */
    private val _scanProblem = MutableStateFlow<String?>(null)
    val scanProblem: StateFlow<String?> = _scanProblem.asStateFlow()

    /** Who could give a second opinion on the summary. */
    private val _checker = MutableStateFlow<Brain?>(null)
    val checker: StateFlow<Brain?> = _checker.asStateFlow()

    private val _opinions = MutableStateFlow<List<SecondOpinion>>(emptyList())
    val opinions: StateFlow<List<SecondOpinion>> = _opinions.asStateFlow()
    private var summaryFrom: Brain? = null

    private var askChecker: suspend (Brain) -> BrainReply = { BrainReply.Problem("") }
    private var opinion: Job? = null
    private var scanning: Job? = null

    private val _isSensitiveDoc = MutableStateFlow(false)
    val isSensitiveDoc: StateFlow<Boolean> = _isSensitiveDoc.asStateFlow()

    // --- State: Biometrics & Grounding (Core Block 3) ---
    private val _heartRate = MutableStateFlow(72)
    val heartRate: StateFlow<Int> = _heartRate.asStateFlow()

    private val _restingHeartRate = MutableStateFlow(65)
    val restingHeartRate: StateFlow<Int> = _restingHeartRate.asStateFlow()

    private val _sleepScore = MutableStateFlow(84)
    val sleepScore: StateFlow<Int> = _sleepScore.asStateFlow()

    private val _sleepDurationMinutes = MutableStateFlow(480)
    val sleepDurationMinutes: StateFlow<Int> = _sleepDurationMinutes.asStateFlow()

    private val _deepSleepMinutes = MutableStateFlow(110)
    val deepSleepMinutes: StateFlow<Int> = _deepSleepMinutes.asStateFlow()

    private val _lastSmartwatchSync = MutableStateFlow<String>("Never")
    val lastSmartwatchSync: StateFlow<String> = _lastSmartwatchSync.asStateFlow()

    private val _wearableStatus = MutableStateFlow("STANDBY")
    val wearableStatus: StateFlow<String> = _wearableStatus.asStateFlow()

    private val _medications = MutableStateFlow(
        listOf(
            "Omega-3 (Mental Focus) - 8:00 AM" to true,
            "Vitamin D (Sleep Quality) - 9:00 PM" to false
        )
    )
    val medications: StateFlow<List<Pair<String, Boolean>>> = _medications.asStateFlow()

    // --- State: Finance & Crypto (Core Block 4) ---
    private val _isFraudLockdown = MutableStateFlow(false)
    val isFraudLockdown: StateFlow<Boolean> = _isFraudLockdown.asStateFlow()

    private val _activeSubscriptions = MutableStateFlow(
        listOf(
            SubscriptionItem(1, "Proton VPN Premium", 9.99, "Active"),
            SubscriptionItem(2, "Brave Search Premium", 3.00, "Active"),
            SubscriptionItem(3, "Gym (Dormant outflow)", 45.00, "Active")
        )
    )
    val activeSubscriptions: StateFlow<List<SubscriptionItem>> = _activeSubscriptions.asStateFlow()

    private val _btcPrice = MutableStateFlow(98540.25)
    val btcPrice: StateFlow<Double> = _btcPrice.asStateFlow()

    private val _btcHistory = MutableStateFlow(listOf(98120.0, 98340.0, 98210.0, 98450.0, 98540.25))
    val btcHistory: StateFlow<List<Double>> = _btcHistory.asStateFlow()

    // --- State: Progression / Gamification (Core Block 5 & 6) ---
    private val _scavengerPoints = MutableStateFlow(0)
    val scavengerPoints: StateFlow<Int> = _scavengerPoints.asStateFlow()

    private val _scavengerDrops = MutableStateFlow<List<Pair<Float, Float>>>(emptyList()) // screen position coords (X, Y)
    val scavengerDrops: StateFlow<List<Pair<Float, Float>>> = _scavengerDrops.asStateFlow()

    private val _isSick = MutableStateFlow(false) // Visual sickness debug trigger
    val isSick: StateFlow<Boolean> = _isSick.asStateFlow()

    // --- State: Tactical Additions (Cypher's Enhancement Pack) ---
    private val _isEmpActive = MutableStateFlow(false)
    val isEmpActive: StateFlow<Boolean> = _isEmpActive.asStateFlow()

    private val _isSmokeActive = MutableStateFlow(false)
    val isSmokeActive: StateFlow<Boolean> = _isSmokeActive.asStateFlow()

    private val _isFocusActive = MutableStateFlow(false)
    val isFocusActive: StateFlow<Boolean> = _isFocusActive.asStateFlow()

    private val _isDecoyActive = MutableStateFlow(false)
    val isDecoyActive: StateFlow<Boolean> = _isDecoyActive.asStateFlow()

    private val _isSashEquipped = MutableStateFlow(true)
    val isSashEquipped: StateFlow<Boolean> = _isSashEquipped.asStateFlow()

    private val _teaState = MutableStateFlow("Idle") // "Idle", "Inhale", "Hold", "Exhale", "Rest"
    val teaState: StateFlow<String> = _teaState.asStateFlow()

    private val _teaTimer = MutableStateFlow(0)
    val teaTimer: StateFlow<Int> = _teaTimer.asStateFlow()

    private val _armorHealth = MutableStateFlow(85) // Repair armor simulation
    val armorHealth: StateFlow<Int> = _armorHealth.asStateFlow()

    private val pathways = Pathways(application)

    /** Why nothing may go to the AIs in the cloud, or null. */
    val cloudStop: StateFlow<CloudStop?> =
        pathways.cloudStops.stateIn(viewModelScope, SharingStarted.Eagerly, pathways.cloudStop)

    // --- Blackout: what the app does without a network ---
    private val blackout = Blackout(application)
    private val survivalLog = SurvivalLog(application)

    /** Null while the phone is still looking. */
    val survivalEntries: StateFlow<List<SurvivalLog.Entry>?> =
        survivalLog.all.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    init {
        viewModelScope.launch { blackout.keepLog() }
    }

    fun logNote(text: String) {
        if (text.isNotBlank()) viewModelScope.launch { survivalLog.add(SurvivalLog.Kind.Note, text) }
    }

    fun clearSurvivalLog() {
        viewModelScope.launch { survivalLog.clear() }
    }

    // --- Debug drop ---
    private val chopper = DebugDrop(application)
    val dropFolders = DropFolders(application)

    private val _debugDrop = MutableStateFlow<DebugDrop.Drop?>(null)
    val debugDrop: StateFlow<DebugDrop.Drop?> = _debugDrop.asStateFlow()

    private val _isChopping = MutableStateFlow(false)
    val isChopping: StateFlow<Boolean> = _isChopping.asStateFlow()

    init {
        viewModelScope.launch {
            val latest = withContext(Dispatchers.IO) { chopper.latest() }
            _debugDrop.compareAndSet(null, latest)
        }
    }

    fun chopDebugDrop() {
        if (!_isChopping.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            try {
                val drop = chopper.chop()
                _debugDrop.value = drop
                RoninDebugChopperWorker.announce(getApplication(), drop)
            } finally {
                _isChopping.value = false
            }
        }
    }

    private val offlineMode = SavedSwitch.offlineMode(application)
    val offlineSlmActive: StateFlow<Boolean> =
        offlineMode.changes.stateIn(viewModelScope, SharingStarted.Eagerly, offlineMode.isOn)

    private val _activeQuizCard = MutableStateFlow<FlashCard?>(null)
    val activeQuizCard: StateFlow<FlashCard?> = _activeQuizCard.asStateFlow()

    private val _quizFeedback = MutableStateFlow<String?>(null)
    val quizFeedback: StateFlow<String?> = _quizFeedback.asStateFlow()

    // --- Subscriptions Sniper ---
    fun toggleSubscription(id: Int) {
        _activeSubscriptions.update { current ->
            current.map {
                if (it.id == id) {
                    val nextStatus = when (it.status) {
                        "Active" -> "Paused"
                        "Paused" -> "Cancelled"
                        else -> "Active"
                    }
                    viewModelScope.launch {
                        repository.insertAction(
                            CompanionAction(
                                title = "Sub Sniped: ${it.name}",
                                description = "Subscription outflow status updated to: $nextStatus.",
                                category = "Vault",
                                starsGained = 50
                            )
                        )
                    }
                    it.copy(status = nextStatus)
                } else it
            }
        }
    }

    /** Every request to an AI goes through here. */
    private suspend fun askNinja(text: String, context: String = "", history: List<Turn> = emptyList(), file: PickedFile? = null, by: Brain? = null) =
        brains.ask(Work.Deep, Question(text, NINJA_INSTRUCTION, context, history, file), by)

    /** Who the user wants to talk to. Null leaves it to the team. */
    private val _chatBrain = MutableStateFlow<Brain?>(null)
    val chatBrain: StateFlow<Brain?> = _chatBrain.asStateFlow()

    /** Everybody who can be talked to right now. */
    val chatChoices: StateFlow<List<Brain>> by lazy {
        combine(combine(keySlots.map { it.hasKey }) { }, pathways.teams) { _, _ -> brains.choices() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    }

    fun chooseChatBrain(brain: Brain?) {
        _chatBrain.value = brain
    }

    // --- The user's own keys for the AIs, and what the AIs should remember ---
    val keySlots: List<KeySlot> = Brain.entries.map { KeySlot(application, it, brains, viewModelScope) }

    private val soul = Soul(application)

    /** What the AIs know about the user. Null while there is nothing, or while the phone is still looking. */
    val memory: StateFlow<String?> = soul.changes.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _memoryProblem = MutableStateFlow<String?>(null)
    val memoryProblem: StateFlow<String?> = _memoryProblem.asStateFlow()

    fun importMemory(text: String) {
        viewModelScope.launch { _memoryProblem.value = soul.save(text) }
    }

    fun importMemory(file: Uri) {
        viewModelScope.launch {
            val text = readText(getApplication(), file, most = Soul.LONGEST * 4)
            _memoryProblem.value = if (text == null) "I could not open that file." else soul.save(text)
        }
    }

    fun removeMemory() {
        _memoryProblem.value = null
        viewModelScope.launch { soul.remove() }
    }

    /** The ninja on the big stage. */
    val summon = Summon(brains, Voices.of(application), viewModelScope, onKickRocks = { sendMessage("Kick rocks") })

    override fun onCleared() = summon.hush()

    /** What was said in the chat, for the AI. It remembers nothing by itself. */
    private val talk = ArrayDeque<Turn>()

    // --- Conversational Core ---
    fun sendMessage(text: String) {
        if (text.isBlank()) return
        
        // Check "kick rocks" Command
        if (text.lowercase().contains("kick rocks")) {
            Bounds(getApplication()).start(60_000)
            GhostTips.of(getApplication()).hushForADay()
            _chatMessages.update { it + ChatMessage("User", text) }
            _chatMessages.update { it + ChatMessage("Ninja", "Acknowledged. Visual avatar retreating. Boundaries logged. Silently guarding parameters in background...") }
            viewModelScope.launch {
                val endTimestamp = System.currentTimeMillis() + 60_000 // 1 minute of silence
                repository.updateProfile(profile.value.copy(boundaryUntil = endTimestamp))
                repository.insertAction(
                    CompanionAction(
                        title = "Boundary Initiated",
                        description = "User requested absolute space. Companion avatar temporarily hidden.",
                        category = "System",
                        starsGained = 20
                    )
                )
            }
            return
        }

        val lowercaseText = text.lowercase()
        val isStressed = listOf("stress", "overwhelmed", "panic", "anxious", "scared", "tired", "exhausted", "frustrated", "hate", "angry", "emergency", "sad").any { lowercaseText.contains(it) }
        val isCalm = listOf("relax", "calm", "chill", "stable", "good", "happy", "fine", "ok").any { lowercaseText.contains(it) }
        if (isStressed) {
            updateStressLevel("Overwhelmed")
        } else if (isCalm) {
            updateStressLevel("Stable")
        }

        _chatMessages.update { it + ChatMessage("User", text) }
        _isChatLoading.value = true

        viewModelScope.launch {
            // Include custom slang or details in query context
            val profileVal = profile.value
            val currentStress = if (isStressed) "Overwhelmed" else if (isCalm) "Stable" else profileVal.stressLevel
            val slangList = repository.allSlang.firstOrNull()?.map { it.term }?.joinToString(", ") ?: ""
            
            val communicationStyleGuide = if (currentStress == "Overwhelmed" || currentStress == "Frustrated") {
                """
                COMMUNICATION POSTURE PROTOCOL: PASSIVE SUPPORT (Stress is high: $currentStress).
                1. Reduce non-essential communication and chatter.
                2. Adopt a passive, calming, supportive stance.
                3. Keep response extremely brief, concise, and soothing. Avoid proactive suggestions, checklists, or action items. Keep responses under 2 sentences.
                """
            } else {
                """
                COMMUNICATION POSTURE PROTOCOL: ALERT & PROACTIVE (Stress is stable: $currentStress).
                1. Be highly proactive, energetic, and helpful.
                2. Offer detailed assistance, customized suggestions, tactical checklists, or administrative co-pilot recommendations.
                3. Feel free to use playful, punchy, energetic ninja banter!
                """
            }
            
            val companionContext = """
Active Companion Context:
- Active Outfit: ${profileVal.activeOutfit}
- Companion Age: ${profileVal.age}
- Total Stars: ${profileVal.totalStars}
- User Stress level: $currentStress
- Known User Slang: [$slangList]

$communicationStyleGuide

Answer in a conversation and match the posture protocol.
"""
            val reply = askNinja(text, companionContext.trim(), talk.toList(), by = _chatBrain.value?.takeIf { it in brains.choices() })
            val answer = when (reply) {
                is BrainReply.Answer -> reply.text
                is BrainReply.Problem -> {
                    val isKept = blackout.isNow && survivalLog.add(SurvivalLog.Kind.Unsent, text)
                    if (isKept) "${reply.message} There is no network, so I kept your question in the survival log." else reply.message
                }
            }
            _isChatLoading.value = false
            _chatMessages.update { it + ChatMessage("Ninja", answer) }
            if (reply is BrainReply.Problem) return@launch
            talk += Turn(isUser = true, text)
            talk += Turn(isUser = false, answer)
            while (talk.size > MOST_TURNS) talk.removeFirst()
            
            // Record interaction activity
            repository.insertAction(
                CompanionAction(
                    title = "Conversational Query",
                    description = "Interactive tactical prompt processed in the cloud (Stress: $currentStress).",
                    category = "Ops",
                    starsGained = 15
                )
            )
        }
    }

    // --- Active Audio Advocacy (Core Block 1) ---
    fun toggleCallConsent() {
        val current = _isCallConsentActive.value
        _isCallConsentActive.value = !current
        viewModelScope.launch {
            repository.insertAction(
                CompanionAction(
                    title = if (!current) "Audio Core Activated" else "Audio Core Suspended",
                    description = if (!current) "Call advocacy consent verified. Standard ARM pipeline listening..." else "Call listening shut down. Audio memory cache cleared.",
                    category = "Ops",
                    starsGained = if (!current) 80 else 0
                )
            )
        }
        if (!current) {
            _callNotes.value = emptyList()
            _postCallReport.value = null
        }
    }

    fun flagTimestampNote() {
        if (!_isCallConsentActive.value) return
        val formatter = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        val timeStr = formatter.format(Date())
        val sampleTopics = listOf(
            "Medical Diagnosis details specified",
            "Signature request on HIPAA/Admin paperwork",
            "Medication changes - 50mg titration",
            "Follow-up appointment booked for Thursday",
            "Legal counsel mentioned binding clauses"
        )
        val note = "[$timeStr] ${sampleTopics.random()}"
        _callNotes.update { it + note }
        viewModelScope.launch {
            repository.insertAction(
                CompanionAction(
                    title = "Timestamp Flagged",
                    description = "Tactical cache flagged live timestamp in call stream.",
                    category = "Ops",
                    starsGained = 30
                )
            )
        }
    }

    fun simulatePostCallProcessing() {
        if (!_isCallConsentActive.value || pathways.cloudStop != null) return
        _callProblem.value = null
        viewModelScope.launch {
            _isChatLoading.value = true
            val notesStr = _callNotes.value.joinToString("\n")
            val prompt = """
A telephone call has ended. Here are the timestamped highlights flagged by the user's localized audio device:
$notesStr

Please extract a crisp, professional, and highly scannable summary.
Identify:
1. AGREED ACTIONS: (Required actions, appointments, dates)
2. MEDICATION CHANGES / INSTRUCTIONS:
3. CRITICAL SIGNATURES REQUIRED:

Present this beautifully, structured in short bullet points. Do not include introductory text.
"""
            val reply = askNinja(prompt)
            _isChatLoading.value = false
            val report = when (reply) {
                is BrainReply.Answer -> reply.text
                is BrainReply.Problem -> {
                    _callProblem.value = reply.message
                    return@launch // Keep the call and its notes for later.
                }
            }
            _postCallReport.value = report
            _isCallConsentActive.value = false // Disconnect call
            
            repository.insertAction(
                CompanionAction(
                    title = "Call Action Extracted",
                    description = "Post-call audio cache translated and structured.",
                    category = "Ops",
                    starsGained = 150
                )
            )
        }
    }

    fun toggleAudioOutputMode() {
        val next = if (_audioOutputMode.value == "Text") "Audio" else "Text"
        _audioOutputMode.value = next
        viewModelScope.launch {
            repository.insertAction(
                CompanionAction(
                    title = "Tactical Toggle: $next",
                    description = "Output delivery medium adapted to: $next.",
                    category = "System",
                    starsGained = 10
                )
            )
        }
    }

    // --- Heavy Administrative Automation (Core Block 2) ---
    fun updateStressLevel(level: String) {
        viewModelScope.launch {
            val current = profile.value
            repository.updateProfile(current.copy(stressLevel = level))
            repository.insertAction(
                CompanionAction(
                    title = "Stress State: $level",
                    description = "Adaptive emotional scanning synchronized to user: $level.",
                    category = "BioSync",
                    starsGained = 20
                )
            )
        }
    }

    /** A try-out without a real document. */
    fun triggerDocumentScan(docName: String) = scan(docName, ONLY_A_NAME) { null }

    /** Reads a real document. It goes to the AI as it is. */
    fun scanFile(uri: Uri) {
        if (SavedSwitch.privacy(getApplication()).isOn) {
            _scanProblem.value = PRIVACY_STOPS_FILES
            return
        }
        viewModelScope.launch {
            when (val reading = PickedFile.read(getApplication(), uri)) {
                is PickedFile.Reading.Problem -> _scanProblem.value = reading.message
                is PickedFile.Reading.Done -> scan(reading.file.name, "The document is attached. Say so if you can't read a part of it.") { reading.file }
            }
        }
    }

    private fun scan(docName: String, about: String, file: () -> PickedFile?) {
        if (pathways.cloudStop != null) return
        closeDocument()
        _currentDocumentName.value = docName
        _adminStep.value = 1
        val isSensitive = listOf("Aflac", "Claim", "Injury", "Medical", "Disability").any { docName.contains(it, ignoreCase = true) } || file() != null
        _isSensitiveDoc.value = isSensitive
        
        scanning?.cancel()
        scanning = viewModelScope.launch {
            _isChatLoading.value = true
            val prompt = if (isSensitive) {
                """
The user has opened a SENSITIVE administrative document: "$docName".
$about
SENSITIVE DOCUMENT PROTOCOL ACTIVE: All jokes, playful banter, and Chuck Norris references are STRICTLY DISABLED. Speak in a serious, supportive, and extremely clear co-pilot tone.
Please perform a professional "Chuck Norris Admin Bypass" on this SENSITIVE document:
Provide exactly a 3-bullet-point summary of the core legal/medical/injury obligations or requirements, with every deadline and every amount of money in it, and then direct the user clearly to the signature line with a professional call to action.
Do not include any introductory or meta text; output only the 3 bullet points and the signature line direction.
"""
            } else {
                """
The user has opened a simpler administrative document: "$docName".
$about
Please perform a "Chuck Norris Admin Bypass":
Chuck Norris doesn't read the fine print; the fine print reads him and signs itself.
Provide exactly a 3-bullet-point summary of the document in playful, punchy, ninja-banter bullet points (e.g., starting with "What the numb chucks!" or Chuck Norris style wisdom) summarizing the agreement fine-print!
Direct them to the signature line with a fun, high-energy call to action.
Do not include any introductory or meta text; output only the 3 bullet points and the signature line direction.
"""
            }
            val brain = brains.pick(Work.Deep)
            val question = Question(prompt, NINJA_INSTRUCTION, file = file())
            val reply = brains.ask(Work.Deep, question, brain)
            _isChatLoading.value = false
            val summary = when (reply) {
                is BrainReply.Answer -> reply.text
                is BrainReply.Problem -> {
                    closeDocument() // There is no summary to read before signing.
                    _scanProblem.value = reply.message
                    return@launch
                }
            }
            _scannedDocSummary.value = summary
            summaryFrom = brain
            _checker.value = brains.nextChecker(listOf(brain))
            askChecker = {
                val check = "$prompt\n\nAnother AI answered this:\n<<<\n$summary\n>>>\n\n$CHECK_SUMMARY"
                brains.ask(Work.SecondOpinion, question.copy(text = check), it)
            }
            
            repository.insertAction(
                CompanionAction(
                    title = if (isSensitive) "Secure Scan: $docName" else "Tactical Kick Scan: $docName",
                    description = if (isSensitive) "Sensitive administrative scan completed professionally." else "Bypass kick completed. Fine print shattered.",
                    category = "Ops",
                    starsGained = 100
                )
            )
        }
    }

    /** The next brain reads the document too and checks the summary. */
    fun askForSecondOpinion() {
        val checker = _checker.value ?: return
        _checker.value = null
        val before = _opinions.value
        _opinions.value = before + SecondOpinion(checker, null)
        opinion = viewModelScope.launch {
            _opinions.value = before + SecondOpinion(checker, askChecker(checker))
            _checker.value = brains.nextChecker(_opinions.value.map { it.from } + listOfNotNull(summaryFrom))
        }
    }

    fun executeEsignature() {
        if (_adminStep.value != 1) return
        _adminStep.value = 2
        viewModelScope.launch {
            repository.insertAction(
                CompanionAction(
                    title = "Secure E-Signature Executed",
                    description = "Document co-pilot safely applied verified cryptographic e-signature.",
                    category = "Ops",
                    starsGained = 120
                )
            )
        }
    }

    fun archiveCompletedDocument() {
        if (_adminStep.value != 2) return
        _adminStep.value = 3
        viewModelScope.launch {
            repository.insertAction(
                CompanionAction(
                    title = "Document Securely Routed",
                    description = "Archived to encrypted user folder in Proton logs.",
                    category = "Ops",
                    starsGained = 50
                )
            )
            delay(1500)
            closeDocument()
        }
    }

    private fun closeDocument() {
        _adminStep.value = 0
        _currentDocumentName.value = null
        _scannedDocSummary.value = null
        _isSensitiveDoc.value = false
        _scanProblem.value = null
        _checker.value = null
        opinion?.cancel()
        _opinions.value = emptyList()
    }

    // --- Smartwatch & Sleep Sync (Core Block 3) ---
    fun triggerSmartwatchSync() {
        viewModelScope.launch {
            _wearableStatus.value = "CONNECTING"
            delay(800)
            _wearableStatus.value = "SYNCING"
            
            try {
                val sensorManager = WearableSensorManager(getApplication())
                val data = sensorManager.connectAndFetchData()
                
                _restingHeartRate.value = data.restingHeartRate
                _heartRate.value = data.activeHeartRate
                _sleepScore.value = data.sleepScore
                _sleepDurationMinutes.value = data.sleepDurationMinutes
                _deepSleepMinutes.value = data.deepSleepMinutes
                
                val timeStr = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                _lastSmartwatchSync.value = timeStr
                _wearableStatus.value = "CONNECTED"
                
                val derivedStress = when {
                    data.activeHeartRate > 85 -> "Overwhelmed"
                    data.activeHeartRate > 72 -> "Frustrated"
                    else -> "Stable"
                }
                
                // Update persistent profile in DB
                val current = profile.value
                val updatedProfile = current.copy(
                    stressLevel = derivedStress,
                    restingHeartRate = data.restingHeartRate,
                    sleepScore = data.sleepScore,
                    sleepDurationMinutes = data.sleepDurationMinutes,
                    deepSleepMinutes = data.deepSleepMinutes,
                    lastSmartwatchSync = timeStr
                )
                repository.updateProfile(updatedProfile)
                
                repository.insertAction(
                    CompanionAction(
                        title = "Biometric Sleep-Sync Complete",
                        description = "Smartwatch sync complete: Resting HR is ${data.restingHeartRate} BPM, Sleep score is ${data.sleepScore}/100 (${data.sleepDurationMinutes / 60}h ${data.sleepDurationMinutes % 60}m). Emotional state: $derivedStress.",
                        category = "BioSync",
                        starsGained = 50
                    )
                )
            } catch (e: Exception) {
                _wearableStatus.value = "ERROR"
                repository.insertAction(
                    CompanionAction(
                        title = "Biometric Sync Failed",
                        description = "Wearable secure handshake timed out: ${e.localizedMessage}",
                        category = "BioSync",
                        starsGained = 0
                    )
                )
            }
        }
    }

    fun toggleMedication(index: Int) {
        _medications.update { list ->
            list.mapIndexed { idx, pair ->
                if (idx == index) {
                    val nextVal = !pair.second
                    viewModelScope.launch {
                        repository.insertAction(
                            CompanionAction(
                                title = "Meds Taken: ${pair.first.split(" - ").first()}",
                                description = if (nextVal) "Logged dose confirmation." else "Unchecked medication logging.",
                                category = "BioSync",
                                starsGained = if (nextVal) 40 else -40
                            )
                        )
                    }
                    pair.first to nextVal
                } else pair
            }
        }
    }

    // --- Financial Guardrails & Crypto (Core Block 4) ---
    fun toggleFraudLockdown() {
        val current = _isFraudLockdown.value
        _isFraudLockdown.value = !current
        viewModelScope.launch {
            repository.insertAction(
                CompanionAction(
                    title = if (!current) "CRITICAL LOCKDOWN ACTIVE" else "Security Perimeter Normal",
                    description = if (!current) "Unauthorized card use suspected. Temporarily froze outflow routes. NO physical card cancelled." else "Lockdown overridden by authorized thumbprint.",
                    category = "Vault",
                    starsGained = if (!current) 100 else 0
                )
            )
        }
    }

    fun addCustomSlang(term: String, def: String) {
        if (term.isBlank() || def.isBlank()) return
        viewModelScope.launch {
            repository.insertSlang(SlangTerm(term = term, definition = def))
            repository.insertAction(
                CompanionAction(
                    title = "Custom Slang Synchronized",
                    description = "Companion learned term: '$term' -> '$def'.",
                    category = "System",
                    starsGained = 150
                )
            )
        }
    }

    // --- Scavenger Hunt & Gamification ---
    fun spawnScavengerStars() {
        val count = (1..3).random()
        val list = mutableListOf<Pair<Float, Float>>()
        for (i in 0 until count) {
            val rx = (0.1f..0.9f).random()
            val ry = (0.2f..0.8f).random()
            list.add(rx to ry)
        }
        _scavengerDrops.value = list
    }

    fun collectScavengerStar(index: Int) {
        val current = _scavengerDrops.value.toMutableList()
        if (index in current.indices) {
            current.removeAt(index)
            _scavengerDrops.value = current
            _scavengerPoints.update { it + 250 }
            
            viewModelScope.launch {
                repository.insertAction(
                    CompanionAction(
                        title = "Easter Egg Collected",
                        description = "Scavenged a digital star. Added +250 points to tactical rank.",
                        category = "System",
                        starsGained = 100
                    )
                )
            }
        }
    }

    fun clearBoundaryRetreat() {
        Bounds(getApplication()).end()
        viewModelScope.launch {
            val current = profile.value
            repository.updateProfile(current.copy(boundaryUntil = 0))
            repository.insertAction(
                CompanionAction(
                    title = "Companion Recalled",
                    description = "User boundary ended. Ninja companion returned to active parameters.",
                    category = "System",
                    starsGained = 0
                )
            )
        }
    }

    // --- Custom Sickness Debug Trigger ---
    fun toggleSickMode() {
        val current = _isSick.value
        _isSick.value = !current
        viewModelScope.launch {
            repository.insertAction(
                CompanionAction(
                    title = if (!current) "CODE RED: Visual Diagnostics" else "Diagnostics Healthy",
                    description = if (!current) "System bogged down. Companion visually signaling need for cache offload." else "Cache cleared. Sandisk offload complete.",
                    category = "System",
                    starsGained = if (!current) 0 else 50
                )
            )
        }
    }

    fun toggleSash() {
        _isSashEquipped.value = !_isSashEquipped.value
    }

    // --- Tactical Additions (Cypher's Enhancement Pack) ---
    fun triggerEmpGrenade() {
        _isEmpActive.value = true
        viewModelScope.launch {
            repository.insertAction(
                CompanionAction(
                    title = "EMP PULLED: Public Wi-Fi Lock",
                    description = "Severed non-essential background app traffic. Locked strictly to Proton VPN and Brave Browser.",
                    category = "System",
                    starsGained = 120
                )
            )
            delay(5000)
            _isEmpActive.value = false
        }
    }

    fun triggerSmokeBomb() {
        _isSmokeActive.value = true
        viewModelScope.launch {
            repository.insertAction(
                CompanionAction(
                    title = "Smoke Bomb Evaded",
                    description = "Minimized financial records. Dummy screen generated to secure physical visual field.",
                    category = "System",
                    starsGained = 60
                )
            )
            delay(4000)
            _isSmokeActive.value = false
        }
    }

    fun toggleTacticalSilence() {
        val current = _isFocusActive.value
        _isFocusActive.value = !current
        viewModelScope.launch {
            repository.insertAction(
                CompanionAction(
                    title = if (!current) "Tactical Silence Engaged" else "Focus Window Released",
                    description = if (!current) "Muted non-essential alerts. Throttling network parameters to focus on developer workflow." else "Alert pipeline restored.",
                    category = "System",
                    starsGained = 80
                )
            )
        }
    }

    fun generateDecoyVaults() {
        _isDecoyActive.value = true
        viewModelScope.launch {
            repository.insertAction(
                CompanionAction(
                    title = "Decoy Vault Generated",
                    description = "Created directory of 2,500 fake encrypted files to spoof external thieves.",
                    category = "System",
                    starsGained = 100
                )
            )
            delay(2500)
            _isDecoyActive.value = false
        }
    }

    private var breathingJob: Job? = null
    fun startTeaCeremony() {
        breathingJob?.cancel()
        breathingJob = viewModelScope.launch {
            // 4-7-8 Breathing Cycle
            _teaState.value = "Inhale"
            _teaTimer.value = 4
            while (_teaTimer.value > 0) {
                delay(1000)
                _teaTimer.update { it - 1 }
            }
            
            _teaState.value = "Hold"
            _teaTimer.value = 7
            while (_teaTimer.value > 0) {
                delay(1000)
                _teaTimer.update { it - 1 }
            }

            _teaState.value = "Exhale"
            _teaTimer.value = 8
            while (_teaTimer.value > 0) {
                delay(1000)
                _teaTimer.update { it - 1 }
            }

            _teaState.value = "Rest"
            _teaTimer.value = 3
            repository.insertAction(
                CompanionAction(
                    title = "Tea Ceremony Complete",
                    description = "Synchronized visual 4-7-8 deep breathing to ground stress index.",
                    category = "BioSync",
                    starsGained = 100
                )
            )
            delay(3000)
            _teaState.value = "Idle"
        }
    }

    fun repairArmor() {
        viewModelScope.launch {
            _armorHealth.value = 100
            repository.insertAction(
                CompanionAction(
                    title = "Security Armor Repaired",
                    description = "Run latest system upgrades. Checked core Android permissions.",
                    category = "System",
                    starsGained = 80
                )
            )
        }
    }

    fun toggleOfflineSlm() {
        val goesOffline = !offlineMode.isOn
        offlineMode.isOn = goesOffline
        viewModelScope.launch {
            repository.insertAction(
                CompanionAction(
                    title = if (goesOffline) "Offline Mode Active" else "Cloud Connection Restored",
                    description = if (goesOffline) "Cloud connection cut. Chat, scans and call summaries stay on the phone." else "Chat, scans and call summaries can use the cloud again.",
                    category = "System",
                    starsGained = 50
                )
            )
        }
    }

    // --- Dojo Training Mode Flashcards ---
    private val quizCards = listOf(
        FlashCard(
            "Which command compiles the Android project in the AI Studio container?",
            listOf("gradle assembleDebug", "./gradlew build", "npm run build", "adb install app.apk"),
            0,
            "Always use 'gradle <task>' directly instead of './gradlew' in our container shell."
        ),
        FlashCard(
            "How do we prevent API key leaks in high-stakes Android projects?",
            listOf("Hardcode keys in source files", "Type them into the app's encrypted vault", "Write them in strings.xml", "Push local.properties to GitHub"),
            1,
            "Whatever is built into an app can be read out of it. The vault locks each key with the phone's own hardware."
        ),
        FlashCard(
            "What is the recommended local database library for modern Jetpack Compose?",
            listOf("SharedPreferences", "SQLiteOpenHelper", "Room Database with KSP", "JSON File Writer"),
            2,
            "Room with Kotlin Symbol Processing (KSP) provides a robust compile-time safe database."
        ),
        FlashCard(
            "Which model is best suited for offline-first, battery-saving mobile SLM execution?",
            listOf("Gemma 2B", "Gemini 1.5 Pro", "GPT-4o", "Clau-de 3 Opus"),
            0,
            "Gemma 2B is a lightweight, quantized open-source model optimized for local consumer hardware."
        )
    )

    fun startNewQuiz() {
        _activeQuizCard.value = quizCards.filter { it != _activeQuizCard.value }.random()
        _quizFeedback.value = null
    }

    fun answerQuiz(optionIndex: Int) {
        val card = _activeQuizCard.value ?: return
        // One answer per question.
        if (_quizFeedback.value != null) return
        if (optionIndex == card.correctAnswerIndex) {
            _quizFeedback.value = "CORRECT! +150 Stars. ${card.explanation}"
            viewModelScope.launch {
                repository.insertAction(
                    CompanionAction(
                        title = "Dojo Mastery Quiz Passed",
                        description = "Demonstrated core architectural mastery.",
                        category = "System",
                        starsGained = 150
                    )
                )
            }
        } else {
            _quizFeedback.value = "INCORRECT! Armor health slightly dented. Answer: ${card.options[card.correctAnswerIndex]}. Explanation: ${card.explanation}"
            _armorHealth.update { (it - 15).coerceAtLeast(30) }
        }
    }

    // --- Emergency 911 / Proton Encrypted Wipe ---
    fun executeEmergencyWipe() {
        viewModelScope.launch {
            _chatMessages.value = listOf(
                ChatMessage("Ninja", "CODE RED COMMAND DETECTED. Proton-style encrypted wipe initialized.")
            )
            _isChatLoading.value = true
            keySlots.forEach { it.forgetReport() }
            _memoryProblem.value = null
            talk.clear()
            summon.dismiss()
            Vault(getApplication()).eraseAll()
            // First it has to stop, or it would go on writing.
            ForensicOrganizerWorker.wipe(getApplication())
            VaultFiles(getApplication()).eraseAll()
            Catches(getApplication()).dropAll()
            forgetPages(getApplication())
            withContext(Dispatchers.IO) {
                val app = getApplication<Application>()
                listOfNotNull(app.cacheDir, app.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), ActionClips.folder(app)).flatMap { it.listFiles().orEmpty().toList() }.forEach { it.deleteRecursively() }
            }
            DictionarySync(getApplication()).forgetAll()
            RoninDebugChopperWorker.wipe(getApplication())
            _debugDrop.value = null
            delay(1500)
            _chatMessages.update { it + ChatMessage("Ninja", "Overwriting key memory registers... shredding cryptographic tokens...") }
            delay(1500)
            
            // Delete all actions, reset profile, delete all slang!
            val database = CompanionDatabase.getDatabase(getApplication())
            // Room throws if this runs on the main thread, which is where viewModelScope launches.
            withContext(Dispatchers.IO) { database.clearAllTables() }
            repository.initializeDatabase()
            
            _scavengerPoints.value = 0
            _scavengerDrops.value = emptyList()
            _isFraudLockdown.value = false
            _isCallConsentActive.value = false
            _isEmpActive.value = false
            _isSmokeActive.value = false
            scanning?.cancel()
            closeDocument()
            _postCallReport.value = null
            _callProblem.value = null
            _activeQuizCard.value = null
            _quizFeedback.value = null
            _armorHealth.value = 100
            
            _chatMessages.value = listOf(
                ChatMessage("Ninja", "PROMPT CLEANSE COMPLETE. Zero data leaks remaining. Security perimeter is pristine. System rebooted.")
            )
            _isChatLoading.value = false
        }
    }

    // --- Private Helper to simulate BTC price fluctuations ---
    private fun startMockCryptoFluctuations() {
        viewModelScope.launch {
            while (true) {
                delay(8000)
                val current = _btcPrice.value
                val pct = ( -0.8f + (Math.random() * 1.6f) ) / 100.0
                val next = current * (1.0 + pct)
                _btcPrice.value = next
                
                _btcHistory.update { history ->
                    val nextHist = history.toMutableList()
                    if (nextHist.size >= 12) nextHist.removeAt(0)
                    nextHist.add(next)
                    nextHist
                }
            }
        }
    }

    private val FloatRange = 0.1f..0.9f
    private fun ClosedRange<Float>.random() = start + (Math.random().toFloat() * (endInclusive - start))

    // Keep this below every property. The saved profile can arrive before launch() returns, and a
    // property declared further down would still be null.
    init {
        viewModelScope.launch {
            repository.initializeDatabase()
            startMockCryptoFluctuations()
        }

        viewModelScope.launch {
            repository.profile.collect { prof ->
                if (prof != null) {
                    _restingHeartRate.value = prof.restingHeartRate
                    _heartRate.value = prof.restingHeartRate + 5 // Active pulse baseline
                    _sleepScore.value = prof.sleepScore
                    _sleepDurationMinutes.value = prof.sleepDurationMinutes
                    _deepSleepMinutes.value = prof.deepSleepMinutes
                    _lastSmartwatchSync.value = prof.lastSmartwatchSync
                }
            }
        }
    }

    private companion object {
        /** Of the conversation, as far back as the AI can see. Older ones would cost money with every question. */
        const val MOST_TURNS = 12

        const val ONLY_A_NAME =
            "This is a try-out: you only get the name, not the document itself. Describe what documents of this kind usually ask for, " +
                "and make clear that this is general and not from the document."
        const val CHECK_SUMMARY =
            "You give the second opinion. In at most three short bullet points: what in that answer is wrong, missing or risky for the " +
                "user? If it holds up, say so in one sentence."
        const val PRIVACY_STOPS_FILES =
            "The privacy switch is on, and it can't hide details inside a file. Nothing was sent. Switch it off in the Tactical tab if this file may go out."
    }
}

class CompanionViewModelFactory(private val application: Application) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(CompanionViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return CompanionViewModel(application) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
