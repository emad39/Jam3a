package com.example.data

enum class MajlisSection(
    val titleAr: String,
    val subtitleAr: String
) {
    SIRAH(
        titleAr = "السيرة النبوية",
        subtitleAr = "غزوات وأحداث العهد النبوي (60 سؤالاً)"
    ),
    PROPHETS(
        titleAr = "الأنبياء والرسل",
        subtitleAr = "من قسم الإيمان بالأنبياء والرسل — دون أسئلة مؤلَّفة (60 سؤالاً)"
    ),
    GENERAL(
        titleAr = "معلومات عامة",
        subtitleAr = "الحديث، التاريخ الإسلامي، فقه العبادات وأركان الإيمان"
    ),
    QURAN(
        titleAr = "القرآن والتفسير",
        subtitleAr = "معاني ومقاصد 40 سورة من الفاتحة حتى غافر"
    )
}

enum class DifficultyLevel(val titleAr: String, val jsonKey: String?) {
    EASY("سهل", "level1"),
    MEDIUM("متوسط", "level2"),
    HARD("صعب", "level3"),
    MIXED("متنوع", null)
}

data class RawAnswer(
    val text: String,
    val isCorrect: Boolean
)

/**
 * Internal repository question record.
 * Never exposed directly to active gameplay UI before timer ends / answer locks.
 */
data class RawQuestion(
    val key: String,
    val id: Int,
    val text: String,
    val link: String?,
    val categoryAr: String,
    val categoryEn: String,
    val topicAr: String,
    val topicSlug: String,
    val levelKey: String,
    val answers: List<RawAnswer>
)

/**
 * Prepared round question with shuffled answers.
 * Safe view strips [correctIndex] until reveal phase.
 */
data class PreparedQuestion(
    val key: String,
    val text: String,
    val categoryAr: String,
    val topicAr: String,
    val levelAr: String,
    val shuffledOptions: List<String>,
    val correctIndex: Int,
    val sourceLink: String?,
    val quickFact: String?
)

data class ActiveQuestionUi(
    val questionNumber: Int,
    val totalQuestions: Int,
    val key: String,
    val text: String,
    val categoryAr: String,
    val topicAr: String,
    val levelAr: String,
    val options: List<String>
)

data class RevealedQuestionUi(
    val questionNumber: Int,
    val totalQuestions: Int,
    val key: String,
    val text: String,
    val options: List<String>,
    val correctIndex: Int,
    val correctText: String,
    val sourceLink: String?,
    val quickFact: String?,
    val playerOutcomes: List<PlayerQuestionOutcome>
)

data class PlayerQuestionOutcome(
    val playerId: String,
    val playerName: String,
    val avatarId: Int,
    val selectedIndex: Int?,
    val isCorrect: Boolean,
    val pointsEarned: Int,
    val speedBonus: Int
)

data class Player(
    val id: String,
    val name: String,
    val avatarId: Int,
    val isHost: Boolean = false,
    val score: Int = 0,
    val correctCount: Int = 0,
    val streak: Int = 0
)

data class TopicSummary(
    val nameAr: String,
    val slug: String,
    val level1Count: Int,
    val level2Count: Int,
    val level3Count: Int
) {
    val total: Int get() = level1Count + level2Count + level3Count
}

data class CategorySummary(
    val id: Int,
    val nameAr: String,
    val nameEn: String,
    val description: String,
    val topics: List<TopicSummary>
) {
    val totalQuestions: Int get() = topics.sumOf { it.total }
}

data class DatabaseStats(
    val totalQuestions: Int,
    val totalCategories: Int,
    val totalTopics: Int,
    val missingLinksCount: Int,
    val loadedFactsCount: Int,
    val sectionCounts: Map<MajlisSection, Int>,
    val categories: List<CategorySummary>
)

data class WeeklyEntry(
    val familyCode: String,
    val periodKey: String,
    val playerName: String,
    val avatarId: Int,
    val score: Int,
    val correctCount: Int,
    val totalQuestions: Int,
    val completedAtMillis: Long
)
