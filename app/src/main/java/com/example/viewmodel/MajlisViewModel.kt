package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ActiveQuestionUi
import com.example.data.ChallengePeriodInfo
import com.example.data.DatabaseStats
import com.example.data.DifficultyLevel
import com.example.data.MajlisSection
import com.example.data.Player
import com.example.data.PlayerQuestionOutcome
import com.example.data.PreparedQuestion
import com.example.data.QuizRepository
import com.example.data.RevealedQuestionUi
import com.example.data.WeeklyEntry
import com.example.data.WeeklyStorage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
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
    HANDOFF,
    QUESTION_REVEAL,
    PODIUM
}

data class MajlisUiState(
    val isLoadingDb: Boolean = true,
    val dbError: String? = null,
    val stats: DatabaseStats? = null,
    val activeTab: AppTab = AppTab.MAJLIS,

    // Room & Gameplay
    val phase: SessionPhase = SessionPhase.IDLE,
    val isWeeklyMode: Boolean = false,
    val roomCode: String = "",
    val selectedSection: MajlisSection = MajlisSection.SIRAH,
    val selectedDifficulty: DifficultyLevel = DifficultyLevel.EASY,
    val players: List<Player> = emptyList(),
    val currentQuestionIndex: Int = 0,
    val currentTurnPlayerIndex: Int = 0,
    val activeQuestion: ActiveQuestionUi? = null,
    val revealedQuestion: RevealedQuestionUi? = null,
    val remainingMillis: Long = QUESTION_DURATION_MS,
    val questionDurationMillis: Long = QUESTION_DURATION_MS,
    val selectedOptionForCurrentTurn: Int? = null,

    // Weekly / Ramadan Challenge
    val periodInfo: ChallengePeriodInfo? = null,
    val familyCode: String = "",
    val weeklyEntries: List<WeeklyEntry> = emptyList(),
    val weeklyError: String? = null
) {
    val currentTurnPlayer: Player?
        get() = players.getOrNull(currentTurnPlayerIndex)

    val sortedPlayers: List<Player>
        get() = players.sortedWith(
            compareByDescending<Player> { it.score }
                .thenByDescending { it.correctCount }
                .thenBy { it.name }
        )

    val currentPeriodLeaderboard: List<WeeklyEntry>
        get() {
            val code = familyCode.trim()
            val period = periodInfo?.periodKey ?: return emptyList()
            return weeklyEntries
                .filter { it.familyCode.equals(code, ignoreCase = true) && it.periodKey == period }
                .sortedWith(
                    compareByDescending<WeeklyEntry> { it.score }
                        .thenByDescending { it.correctCount }
                        .thenBy { it.completedAtMillis }
                )
        }

    companion object {
        const val QUESTION_DURATION_MS = 12_000L
        const val QUESTIONS_PER_ROUND = 5
    }
}

class MajlisViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = QuizRepository(application.applicationContext)
    private val weeklyStorage = WeeklyStorage(application.applicationContext)

    private val _uiState = MutableStateFlow(MajlisUiState())
    val uiState: StateFlow<MajlisUiState> = _uiState.asStateFlow()

    // Kept strictly inside ViewModel (never leaked to active UI before reveal)
    private var preparedQuestions: List<PreparedQuestion> = emptyList()
    private val currentQuestionOutcomes = mutableListOf<PlayerQuestionOutcome>()
    private var timerJob: Job? = null

    init {
        loadDatabase()
        observeWeeklyData()
    }

    private fun loadDatabase() {
        viewModelScope.launch {
            try {
                val stats = repository.loadIfNeeded()
                val period = weeklyStorage.currentPeriod()
                val code = weeklyStorage.ensureFamilyCode()
                _uiState.update {
                    it.copy(
                        isLoadingDb = false,
                        dbError = null,
                        stats = stats,
                        periodInfo = period,
                        familyCode = code
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoadingDb = false,
                        dbError = e.localizedMessage ?: "تعذّر تحميل ملف الأسئلة"
                    )
                }
            }
        }
    }

    private fun observeWeeklyData() {
        viewModelScope.launch {
            weeklyStorage.familyCodeFlow.collect { code ->
                if (code.isNotBlank()) {
                    _uiState.update { it.copy(familyCode = code) }
                }
            }
        }
        viewModelScope.launch {
            weeklyStorage.entriesFlow.collect { entries ->
                _uiState.update { it.copy(weeklyEntries = entries) }
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab, weeklyError = null) }
    }

    fun createRoom(hostName: String, hostAvatarId: Int) {
        val cleanName = hostName.trim().ifBlank { "المضيف" }
        val code = Random.nextInt(100_000, 1_000_000).toString()
        val host = Player(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            avatarId = hostAvatarId,
            isHost = true
        )
        timerJob?.cancel()
        _uiState.update {
            it.copy(
                phase = SessionPhase.LOBBY,
                isWeeklyMode = false,
                roomCode = code,
                players = listOf(host),
                currentQuestionIndex = 0,
                activeQuestion = null,
                revealedQuestion = null,
                weeklyError = null
            )
        }
    }

    fun joinRoomWithCode(roomCodeInput: String, playerName: String, avatarId: Int) {
        val digits = roomCodeInput.filter { it.isDigit() }.take(6)
        val validCode = if (digits.length == 6) digits else Random.nextInt(100_000, 1_000_000).toString()
        val cleanName = playerName.trim().ifBlank { "مشارك" }
        val player = Player(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            avatarId = avatarId,
            isHost = true
        )
        timerJob?.cancel()
        _uiState.update {
            it.copy(
                phase = SessionPhase.LOBBY,
                isWeeklyMode = false,
                roomCode = validCode,
                players = listOf(player),
                currentQuestionIndex = 0,
                activeQuestion = null,
                revealedQuestion = null
            )
        }
    }

    fun addLobbyPlayer(name: String, avatarId: Int) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        _uiState.update { state ->
            if (state.players.size >= 8) return@update state
            val player = Player(
                id = UUID.randomUUID().toString(),
                name = clean,
                avatarId = avatarId,
                isHost = false
            )
            state.copy(players = state.players + player)
        }
    }

    fun removeLobbyPlayer(playerId: String) {
        _uiState.update { state ->
            if (state.players.size <= 1) return@update state
            val updated = state.players.filterNot { it.id == playerId }
            // Ensure first player remains host if host was removed
            val withHost = if (updated.none { it.isHost } && updated.isNotEmpty()) {
                updated.mapIndexed { idx, p -> if (idx == 0) p.copy(isHost = true) else p }
            } else {
                updated
            }
            state.copy(players = withHost)
        }
    }

    fun selectSection(section: MajlisSection) {
        _uiState.update { it.copy(selectedSection = section) }
    }

    fun selectDifficulty(difficulty: DifficultyLevel) {
        _uiState.update { it.copy(selectedDifficulty = difficulty) }
    }

    fun startLobbyRound() {
        val state = _uiState.value
        if (state.players.isEmpty()) return

        val questions = repository.generateRound(
            section = state.selectedSection,
            difficulty = state.selectedDifficulty,
            count = MajlisUiState.QUESTIONS_PER_ROUND
        )
        if (questions.isEmpty()) return

        preparedQuestions = questions
        val resetPlayers = state.players.map {
            it.copy(score = 0, correctCount = 0, streak = 0)
        }
        _uiState.update {
            it.copy(
                players = resetPlayers,
                currentQuestionIndex = 0,
                currentTurnPlayerIndex = 0,
                revealedQuestion = null,
                isWeeklyMode = false
            )
        }
        beginQuestion(0)
    }

    fun updateFamilyCode(newCode: String) {
        viewModelScope.launch {
            weeklyStorage.setFamilyCode(newCode)
            _uiState.update { it.copy(weeklyError = null) }
        }
    }

    fun startWeeklyChallenge(playerName: String, avatarId: Int) {
        val cleanName = playerName.trim()
        if (cleanName.isEmpty()) {
            _uiState.update { it.copy(weeklyError = "يرجى كتابة اسم العضو أولاً") }
            return
        }
        viewModelScope.launch {
            val state = _uiState.value
            val period = state.periodInfo ?: weeklyStorage.currentPeriod()
            val code = state.familyCode.ifBlank { weeklyStorage.ensureFamilyCode() }

            if (weeklyStorage.hasAttempted(code, period.periodKey, cleanName)) {
                _uiState.update {
                    it.copy(weeklyError = "شارك «$cleanName» بالفعل في هذه الدورة — لكل عضو محاولة واحدة فقط.")
                }
                return@launch
            }

            val questions = repository.generateWeeklyChallengeRound(
                periodKey = period.periodKey,
                count = MajlisUiState.QUESTIONS_PER_ROUND
            )
            if (questions.isEmpty()) return@launch

            preparedQuestions = questions
            val challenger = Player(
                id = UUID.randomUUID().toString(),
                name = cleanName,
                avatarId = avatarId,
                isHost = true
            )
            _uiState.update {
                it.copy(
                    isWeeklyMode = true,
                    roomCode = code,
                    players = listOf(challenger),
                    currentQuestionIndex = 0,
                    currentTurnPlayerIndex = 0,
                    revealedQuestion = null,
                    weeklyError = null
                )
            }
            beginQuestion(0)
        }
    }

    private fun beginQuestion(questionIdx: Int) {
        val prepared = preparedQuestions.getOrNull(questionIdx) ?: return
        currentQuestionOutcomes.clear()

        val activeUi = ActiveQuestionUi(
            questionNumber = questionIdx + 1,
            totalQuestions = preparedQuestions.size,
            key = prepared.key,
            text = prepared.text,
            categoryAr = prepared.categoryAr,
            topicAr = prepared.topicAr,
            levelAr = prepared.levelAr,
            options = prepared.shuffledOptions
        )

        val multiPlayer = _uiState.value.players.size > 1
        _uiState.update {
            it.copy(
                currentQuestionIndex = questionIdx,
                currentTurnPlayerIndex = 0,
                activeQuestion = activeUi,
                revealedQuestion = null,
                selectedOptionForCurrentTurn = null,
                remainingMillis = MajlisUiState.QUESTION_DURATION_MS,
                phase = if (multiPlayer) SessionPhase.HANDOFF else SessionPhase.QUESTION_ACTIVE
            )
        }

        if (!multiPlayer) {
            startQuestionTimer()
        }
    }

    fun confirmPlayerTurnReady() {
        if (_uiState.value.phase != SessionPhase.HANDOFF) return
        _uiState.update {
            it.copy(
                phase = SessionPhase.QUESTION_ACTIVE,
                selectedOptionForCurrentTurn = null,
                remainingMillis = MajlisUiState.QUESTION_DURATION_MS
            )
        }
        startQuestionTimer()
    }

    private fun startQuestionTimer() {
        timerJob?.cancel()
        val duration = MajlisUiState.QUESTION_DURATION_MS
        timerJob = viewModelScope.launch {
            val start = System.currentTimeMillis()
            while (true) {
                val elapsed = System.currentTimeMillis() - start
                val remaining = (duration - elapsed).coerceAtLeast(0L)
                _uiState.update { it.copy(remainingMillis = remaining) }
                if (remaining <= 0L) {
                    onTimeExpiredForCurrentTurn()
                    break
                }
                delay(100L)
            }
        }
    }

    fun submitAnswer(optionIndex: Int) {
        val state = _uiState.value
        if (state.phase != SessionPhase.QUESTION_ACTIVE) return
        if (state.selectedOptionForCurrentTurn != null) return

        timerJob?.cancel()
        recordTurnOutcome(selectedIndex = optionIndex, remainingMillis = state.remainingMillis)
    }

    private fun onTimeExpiredForCurrentTurn() {
        val state = _uiState.value
        if (state.phase != SessionPhase.QUESTION_ACTIVE) return
        recordTurnOutcome(selectedIndex = null, remainingMillis = 0L)
    }

    private fun recordTurnOutcome(selectedIndex: Int?, remainingMillis: Long) {
        val state = _uiState.value
        val prepared = preparedQuestions.getOrNull(state.currentQuestionIndex) ?: return
        val player = state.currentTurnPlayer ?: return

        val isCorrect = selectedIndex != null && selectedIndex == prepared.correctIndex
        val basePoints = if (isCorrect) 500 else 0
        val speedBonus = if (isCorrect) {
            ((remainingMillis.toFloat() / MajlisUiState.QUESTION_DURATION_MS.toFloat()) * 500f)
                .roundToInt()
                .coerceIn(0, 500)
        } else {
            0
        }
        val totalEarned = basePoints + speedBonus

        currentQuestionOutcomes.add(
            PlayerQuestionOutcome(
                playerId = player.id,
                playerName = player.name,
                avatarId = player.avatarId,
                selectedIndex = selectedIndex,
                isCorrect = isCorrect,
                pointsEarned = totalEarned,
                speedBonus = speedBonus
            )
        )

        val updatedPlayers = state.players.map { p ->
            if (p.id == player.id) {
                p.copy(
                    score = p.score + totalEarned,
                    correctCount = p.correctCount + if (isCorrect) 1 else 0,
                    streak = if (isCorrect) p.streak + 1 else 0
                )
            } else {
                p
            }
        }

        val nextPlayerIdx = state.currentTurnPlayerIndex + 1
        if (nextPlayerIdx < updatedPlayers.size) {
            _uiState.update {
                it.copy(
                    players = updatedPlayers,
                    currentTurnPlayerIndex = nextPlayerIdx,
                    selectedOptionForCurrentTurn = null,
                    remainingMillis = MajlisUiState.QUESTION_DURATION_MS,
                    phase = SessionPhase.HANDOFF
                )
            }
        } else {
            val revealed = RevealedQuestionUi(
                questionNumber = state.currentQuestionIndex + 1,
                totalQuestions = preparedQuestions.size,
                key = prepared.key,
                text = prepared.text,
                options = prepared.shuffledOptions,
                correctIndex = prepared.correctIndex,
                correctText = prepared.shuffledOptions.getOrElse(prepared.correctIndex) { "" },
                sourceLink = prepared.sourceLink,
                quickFact = prepared.quickFact,
                playerOutcomes = currentQuestionOutcomes.toList()
            )
            _uiState.update {
                it.copy(
                    players = updatedPlayers,
                    selectedOptionForCurrentTurn = selectedIndex,
                    revealedQuestion = revealed,
                    phase = SessionPhase.QUESTION_REVEAL
                )
            }
        }
    }

    fun advanceFromReveal() {
        val state = _uiState.value
        val nextIndex = state.currentQuestionIndex + 1
        if (nextIndex < preparedQuestions.size) {
            beginQuestion(nextIndex)
        } else {
            finishRound()
        }
    }

    private fun finishRound() {
        timerJob?.cancel()
        val state = _uiState.value
        if (state.isWeeklyMode) {
            val player = state.players.firstOrNull()
            val period = state.periodInfo
            if (player != null && period != null) {
                viewModelScope.launch {
                    weeklyStorage.recordEntry(
                        WeeklyEntry(
                            familyCode = state.familyCode,
                            periodKey = period.periodKey,
                            playerName = player.name,
                            avatarId = player.avatarId,
                            score = player.score,
                            correctCount = player.correctCount,
                            totalQuestions = preparedQuestions.size,
                            completedAtMillis = System.currentTimeMillis()
                        )
                    )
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

    fun playAnotherRoundInRoom() {
        val state = _uiState.value
        if (state.isWeeklyMode) {
            exitToHome()
        } else {
            _uiState.update {
                it.copy(
                    phase = SessionPhase.LOBBY,
                    activeQuestion = null,
                    revealedQuestion = null
                )
            }
        }
    }

    fun exitToHome() {
        timerJob?.cancel()
        _uiState.update {
            it.copy(
                phase = SessionPhase.IDLE,
                activeQuestion = null,
                revealedQuestion = null,
                weeklyError = null
            )
        }
    }

    override fun onCleared() {
        timerJob?.cancel()
        super.onCleared()
    }
}
