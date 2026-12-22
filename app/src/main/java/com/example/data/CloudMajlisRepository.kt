package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlin.math.roundToInt
import kotlin.random.Random

data class UserProfileData(
    val userId: String,
    val displayName: String,
    val avatarId: Int,
    val familyCode: String,
    val lastRoomCode: String
)

data class OnlinePlayerEntry(
    val uid: String,
    val name: String,
    val avatarId: Int,
    val isHost: Boolean,
    val score: Int = 0,
    val correctCount: Int = 0,
    val streak: Int = 0,
    val lastAnsweredQuestion: Int = -1,
    val lastAnswerIndex: Int = -1,
    val lastRemainingMs: Int = 0,
    val scoredQuestionIndex: Int = -1,
    val lastPointsEarned: Int = 0,
    val lastSpeedBonus: Int = 0
) {
    fun toFirestoreMap(): Map<String, Any> = mapOf(
        "uid" to uid,
        "name" to name.trim().take(30).ifBlank { "مشارك" },
        "avatarId" to avatarId.coerceIn(0, 9),
        "hostFlag" to isHost,
        "score" to score.coerceIn(0, 20_000),
        "correctCount" to correctCount.coerceIn(0, 20),
        "streak" to streak.coerceIn(0, 20),
        "lastAnsweredQuestion" to lastAnsweredQuestion.coerceIn(-1, 20),
        "lastAnswerIndex" to lastAnswerIndex.coerceIn(-1, 3),
        "lastRemainingMs" to lastRemainingMs.coerceIn(0, 12_000),
        "scoredQuestionIndex" to scoredQuestionIndex.coerceIn(-1, 20),
        "lastPointsEarned" to lastPointsEarned.coerceIn(0, 1_000),
        "lastSpeedBonus" to lastSpeedBonus.coerceIn(0, 500)
    )

    companion object {
        fun fromMap(map: Map<*, *>): OnlinePlayerEntry = OnlinePlayerEntry(
            uid = map["uid"] as? String ?: "",
            name = map["name"] as? String ?: "مشارك",
            avatarId = (map["avatarId"] as? Number)?.toInt() ?: 0,
            isHost = map["hostFlag"] as? Boolean ?: false,
            score = (map["score"] as? Number)?.toInt() ?: 0,
            correctCount = (map["correctCount"] as? Number)?.toInt() ?: 0,
            streak = (map["streak"] as? Number)?.toInt() ?: 0,
            lastAnsweredQuestion = (map["lastAnsweredQuestion"] as? Number)?.toInt() ?: -1,
            lastAnswerIndex = (map["lastAnswerIndex"] as? Number)?.toInt() ?: -1,
            lastRemainingMs = (map["lastRemainingMs"] as? Number)?.toInt() ?: 0,
            scoredQuestionIndex = (map["scoredQuestionIndex"] as? Number)?.toInt() ?: -1,
            lastPointsEarned = (map["lastPointsEarned"] as? Number)?.toInt() ?: 0,
            lastSpeedBonus = (map["lastSpeedBonus"] as? Number)?.toInt() ?: 0
        )
    }
}

enum class OnlineRoomStatus {
    LOBBY,
    ACTIVE,
    REVEAL,
    PODIUM
}

data class OnlineRoomSnapshot(
    val roomCode: String,
    val hostUid: String,
    val section: MajlisSection,
    val difficulty: DifficultyLevel,
    val status: OnlineRoomStatus,
    val currentQuestionIndex: Int,
    val totalQuestions: Int,
    val questionStartedAtMs: Long,
    val questionKey: String,
    val questionText: String,
    val questionCategoryAr: String,
    val questionTopicAr: String,
    val questionLevelAr: String,
    val options: List<String>,
    val correctIndex: Int,
    val sourceLink: String?,
    val quickFact: String?,
    val players: Map<String, OnlinePlayerEntry>
)

class CloudMajlisRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("يجب تسجيل الدخول بحساب Google أولاً.")
    }

    private fun sanitizeFamilyCode(raw: String): String {
        val cleaned = raw.trim().uppercase().replace(Regex("[^A-Z0-9-]"), "")
        return if (cleaned.length in 4..16) cleaned else "FAM-${Random.nextInt(1000, 9999)}"
    }

    // ---- 1. User Profile (/users/{uid}) ----

    suspend fun ensureUserProfile(defaultName: String): Result<UserProfileData> {
        val uid = auth.currentUser?.uid
        val path = "users/${uid ?: "unauthenticated"}"
        return try {
            val activeUid = requireUserId()
            val ref = db.collection("users").document(activeUid)
            val snap = ref.get().await()
            if (snap.exists()) {
                val parsed = parseUserProfile(snap)
                if (parsed != null) return Result.success(parsed)
            }
            val safeName = defaultName.trim().take(30).ifBlank { "مشارك" }
            val generatedFamily = "FAM-${Random.nextInt(1000, 9999)}"
            val payload = mapOf(
                "userId" to activeUid,
                "displayName" to safeName,
                "avatarId" to 0,
                "familyCode" to generatedFamily,
                "lastRoomCode" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(
                UserProfileData(
                    userId = activeUid,
                    displayName = safeName,
                    avatarId = 0,
                    familyCode = generatedFamily,
                    lastRoomCode = ""
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeUserProfile(userId: String): Flow<UserProfileData?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user profile observation" }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snap -> if (snap.exists()) parseUserProfile(snap) else null }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    val toLog = fsError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun updateUserProfile(
        displayName: String? = null,
        avatarId: Int? = null,
        familyCode: String? = null,
        lastRoomCode: String? = null
    ): Result<Unit> {
        val uid = auth.currentUser?.uid
        val path = "users/${uid ?: "unauthenticated"}"
        return try {
            val activeUid = requireUserId()
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            if (displayName != null) {
                val safe = displayName.trim().take(30)
                if (safe.isNotEmpty()) updates["displayName"] = safe
            }
            if (avatarId != null) {
                updates["avatarId"] = avatarId.coerceIn(0, 9)
            }
            if (familyCode != null) {
                updates["familyCode"] = sanitizeFamilyCode(familyCode)
            }
            if (lastRoomCode != null) {
                val cleanRoom = lastRoomCode.filter { it.isDigit() }
                if (cleanRoom.isEmpty() || cleanRoom.length == 6) {
                    updates["lastRoomCode"] = cleanRoom
                }
            }
            db.collection("users").document(activeUid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    private fun parseUserProfile(snap: DocumentSnapshot): UserProfileData? {
        val data = snap.data ?: return null
        return UserProfileData(
            userId = data["userId"] as? String ?: snap.id,
            displayName = data["displayName"] as? String ?: "مشارك",
            avatarId = (data["avatarId"] as? Number)?.toInt() ?: 0,
            familyCode = data["familyCode"] as? String ?: "FAM-1000",
            lastRoomCode = data["lastRoomCode"] as? String ?: ""
        )
    }

    // ---- 2. Online Multiplayer Rooms (/rooms/{roomCode}) ----

    suspend fun createOnlineRoom(
        roomCode: String,
        hostName: String,
        hostAvatarId: Int,
        section: MajlisSection,
        difficulty: DifficultyLevel
    ): Result<Unit> {
        val path = "rooms/$roomCode"
        return try {
            val uid = requireUserId()
            require(roomCode.matches(Regex("^[0-9]{6}$"))) { "رمز الغرفة يجب أن يتكون من 6 أرقام" }
            val safeName = hostName.trim().take(30).ifBlank { "المضيف" }
            val hostEntry = OnlinePlayerEntry(
                uid = uid,
                name = safeName,
                avatarId = hostAvatarId.coerceIn(0, 9),
                isHost = true
            )
            val payload = mapOf(
                "roomCode" to roomCode,
                "hostUid" to uid,
                "section" to section.name,
                "difficulty" to difficulty.name,
                "status" to OnlineRoomStatus.LOBBY.name,
                "currentQuestionIndex" to 0,
                "totalQuestions" to 5,
                "questionStartedAtMs" to 0L,
                "questionKey" to "",
                "questionText" to "",
                "questionCategoryAr" to "",
                "questionTopicAr" to "",
                "questionLevelAr" to "",
                "options" to emptyList<String>(),
                "correctIndex" to -1,
                "players" to mapOf(uid to hostEntry.toFirestoreMap()),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("rooms").document(roomCode).set(payload).await()
            updateUserProfile(displayName = safeName, avatarId = hostAvatarId, lastRoomCode = roomCode)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    /**
     * Joins an existing room by 6-digit code. If this authenticated user was already in the room,
     * preserves their existing score, streak, and answered state (reconnect without losing points!).
     */
    suspend fun joinOnlineRoom(
        roomCode: String,
        playerName: String,
        avatarId: Int
    ): Result<OnlineRoomSnapshot> {
        val path = "rooms/$roomCode"
        return try {
            val uid = requireUserId()
            require(roomCode.matches(Regex("^[0-9]{6}$"))) { "يرجى إدخال رمز غرفة صحيح من 6 أرقام." }

            val ref = db.collection("rooms").document(roomCode)
            val snap = ref.get().await()
            if (!snap.exists()) {
                return Result.failure(IllegalArgumentException("لم يتم العثور على غرفة بالرمز $roomCode."))
            }
            val room = parseOnlineRoom(snap)
                ?: return Result.failure(IllegalStateException("تعذّر قراءة بيانات الغرفة."))

            val safeName = playerName.trim().take(30).ifBlank { "مشارك" }
            val existingEntry = room.players[uid]

            // If room reached PODIUM, allow viewing final podium without writing
            if (room.status == OnlineRoomStatus.PODIUM) {
                return Result.success(room)
            }

            if (existingEntry == null && room.players.size >= 12) {
                return Result.failure(IllegalStateException("الغرفة ممتلئة (الحد الأقصى 12 لاعباً)."))
            }

            val updatedEntry = if (existingEntry != null) {
                // Reconnecting: keep score, correctCount, streak, and question progress intact!
                existingEntry.copy(
                    name = safeName,
                    avatarId = avatarId.coerceIn(0, 9),
                    isHost = (uid == room.hostUid)
                )
            } else {
                OnlinePlayerEntry(
                    uid = uid,
                    name = safeName,
                    avatarId = avatarId.coerceIn(0, 9),
                    isHost = (uid == room.hostUid)
                )
            }

            ref.update(
                mapOf(
                    "players.$uid" to updatedEntry.toFirestoreMap(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            updateUserProfile(displayName = safeName, avatarId = avatarId, lastRoomCode = roomCode)

            val refreshed = ref.get().await()
            val finalRoom = parseOnlineRoom(refreshed) ?: room
            Result.success(finalRoom)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeOnlineRoom(roomCode: String): Flow<OnlineRoomSnapshot?> = flow {
        val uid = requireUserId()
        val path = "rooms/$roomCode"
        emitAll(
            db.collection("rooms").document(roomCode)
                .snapshots()
                .map { snap -> if (snap.exists()) parseOnlineRoom(snap) else null }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    val toLog = fsError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun updateLobbySettings(
        roomCode: String,
        section: MajlisSection,
        difficulty: DifficultyLevel
    ): Result<Unit> {
        val path = "rooms/$roomCode"
        return try {
            requireUserId()
            db.collection("rooms").document(roomCode).update(
                mapOf(
                    "section" to section.name,
                    "difficulty" to difficulty.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Publishes the active question WITHOUT correctIndex (-1), sourceLink, or quickFact
     * so no connected client can inspect the answer before reveal.
     */
    suspend fun publishActiveQuestion(
        roomCode: String,
        questionIndex: Int,
        totalQuestions: Int,
        question: PreparedQuestion
    ): Result<Unit> {
        val path = "rooms/$roomCode"
        return try {
            requireUserId()
            val payload = hashMapOf<String, Any?>(
                "status" to OnlineRoomStatus.ACTIVE.name,
                "currentQuestionIndex" to questionIndex,
                "totalQuestions" to totalQuestions,
                "questionStartedAtMs" to System.currentTimeMillis(),
                "questionKey" to question.key.take(120),
                "questionText" to question.text.take(800),
                "questionCategoryAr" to question.categoryAr.take(80),
                "questionTopicAr" to question.topicAr.take(120),
                "questionLevelAr" to question.levelAr.take(40),
                "options" to question.shuffledOptions.map { it.take(400) },
                "correctIndex" to -1,
                "sourceLink" to null,
                "quickFact" to null,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("rooms").document(roomCode).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun publishQuestionReveal(
        roomCode: String,
        question: PreparedQuestion
    ): Result<Unit> {
        val path = "rooms/$roomCode"
        return try {
            requireUserId()
            val payload = hashMapOf<String, Any?>(
                "status" to OnlineRoomStatus.REVEAL.name,
                "correctIndex" to question.correctIndex.coerceIn(0, 3),
                "sourceLink" to question.sourceLink?.take(500),
                "quickFact" to question.quickFact?.take(1000),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("rooms").document(roomCode).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun publishPodium(roomCode: String): Result<Unit> {
        val path = "rooms/$roomCode"
        return try {
            requireUserId()
            db.collection("rooms").document(roomCode).update(
                mapOf(
                    "status" to OnlineRoomStatus.PODIUM.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun submitOnlineAnswer(
        roomCode: String,
        currentEntry: OnlinePlayerEntry,
        questionIndex: Int,
        selectedIndex: Int,
        remainingMs: Long
    ): Result<Unit> {
        val path = "rooms/$roomCode"
        return try {
            val uid = requireUserId()
            val updated = currentEntry.copy(
                uid = uid,
                lastAnsweredQuestion = questionIndex,
                lastAnswerIndex = selectedIndex.coerceIn(0, 3),
                lastRemainingMs = remainingMs.toInt().coerceIn(0, 12_000)
            )
            db.collection("rooms").document(roomCode).update(
                mapOf(
                    "players.$uid" to updated.toFirestoreMap(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordOnlineQuestionScore(
        roomCode: String,
        currentEntry: OnlinePlayerEntry,
        questionIndex: Int,
        correctIndex: Int
    ): Result<Unit> {
        if (currentEntry.scoredQuestionIndex >= questionIndex) return Result.success(Unit)
        val path = "rooms/$roomCode"
        return try {
            val uid = requireUserId()
            val answeredThisQ = currentEntry.lastAnsweredQuestion == questionIndex
            val isCorrect = answeredThisQ && currentEntry.lastAnswerIndex == correctIndex
            val speedBonus = if (isCorrect) {
                ((currentEntry.lastRemainingMs.toFloat() / 12_000f) * 500f)
                    .roundToInt()
                    .coerceIn(0, 500)
            } else {
                0
            }
            val earned = if (isCorrect) 500 + speedBonus else 0
            val updated = currentEntry.copy(
                uid = uid,
                score = (currentEntry.score + earned).coerceIn(0, 20_000),
                correctCount = (currentEntry.correctCount + if (isCorrect) 1 else 0).coerceIn(0, 20),
                streak = if (isCorrect) (currentEntry.streak + 1).coerceIn(0, 20) else 0,
                scoredQuestionIndex = questionIndex,
                lastPointsEarned = earned,
                lastSpeedBonus = speedBonus
            )
            db.collection("rooms").document(roomCode).update(
                mapOf(
                    "players.$uid" to updated.toFirestoreMap(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    private fun parseOnlineRoom(snap: DocumentSnapshot): OnlineRoomSnapshot? {
        val data = snap.data ?: return null
        val sectionRaw = data["section"] as? String ?: "SIRAH"
        val diffRaw = data["difficulty"] as? String ?: "EASY"
        val statusRaw = data["status"] as? String ?: "LOBBY"

        val section = MajlisSection.entries.firstOrNull { it.name == sectionRaw } ?: MajlisSection.SIRAH
        val difficulty = DifficultyLevel.entries.firstOrNull { it.name == diffRaw } ?: DifficultyLevel.EASY
        val status = OnlineRoomStatus.entries.firstOrNull { it.name == statusRaw } ?: OnlineRoomStatus.LOBBY

        val rawOptions = data["options"] as? List<*> ?: emptyList<Any>()
        val options = rawOptions.mapNotNull { it as? String }

        val rawPlayers = data["players"] as? Map<*, *> ?: emptyMap<Any, Any>()
        val players = LinkedHashMap<String, OnlinePlayerEntry>()
        for ((k, v) in rawPlayers) {
            val keyStr = k as? String ?: continue
            val mapVal = v as? Map<*, *> ?: continue
            players[keyStr] = OnlinePlayerEntry.fromMap(mapVal)
        }

        return OnlineRoomSnapshot(
            roomCode = data["roomCode"] as? String ?: snap.id,
            hostUid = data["hostUid"] as? String ?: "",
            section = section,
            difficulty = difficulty,
            status = status,
            currentQuestionIndex = (data["currentQuestionIndex"] as? Number)?.toInt() ?: 0,
            totalQuestions = (data["totalQuestions"] as? Number)?.toInt() ?: 5,
            questionStartedAtMs = (data["questionStartedAtMs"] as? Number)?.toLong() ?: 0L,
            questionKey = data["questionKey"] as? String ?: "",
            questionText = data["questionText"] as? String ?: "",
            questionCategoryAr = data["questionCategoryAr"] as? String ?: "",
            questionTopicAr = data["questionTopicAr"] as? String ?: "",
            questionLevelAr = data["questionLevelAr"] as? String ?: "",
            options = options,
            correctIndex = (data["correctIndex"] as? Number)?.toInt() ?: -1,
            sourceLink = (data["sourceLink"] as? String)?.ifBlank { null },
            quickFact = (data["quickFact"] as? String)?.ifBlank { null },
            players = players
        )
    }

    // ---- 3. Cloud Weekly / Ramadan Family Challenges (/family_challenges/{familyCode}__{periodKey}) ----

    private fun challengeDocId(familyCode: String, periodKey: String): String {
        return "${sanitizeFamilyCode(familyCode)}__$periodKey"
    }

    fun observeFamilyChallenge(familyCode: String, periodKey: String): Flow<List<WeeklyEntry>> = flow {
        val uid = requireUserId()
        val cleanCode = sanitizeFamilyCode(familyCode)
        val docId = challengeDocId(cleanCode, periodKey)
        val path = "family_challenges/$docId"

        emitAll(
            db.collection("family_challenges").document(docId)
                .snapshots()
                .map { snap -> parseFamilyChallengeEntries(snap, cleanCode, periodKey) }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    val toLog = fsError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun hasSubmittedWeeklyAttempt(familyCode: String, periodKey: String): Result<Boolean> {
        val cleanCode = sanitizeFamilyCode(familyCode)
        val docId = challengeDocId(cleanCode, periodKey)
        val path = "family_challenges/$docId"
        return try {
            val uid = requireUserId()
            val snap = db.collection("family_challenges").document(docId).get().await()
            if (!snap.exists()) return Result.success(false)
            val entries = snap.get("entries") as? Map<*, *> ?: return Result.success(false)
            Result.success(entries.containsKey(uid))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun submitWeeklyAttempt(
        familyCode: String,
        periodKey: String,
        playerName: String,
        avatarId: Int,
        score: Int,
        correctCount: Int,
        totalQuestions: Int
    ): Result<Unit> {
        val cleanCode = sanitizeFamilyCode(familyCode)
        val docId = challengeDocId(cleanCode, periodKey)
        val path = "family_challenges/$docId"
        return try {
            val uid = requireUserId()
            val safeName = playerName.trim().take(30).ifBlank { "مشارك" }
            val entryMap = mapOf(
                "uid" to uid,
                "playerName" to safeName,
                "avatarId" to avatarId.coerceIn(0, 9),
                "score" to score.coerceIn(0, 10_000),
                "correctCount" to correctCount.coerceIn(0, 10),
                "totalQuestions" to totalQuestions.coerceIn(1, 10),
                "completedAtMs" to System.currentTimeMillis().coerceAtLeast(1L)
            )
            val ref = db.collection("family_challenges").document(docId)
            val snap = ref.get().await()
            if (!snap.exists()) {
                val payload = mapOf(
                    "familyCode" to cleanCode,
                    "periodKey" to periodKey,
                    "createdByUid" to uid,
                    "entries" to mapOf(uid to entryMap),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ref.set(payload).await()
            } else {
                val existingEntries = snap.get("entries") as? Map<*, *> ?: emptyMap<Any, Any>()
                if (existingEntries.containsKey(uid)) {
                    return Result.failure(IllegalStateException("لقد شاركت بالفعل في تحدي هذه الدورة."))
                }
                ref.update(
                    mapOf(
                        "entries.$uid" to entryMap,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private fun parseFamilyChallengeEntries(
        snap: DocumentSnapshot,
        familyCode: String,
        periodKey: String
    ): List<WeeklyEntry> {
        if (!snap.exists()) return emptyList()
        val data = snap.data ?: return emptyList()
        val rawEntries = data["entries"] as? Map<*, *> ?: return emptyList()
        return rawEntries.values.mapNotNull { value ->
            val m = value as? Map<*, *> ?: return@mapNotNull null
            WeeklyEntry(
                familyCode = familyCode,
                periodKey = periodKey,
                playerName = m["playerName"] as? String ?: "مشارك",
                avatarId = (m["avatarId"] as? Number)?.toInt() ?: 0,
                score = (m["score"] as? Number)?.toInt() ?: 0,
                correctCount = (m["correctCount"] as? Number)?.toInt() ?: 0,
                totalQuestions = (m["totalQuestions"] as? Number)?.toInt() ?: 5,
                completedAtMillis = (m["completedAtMs"] as? Number)?.toLong() ?: 0L
            )
        }.sortedWith(
            compareByDescending<WeeklyEntry> { it.score }
                .thenByDescending { it.correctCount }
                .thenBy { it.completedAtMillis }
        )
    }
}
