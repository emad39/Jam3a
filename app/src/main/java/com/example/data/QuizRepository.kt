package com.example.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.random.Random

class QuizRepository(private val appContext: Context) {

    @Volatile
    private var cachedQuestions: List<RawQuestion>? = null

    @Volatile
    private var cachedFacts: Map<String, String> = emptyMap()

    @Volatile
    private var cachedStats: DatabaseStats? = null

    private val familyGeneralFighSlugs = setOf("tahara", "salah", "zakah", "siam", "hajj")
    private val familyGeneralAkidaSlugs = setOf("e-book", "e-kader", "e-mlaeka", "eman", "akhir", "sonah")

    suspend fun loadIfNeeded(): DatabaseStats = withContext(Dispatchers.IO) {
        cachedStats?.let { return@withContext it }

        val factsMap = parseFacts()
        val rawText = appContext.assets.open("database.json").bufferedReader(Charsets.UTF_8).use {
            it.readText()
        }
        val root = JSONObject(rawText)
        val categoriesJson = root.getJSONArray("mainCategories")

        val allQuestions = ArrayList<RawQuestion>(5900)
        val categorySummaries = ArrayList<CategorySummary>(categoriesJson.length())
        var missingLinks = 0

        for (cIndex in 0 until categoriesJson.length()) {
            val catObj = categoriesJson.getJSONObject(cIndex)
            val catId = catObj.optInt("id", cIndex + 1)
            val catAr = catObj.optString("arabicName", "")
            val catEn = catObj.optString("englishName", "")
            val catDesc = catObj.optString("description", "")
            val topicsJson = catObj.getJSONArray("topics")

            val topicSummaries = ArrayList<TopicSummary>(topicsJson.length())

            for (tIndex in 0 until topicsJson.length()) {
                val topicObj = topicsJson.getJSONObject(tIndex)
                val topicName = topicObj.optString("name", "")
                val topicSlug = topicObj.optString("slug", "")
                val levelsObj = topicObj.optJSONObject("levelsData") ?: JSONObject()

                var l1 = 0
                var l2 = 0
                var l3 = 0

                for (levelKey in listOf("level1", "level2", "level3")) {
                    val arr = levelsObj.optJSONArray(levelKey) ?: continue
                    when (levelKey) {
                        "level1" -> l1 = arr.length()
                        "level2" -> l2 = arr.length()
                        "level3" -> l3 = arr.length()
                    }
                    for (qIndex in 0 until arr.length()) {
                        val qObj = arr.getJSONObject(qIndex)
                        val qId = qObj.optInt("id", qIndex + 1)
                        val qText = qObj.optString("q", "").trim()
                        val rawLink = qObj.optString("link", "").trim()
                        val link = rawLink.ifBlank { null }
                        if (link == null) missingLinks++

                        val answersArr = qObj.optJSONArray("answers") ?: continue
                        val parsedAnswers = ArrayList<RawAnswer>(answersArr.length())
                        for (aIndex in 0 until answersArr.length()) {
                            val aObj = answersArr.getJSONObject(aIndex)
                            val ansText = aObj.optString("answer", "").trim()
                            val isCorrect = aObj.optInt("t", 0) == 1
                            parsedAnswers.add(RawAnswer(text = ansText, isCorrect = isCorrect))
                        }

                        if (qText.isNotEmpty() && parsedAnswers.count { it.isCorrect } == 1) {
                            val compositeKey = "$catEn:$topicSlug:$levelKey:$qId"
                            allQuestions.add(
                                RawQuestion(
                                    key = compositeKey,
                                    id = qId,
                                    text = qText,
                                    link = link,
                                    categoryAr = catAr,
                                    categoryEn = catEn,
                                    topicAr = topicName,
                                    topicSlug = topicSlug,
                                    levelKey = levelKey,
                                    answers = parsedAnswers
                                )
                            )
                        }
                    }
                }

                topicSummaries.add(
                    TopicSummary(
                        nameAr = topicName,
                        slug = topicSlug,
                        level1Count = l1,
                        level2Count = l2,
                        level3Count = l3
                    )
                )
            }

            categorySummaries.add(
                CategorySummary(
                    id = catId,
                    nameAr = catAr,
                    nameEn = catEn,
                    description = catDesc,
                    topics = topicSummaries
                )
            )
        }

        val sectionCounts = MajlisSection.entries.associateWith { section ->
            allQuestions.count { matchesSection(it, section) }
        }

        val stats = DatabaseStats(
            totalQuestions = allQuestions.size,
            totalCategories = categorySummaries.size,
            totalTopics = categorySummaries.sumOf { it.topics.size },
            missingLinksCount = missingLinks,
            loadedFactsCount = factsMap.size,
            sectionCounts = sectionCounts,
            categories = categorySummaries
        )

        cachedFacts = factsMap
        cachedQuestions = allQuestions
        cachedStats = stats
        stats
    }

    private fun parseFacts(): Map<String, String> {
        return try {
            val raw = appContext.assets.open("facts.json").bufferedReader(Charsets.UTF_8).use {
                it.readText()
            }.trim()
            if (raw.isEmpty() || raw == "{}") return emptyMap()
            val obj = JSONObject(raw)
            val result = HashMap<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = obj.optString(key, "").trim()
                if (value.isNotEmpty()) {
                    result[key] = value
                }
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun matchesSection(q: RawQuestion, section: MajlisSection): Boolean = when (section) {
        MajlisSection.SIRAH -> q.categoryEn == "history" && q.topicSlug == "sirah"
        MajlisSection.PROPHETS -> q.categoryEn == "akida" && q.topicSlug == "e-anbya"
        MajlisSection.GENERAL -> {
            (q.categoryEn == "hadith") ||
                (q.categoryEn == "history" && q.topicSlug != "sirah") ||
                (q.categoryEn == "figh" && q.topicSlug in familyGeneralFighSlugs) ||
                (q.categoryEn == "akida" && q.topicSlug in familyGeneralAkidaSlugs)
        }
        MajlisSection.QURAN -> q.categoryEn == "tafseer"
    }

    fun generateRound(
        section: MajlisSection,
        difficulty: DifficultyLevel,
        count: Int = 5,
        seed: Long? = null
    ): List<PreparedQuestion> {
        val pool = cachedQuestions.orEmpty().filter { q ->
            matchesSection(q, section) &&
                (difficulty.jsonKey == null || q.levelKey == difficulty.jsonKey)
        }
        if (pool.isEmpty()) return emptyList()

        val random = if (seed != null) Random(seed) else Random.Default
        val chosen = pool.shuffled(random).take(count)

        return chosen.map { raw ->
            val shuffled = raw.answers.shuffled(random)
            val correctIdx = shuffled.indexOfFirst { it.isCorrect }.coerceAtLeast(0)
            val levelAr = when (raw.levelKey) {
                "level1" -> "سهل"
                "level2" -> "متوسط"
                "level3" -> "صعب"
                else -> "متنوع"
            }
            PreparedQuestion(
                key = raw.key,
                text = raw.text,
                categoryAr = raw.categoryAr,
                topicAr = raw.topicAr,
                levelAr = levelAr,
                shuffledOptions = shuffled.map { it.text },
                correctIndex = correctIdx,
                sourceLink = raw.link,
                quickFact = cachedFacts[raw.key]
            )
        }
    }

    /**
     * Generates a deterministic 5-question round shared by the whole family
     * for the current Friday week or Ramadan day.
     */
    fun generateWeeklyChallengeRound(periodKey: String, count: Int = 5): List<PreparedQuestion> {
        val all = cachedQuestions.orEmpty().filter { q ->
            q.levelKey == "level1" && (
                matchesSection(q, MajlisSection.SIRAH) ||
                    matchesSection(q, MajlisSection.GENERAL) ||
                    matchesSection(q, MajlisSection.PROPHETS)
                )
        }
        if (all.isEmpty()) return emptyList()
        val seed = periodKey.hashCode().toLong() * 31L + 7919L
        val random = Random(seed)
        val chosen = all.shuffled(random).take(count)
        return chosen.map { raw ->
            val shuffled = raw.answers.shuffled(random)
            val correctIdx = shuffled.indexOfFirst { it.isCorrect }.coerceAtLeast(0)
            PreparedQuestion(
                key = raw.key,
                text = raw.text,
                categoryAr = raw.categoryAr,
                topicAr = raw.topicAr,
                levelAr = "سهل",
                shuffledOptions = shuffled.map { it.text },
                correctIndex = correctIdx,
                sourceLink = raw.link,
                quickFact = cachedFacts[raw.key]
            )
        }
    }
}
