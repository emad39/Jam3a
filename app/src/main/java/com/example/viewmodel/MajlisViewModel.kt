package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ActiveQuestionUi
import com.example.data.ChallengePeriodInfo
import com.example.data.CloudMajlisRepository
import com.example.data.DatabaseStats
import com.example.data.DifficultyLevel
import com.example.data.MajlisSection
import com.example.data.OnlinePlayerEntry
import com.example.data.OnlineRoomSnapshot
import com.example.data.OnlineRoomStatus
import com.example.data.Player
import com.example.data.PlayerQuestionOutcome
import com.example.data.PreparedQuestion
import com.example.data.QuizRepository
import com.example.data.RevealedQuestionUi
import com.example.data.WeeklyEntry
import com.example.data.WeeklyStorage
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.random.Random

enum class AppTab {
    MAJLIS,
    WEEKLY,
    EXPLORER
}

enum class SessionPhase {
    IDLE,
    LOBBY,
    QUESTION_ACTIVE,
    QUESTION_REVEAL,
    PODIUM
}

data class MajlisUiState(
    val currentUserId: String = "",
    val defaultDisplayName: String = "",
    val savedAvatarId: Int = 0,
    val lastRoomCode: String = "",
    val isLoadingDb: Boolean = true,
    val isBusy: Boolean = false,
    val dbError: String? = null,
    val roomError: String? = null,
    val stats: DatabaseStats? = null,
    val activeTab: AppTab = AppTab.MAJLIS,

    // Online Room & Gameplay
    val phase: SessionPhase = SessionPhase.IDLE,
    val isWeeklyMode: Boolean = false,
    val isCurrentUserHost: Boolean = false,
    val roomCode: String = "",
    val selectedSection: MajlisSection = MajlisSection.SIRAH,
    val selectedDifficulty: DifficultyLevel = DifficultyLevel.EASY,
    val players: List<Player> = emptyList(),
    val answeredCountForCurrentQuestion: Int = 0,
    val hasCurrentUserAnswered: Boolean = false,
    val selectedOptionForCurrentTurn: Int? = null,
    val currentQuestionIndex: Int = 0,
    val activeQuestion: ActiveQuestionUi? = null,
    val revealedQuestion: RevealedQuestionUi? = null,
    val remainingMillis: Long = QUESTION_DURATION_MS,
    val questionDurationMillis: Long = QUESTION_DURATION_MS,

    // Weekly / Ramadan Cloud Challenge
    val periodInfo: ChallengePeriodInfo? = null,
    val familyCode: String = "",
    val weeklyEntries: List<WeeklyEntry> = emptyList(),
    val weeklyError: String? = null
) {
    val currentUserPlayer: Player?
        get() = players.firstOrNull { it.id == currentUserId }

    val sortedPlayers: List<Player>
        get() = players.sortedWith(
            compareByDescending<Player> { it.score }
                .thenByDescending { it.correctCount }
                .thenBy { it.name }
        )

    companion object {
        const val QUESTION_DURATION_MS = 12_000L
        const val QUESTIONS_PER_ROUND = 5
    }
}

class MajlisViewModel(
    private val repository: QuizRepository,
    private val cloudRepository: CloudMajlisRepository,
    private val weeklyStorage: WeeklyStorage,
    private val currentUserId: String,
    private val defaultDisplayName: String
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        MajlisUiState(
            currentUserId = currentUserId,
            defaultDisplayName = defaultDisplayName
        )
    )
    val uiState: StateFlow<MajlisUiState> = _uiState.asStateFlow()

    // Host holds the prepared 5 questions in memory; correctIndex is NEVER written during ACTIVE!
    private var preparedQuestions: List<PreparedQuestion> = emptyList()
    private var latestRoomSnapshot: OnlineRoomSnapshot? = null
    private var hostAutoRevealQuestionIdx: Int = -1
    private var localTimerQuestionKey: String = ""
    private var lastSubmittedWeeklyEntry: Player? = null

    private var profileJob: Job? = null
    private var roomObserverJob: Job? = null
    private var weeklyObserverJob: Job? = null
    private var timerJob: Job? = null

    init {
        initializeSession()
    }

    private fun initializeSession() {
        viewModelScope.launch {
            try {
                val stats = repository.loadIfNeeded()
                val period = weeklyStorage.currentPeriod()
                val profileResult = cloudRepository.ensureUserProfile(defaultDisplayName)
                val profile = profileResult.getOrNull()
                val familyCode = profile?.familyCode ?: weeklyStorage.ensureFamilyCode()

                _uiState.update {
                    it.copy(
                        isLoadingDb = false,
                        dbError = null,
                        stats = stats,
                        periodInfo = period,
                        defaultDisplayName = profile?.displayName ?: defaultDisplayName,
                        savedAvatarId = profile?.avatarId ?: 0,
                        familyCode = familyCode,
                        lastRoomCode = profile?.lastRoomCode.orEmpty()
                    )
                }
                startObservingProfile()
                startObservingWeeklyLeaderboard(familyCode, period.periodKey)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoadingDb = false,
                        dbError = e.localizedMessage ?: "تعذّر تحميل قاعدة الأسئلة"
                    )
                }
            }
        }
    }

    private fun startObservingProfile() {
        profileJob?.cancel()
        profileJob = viewModelScope.launch {
            cloudRepository.observeUserProfile(currentUserId)
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    Log.w(TAG, "Profile listener error", fsError ?: error)
                }
                .collect { profile ->
                    if (profile != null) {
                        val prevFamily = _uiState.value.familyCode
                        _uiState.update {
                            it.copy(
                                defaultDisplayName = profile.displayName,
                                savedAvatarId = profile.avatarId,
                                familyCode = profile.familyCode,
                                lastRoomCode = profile.lastRoomCode
                            )
                        }
                        if (profile.familyCode != prevFamily) {
                            val periodKey = _uiState.value.periodInfo?.periodKey ?: return@collect
                            startObservingWeeklyLeaderboard(profile.familyCode, periodKey)
                        }
                    }
                }
        }
    }

    private fun startObservingWeeklyLeaderboard(familyCode: String, periodKey: String) {
        if (familyCode.isBlank()) return
        weeklyObserverJob?.cancel()
        weeklyObserverJob = viewModelScope.launch {
            cloudRepository.observeFamilyChallenge(familyCode, periodKey)
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    Log.w(TAG, "Weekly challenge listener error", fsError ?: error)
                    _uiState.update {
                        it.copy(weeklyError = "تعذّر تحديث لوحة المتصدرين السحابية حالياً.")
                    }
                }
                .collect { entries ->
                    _uiState.update { it.copy(weeklyEntries = entries) }
                }
        }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab, weeklyError = null, roomError = null) }
    }

    fun clearRoomError() {
        _uiState.update { it.copy(roomError = null) }
    }

    // ---- ONLINE MULTIPLAYER ROOM FLOW ----

    fun createRoom(hostName: String, hostAvatarId: Int) {
        val cleanName = hostName.trim().take(30).ifBlank { "المضيف" }
        val code = Random.nextInt(100_000, 1_000_000).toString()
        val currentState = _uiState.value

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, roomError = null) }
            val result = cloudRepository.createOnlineRoom(
                roomCode = code,
                hostName = cleanName,
                hostAvatarId = hostAvatarId,
                section = currentState.selectedSection,
                difficulty = currentState.selectedDifficulty
            )
            result.fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            isWeeklyMode = false,
                            roomCode = code,
                            isCurrentUserHost = true,
                            phase = SessionPhase.LOBBY
                        )
                    }
                    startObservingOnlineRoom(code)
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            roomError = err.localizedMessage ?: "تعذّر إنشاء الغرفة أونلاين"
                        )
                    }
                }
            )
        }
    }

    fun joinRoomWithCode(roomCodeInput: String, playerName: String, avatarId: Int) {
        val code = roomCodeInput.filter { it.isDigit() }.take(6)
        if (code.length != 6) {
            _uiState.update { it.copy(roomError = "يرجى إدخال رمز غرفة مكوّن من 6 أرقام.") }
            return
        }
        val cleanName = playerName.trim().take(30).ifBlank { "مشارك" }

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, roomError = null) }
            val result = cloudRepository.joinOnlineRoom(code, cleanName, avatarId)
            result.fold(
                onSuccess = { snapshot ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            isWeeklyMode = false,
                            roomCode = code,
                            isCurrentUserHost = (snapshot.hostUid == currentUserId)
                        )
                    }
                    applyOnlineRoomSnapshot(snapshot)
                    startObservingOnlineRoom(code)
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            roomError = err.localizedMessage ?: "تعذّر الانضمام إلى الغرفة"
                        )
                    }
                }
            )
        }
    }

    fun reconnectLastRoom() {
        val state = _uiState.value
        if (state.lastRoomCode.length != 6) return
        joinRoomWithCode(
            roomCodeInput = state.lastRoomCode,
            playerName = state.defaultDisplayName.ifBlank { "مشارك" },
            avatarId = state.savedAvatarId
        )
    }

    private fun startObservingOnlineRoom(roomCode: String) {
        roomObserverJob?.cancel()
        hostAutoRevealQuestionIdx = -1
        localTimerQuestionKey = ""

        roomObserverJob = viewModelScope.launch {
            cloudRepository.observeOnlineRoom(roomCode)
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    val root = fsError ?: error
                    Log.w(TAG, "Online room observer error", root)
                    _uiState.update {
                        it.copy(roomError = "انقطع الاتصال بالغرفة: ${root.localizedMessage ?: ""}")
                    }
                }
                .collect { snapshot ->
                    if (snapshot == null) {
                        exitToHome()
                        _uiState.update { it.copy(roomError = "تم إغلاق الغرفة من قِبل المضيف.") }
                    } else {
                        applyOnlineRoomSnapshot(snapshot)
                    }
                }
        }
    }

    private fun applyOnlineRoomSnapshot(snapshot: OnlineRoomSnapshot) {
        latestRoomSnapshot = snapshot
        val isHost = snapshot.hostUid == currentUserId
        val uiPlayers = snapshot.players.values.map { entry ->
            Player(
                id = entry.uid,
                name = entry.name,
                avatarId = entry.avatarId,
                isHost = entry.isHost,
                score = entry.score,
                correctCount = entry.correctCount,
                streak = entry.streak
            )
        }

        val myEntry = snapshot.players[currentUserId]
        val myAnswered = myEntry != null && myEntry.lastAnsweredQuestion == snapshot.currentQuestionIndex
        val answeredCount = snapshot.players.values.count {
            it.lastAnsweredQuestion == snapshot.currentQuestionIndex
        }

        when (snapshot.status) {
            OnlineRoomStatus.LOBBY -> {
                timerJob?.cancel()
                localTimerQuestionKey = ""
                _uiState.update {
                    it.copy(
                        phase = SessionPhase.LOBBY,
                        isCurrentUserHost = isHost,
                        roomCode = snapshot.roomCode,
                        selectedSection = snapshot.section,
                        selectedDifficulty = snapshot.difficulty,
                        players = uiPlayers,
                        activeQuestion = null,
                        revealedQuestion = null,
                        hasCurrentUserAnswered = false,
                        selectedOptionForCurrentTurn = null,
                        answeredCountForCurrentQuestion = 0
                    )
                }
            }

            OnlineRoomStatus.ACTIVE -> {
                val activeUi = ActiveQuestionUi(
                    questionNumber = snapshot.currentQuestionIndex + 1,
                    totalQuestions = snapshot.totalQuestions,
                    key = snapshot.questionKey,
                    text = snapshot.questionText,
                    categoryAr = snapshot.questionCategoryAr,
                    topicAr = snapshot.questionTopicAr,
                    levelAr = snapshot.questionLevelAr,
                    options = snapshot.options
                )

                val timerKey = "${snapshot.roomCode}_${snapshot.currentQuestionIndex}_${snapshot.questionStartedAtMs}"
                if (localTimerQuestionKey != timerKey) {
                    localTimerQuestionKey = timerKey
                    startSyncedQuestionTimer(snapshot.questionStartedAtMs, isHost, snapshot.currentQuestionIndex)
                }

                _uiState.update {
                    it.copy(
                        phase = SessionPhase.QUESTION_ACTIVE,
                        isCurrentUserHost = isHost,
                        roomCode = snapshot.roomCode,
                        selectedSection = snapshot.section,
                        selectedDifficulty = snapshot.difficulty,
                        players = uiPlayers,
                        currentQuestionIndex = snapshot.currentQuestionIndex,
                        activeQuestion = activeUi,
                        revealedQuestion = null,
                        answeredCountForCurrentQuestion = answeredCount,
                        hasCurrentUserAnswered = myAnswered,
                        selectedOptionForCurrentTurn = if (myAnswered) myEntry?.lastAnswerIndex else null
                    )
                }

                // If Host and ALL connected players have locked their answer, immediately transition to REVEAL!
                if (isHost && snapshot.players.isNotEmpty() && answeredCount >= snapshot.players.size) {
                    triggerHostRevealIfNeeded(snapshot.currentQuestionIndex)
                }
            }

            OnlineRoomStatus.REVEAL -> {
                timerJob?.cancel()
                val outcomes = snapshot.players.values.map { entry ->
                    val answeredThis = entry.lastAnsweredQuestion == snapshot.currentQuestionIndex
                    val selectedIdx = if (answeredThis) entry.lastAnswerIndex else null
                    val correct = answeredThis && entry.lastAnswerIndex == snapshot.correctIndex
                    val estSpeed = if (correct) {
                        ((entry.lastRemainingMs.toFloat() / 12_000f) * 500f).roundToInt().coerceIn(0, 500)
                    } else {
                        0
                    }
                    val points = if (entry.scoredQuestionIndex == snapshot.currentQuestionIndex) {
                        entry.lastPointsEarned
                    } else if (correct) {
                        500 + estSpeed
                    } else {
                        0
                    }
                    PlayerQuestionOutcome(
                        playerId = entry.uid,
                        playerName = entry.name,
                        avatarId = entry.avatarId,
                        selectedIndex = selectedIdx,
                        isCorrect = correct,
                        pointsEarned = points,
                        speedBonus = if (entry.scoredQuestionIndex == snapshot.currentQuestionIndex) entry.lastSpeedBonus else estSpeed
                    )
                }

                val revealedUi = RevealedQuestionUi(
                    questionNumber = snapshot.currentQuestionIndex + 1,
                    totalQuestions = snapshot.totalQuestions,
                    key = snapshot.questionKey,
                    text = snapshot.questionText,
                    options = snapshot.options,
                    correctIndex = snapshot.correctIndex,
                    correctText = snapshot.options.getOrElse(snapshot.correctIndex) { "" },
                    sourceLink = snapshot.sourceLink,
                    quickFact = snapshot.quickFact,
                    playerOutcomes = outcomes
                )

                _uiState.update {
                    it.copy(
                        phase = SessionPhase.QUESTION_REVEAL,
                        isCurrentUserHost = isHost,
                        roomCode = snapshot.roomCode,
                        players = uiPlayers,
                        currentQuestionIndex = snapshot.currentQuestionIndex,
                        revealedQuestion = revealedUi,
                        hasCurrentUserAnswered = myAnswered,
                        selectedOptionForCurrentTurn = if (myAnswered) myEntry?.lastAnswerIndex else null
                    )
                }

                // Each device scores its own locked answer idempotently into players[currentUserId]
                if (myEntry != null &&
                    snapshot.correctIndex >= 0 &&
                    myEntry.scoredQuestionIndex < snapshot.currentQuestionIndex
                ) {
                    viewModelScope.launch {
                        cloudRepository.recordOnlineQuestionScore(
                            roomCode = snapshot.roomCode,
                            currentEntry = myEntry,
                            questionIndex = snapshot.currentQuestionIndex,
                            correctIndex = snapshot.correctIndex
                        )
                    }
                }
            }

            OnlineRoomStatus.PODIUM -> {
                timerJob?.cancel()
                _uiState.update {
                    it.copy(
                        phase = SessionPhase.PODIUM,
                        isCurrentUserHost = isHost,
                        roomCode = snapshot.roomCode,
                        players = uiPlayers,
                        activeQuestion = null
                    )
                }
            }
        }
    }

    private fun startSyncedQuestionTimer(startedAtMs: Long, isHost: Boolean, questionIndex: Int) {
        timerJob?.cancel()
        val duration = MajlisUiState.QUESTION_DURATION_MS
        val effectiveStart = if (startedAtMs > 0L) startedAtMs else System.currentTimeMillis()

        timerJob = viewModelScope.launch {
            while (true) {
                val now = System.currentTimeMillis()
                val elapsed = (now - effectiveStart).coerceAtLeast(0L)
                val remaining = (duration - elapsed).coerceAtLeast(0L)
                _uiState.update { it.copy(remainingMillis = remaining) }
                if (remaining <= 0L) {
                    if (isHost) {
                        triggerHostRevealIfNeeded(questionIndex)
                    }
                    break
                }
                delay(100L)
            }
        }
    }

    private fun triggerHostRevealIfNeeded(questionIndex: Int) {
        if (hostAutoRevealQuestionIdx == questionIndex) return
        val room = latestRoomSnapshot ?: return
        if (room.hostUid != currentUserId || room.status != OnlineRoomStatus.ACTIVE) return
        val prepared = preparedQuestions.getOrNull(questionIndex) ?: return

        hostAutoRevealQuestionIdx = questionIndex
        viewModelScope.launch {
            cloudRepository.publishQuestionReveal(room.roomCode, prepared)
        }
    }

    fun selectSection(section: MajlisSection) {
        val state = _uiState.value
        _uiState.update { it.copy(selectedSection = section) }
        if (state.phase == SessionPhase.LOBBY && state.isCurrentUserHost && !state.isWeeklyMode) {
            viewModelScope.launch {
                cloudRepository.updateLobbySettings(state.roomCode, section, state.selectedDifficulty)
            }
        }
    }

    fun selectDifficulty(difficulty: DifficultyLevel) {
        val state = _uiState.value
        _uiState.update { it.copy(selectedDifficulty = difficulty) }
        if (state.phase == SessionPhase.LOBBY && state.isCurrentUserHost && !state.isWeeklyMode) {
            viewModelScope.launch {
                cloudRepository.updateLobbySettings(state.roomCode, state.selectedSection, difficulty)
            }
        }
    }

    fun startLobbyRound() {
        val state = _uiState.value
        if (!state.isCurrentUserHost) return

        val questions = repository.generateRound(
            section = state.selectedSection,
            difficulty = state.selectedDifficulty,
            count = MajlisUiState.QUESTIONS_PER_ROUND
        )
        if (questions.isEmpty()) return

        preparedQuestions = questions
        hostAutoRevealQuestionIdx = -1
        viewModelScope.launch {
            cloudRepository.publishActiveQuestion(
                roomCode = state.roomCode,
                questionIndex = 0,
                totalQuestions = questions.size,
                question = questions[0]
            )
        }
    }

    fun submitAnswer(optionIndex: Int) {
        val state = _uiState.value
        if (state.phase != SessionPhase.QUESTION_ACTIVE) return

        if (state.isWeeklyMode) {
            submitWeeklyAnswer(optionIndex)
            return
        }

        if (state.hasCurrentUserAnswered) return
        val room = latestRoomSnapshot ?: return
        val myEntry = room.players[currentUserId] ?: return

        _uiState.update {
            it.copy(
                hasCurrentUserAnswered = true,
                selectedOptionForCurrentTurn = optionIndex
            )
        }

        viewModelScope.launch {
            cloudRepository.submitOnlineAnswer(
                roomCode = room.roomCode,
                currentEntry = myEntry,
                questionIndex = room.currentQuestionIndex,
                selectedIndex = optionIndex,
                remainingMs = state.remainingMillis
            )
        }
    }

    fun advanceFromReveal() {
        val state = _uiState.value
        if (state.isWeeklyMode) {
            advanceWeeklyQuestion()
            return
        }

        if (!state.isCurrentUserHost) return
        val room = latestRoomSnapshot ?: return
        val nextIndex = room.currentQuestionIndex + 1

        viewModelScope.launch {
            if (nextIndex < preparedQuestions.size) {
                cloudRepository.publishActiveQuestion(
                    roomCode = room.roomCode,
                    questionIndex = nextIndex,
                    totalQuestions = preparedQuestions.size,
                    question = preparedQuestions[nextIndex]
                )
            } else {
                cloudRepository.publishPodium(room.roomCode)
            }
        }
    }

    fun startNewOnlineRoomFromPodium() {
        val state = _uiState.value
        val name = state.currentUserPlayer?.name ?: state.defaultDisplayName
        val avatar = state.currentUserPlayer?.avatarId ?: state.savedAvatarId
        roomObserverJob?.cancel()
        latestRoomSnapshot = null
        createRoom(name, avatar)
    }

    // ---- CLOUD WEEKLY / RAMADAN CHALLENGE FLOW ----

    fun updateFamilyCode(newCode: String) {
        val cleaned = newCode.trim().uppercase().replace(Regex("[^A-Z0-9-]"), "")
        if (cleaned.length !in 4..16) {
            _uiState.update { it.copy(weeklyError = "رمز العائلة يجب أن يكون بين 4 و16 حرفاً أو رقماً بالإنجليزية.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(weeklyError = null) }
            weeklyStorage.setFamilyCode(cleaned)
            cloudRepository.updateUserProfile(familyCode = cleaned)
            val periodKey = _uiState.value.periodInfo?.periodKey ?: return@launch
            _uiState.update { it.copy(familyCode = cleaned) }
            startObservingWeeklyLeaderboard(cleaned, periodKey)
        }
    }

    fun startWeeklyChallenge(playerName: String, avatarId: Int) {
        val cleanName = playerName.trim().take(30)
        if (cleanName.isEmpty()) {
            _uiState.update { it.copy(weeklyError = "يرجى كتابة اسمك أولاً") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, weeklyError = null) }
            val state = _uiState.value
            val period = state.periodInfo ?: weeklyStorage.currentPeriod()
            val familyCode = state.familyCode.ifBlank { weeklyStorage.ensureFamilyCode() }

            val attemptedResult = cloudRepository.hasSubmittedWeeklyAttempt(familyCode, period.periodKey)
            if (attemptedResult.getOrNull() == true) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        weeklyError = "لقد شاركت بالفعل في تحدي هذه الدورة — لكل عضو محاولة واحدة فقط."
                    )
                }
                return@launch
            }

            val questions = repository.generateWeeklyChallengeRound(
                periodKey = period.periodKey,
                count = MajlisUiState.QUESTIONS_PER_ROUND
            )
            if (questions.isEmpty()) {
                _uiState.update { it.copy(isBusy = false) }
                return@launch
            }

            preparedQuestions = questions
            val challenger = Player(
                id = currentUserId,
                name = cleanName,
                avatarId = avatarId,
                isHost = true
            )
            lastSubmittedWeeklyEntry = challenger
            cloudRepository.updateUserProfile(displayName = cleanName, avatarId = avatarId)

            _uiState.update {
                it.copy(
                    isBusy = false,
                    isWeeklyMode = true,
                    isCurrentUserHost = true,
                    roomCode = familyCode,
                    players = listOf(challenger),
                    currentQuestionIndex = 0,
                    revealedQuestion = null,
                    weeklyError = null
                )
            }
            beginWeeklyQuestion(0)
        }
    }

    private fun beginWeeklyQuestion(idx: Int) {
        val prepared = preparedQuestions.getOrNull(idx) ?: return
        val activeUi = ActiveQuestionUi(
            questionNumber = idx + 1,
            totalQuestions = preparedQuestions.size,
            key = prepared.key,
            text = prepared.text,
            categoryAr = prepared.categoryAr,
            topicAr = prepared.topicAr,
            levelAr = prepared.levelAr,
            options = prepared.shuffledOptions
        )
        _uiState.update {
            it.copy(
                phase = SessionPhase.QUESTION_ACTIVE,
                currentQuestionIndex = idx,
                activeQuestion = activeUi,
                revealedQuestion = null,
                hasCurrentUserAnswered = false,
                selectedOptionForCurrentTurn = null,
                remainingMillis = MajlisUiState.QUESTION_DURATION_MS
            )
        }
        timerJob?.cancel()
        val start = System.currentTimeMillis()
        timerJob = viewModelScope.launch {
            while (true) {
                val rem = (MajlisUiState.QUESTION_DURATION_MS - (System.currentTimeMillis() - start)).coerceAtLeast(0L)
                _uiState.update { it.copy(remainingMillis = rem) }
                if (rem <= 0L) {
                    finalizeWeeklyQuestion(selectedIndex = null, remainingMs = 0L)
                    break
                }
                delay(100L)
            }
        }
    }

    private fun submitWeeklyAnswer(optionIndex: Int) {
        val state = _uiState.value
        if (state.hasCurrentUserAnswered) return
        timerJob?.cancel()
        finalizeWeeklyQuestion(selectedIndex = optionIndex, remainingMs = state.remainingMillis)
    }

    private fun finalizeWeeklyQuestion(selectedIndex: Int?, remainingMs: Long) {
        val state = _uiState.value
        val prepared = preparedQuestions.getOrNull(state.currentQuestionIndex) ?: return
        val player = state.players.firstOrNull() ?: return

        val isCorrect = selectedIndex != null && selectedIndex == prepared.correctIndex
        val speedBonus = if (isCorrect) {
            ((remainingMs.toFloat() / 12_000f) * 500f).roundToInt().coerceIn(0, 500)
        } else {
            0
        }
        val earned = if (isCorrect) 500 + speedBonus else 0
        val updatedPlayer = player.copy(
            score = player.score + earned,
            correctCount = player.correctCount + if (isCorrect) 1 else 0,
            streak = if (isCorrect) player.streak + 1 else 0
        )
        lastSubmittedWeeklyEntry = updatedPlayer

        val outcome = PlayerQuestionOutcome(
            playerId = updatedPlayer.id,
            playerName = updatedPlayer.name,
            avatarId = updatedPlayer.avatarId,
            selectedIndex = selectedIndex,
            isCorrect = isCorrect,
            pointsEarned = earned,
            speedBonus = speedBonus
        )

        val revealedUi = RevealedQuestionUi(
            questionNumber = state.currentQuestionIndex + 1,
            totalQuestions = preparedQuestions.size,
            key = prepared.key,
            text = prepared.text,
            options = prepared.shuffledOptions,
            correctIndex = prepared.correctIndex,
            correctText = prepared.shuffledOptions.getOrElse(prepared.correctIndex) { "" },
            sourceLink = prepared.sourceLink,
            quickFact = prepared.quickFact,
            playerOutcomes = listOf(outcome)
        )

        _uiState.update {
            it.copy(
                phase = SessionPhase.QUESTION_REVEAL,
                players = listOf(updatedPlayer),
                hasCurrentUserAnswered = true,
                selectedOptionForCurrentTurn = selectedIndex,
                revealedQuestion = revealedUi
            )
        }
    }

    private fun advanceWeeklyQuestion() {
        val next = _uiState.value.currentQuestionIndex + 1
        if (next < preparedQuestions.size) {
            beginWeeklyQuestion(next)
        } else {
            val state = _uiState.value
            val player = lastSubmittedWeeklyEntry ?: state.players.firstOrNull()
            val period = state.periodInfo
            if (player != null && period != null) {
                viewModelScope.launch {
                    val res = cloudRepository.submitWeeklyAttempt(
                        familyCode = state.familyCode,
                        periodKey = period.periodKey,
                        playerName = player.name,
                        avatarId = player.avatarId,
                        score = player.score,
                        correctCount = player.correctCount,
                        totalQuestions = preparedQuestions.size
                    )
                    if (res.isFailure) {
                        _uiState.update {
                            it.copy(weeklyError = res.exceptionOrNull()?.localizedMessage)
                        }
                    }
                }
            }
            _uiState.update {
                it.copy(
                    phase = SessionPhase.PODIUM,
                    activeQuestion = null
                )
            }
        }
    }

    fun exitToHome() {
        timerJob?.cancel()
        roomObserverJob?.cancel()
        latestRoomSnapshot = null
        localTimerQuestionKey = ""
        _uiState.update {
            it.copy(
                phase = SessionPhase.IDLE,
                isWeeklyMode = false,
                activeQuestion = null,
                revealedQuestion = null,
                hasCurrentUserAnswered = false,
                selectedOptionForCurrentTurn = null,
                roomError = null,
                weeklyError = null
            )
        }
    }

    fun prepareForSignOut() {
        timerJob?.cancel()
        roomObserverJob?.cancel()
        profileJob?.cancel()
        weeklyObserverJob?.cancel()
    }

    override fun onCleared() {
        prepareForSignOut()
        super.onCleared()
    }

    private companion object {
        const val TAG = "MajlisVM"
    }
}
