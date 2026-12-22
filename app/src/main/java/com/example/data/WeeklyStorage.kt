package com.example.data

import android.content.Context
import android.icu.util.IslamicCalendar
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import kotlin.random.Random

private val Context.majlisDataStore by preferencesDataStore(name = "majlis_prefs")

data class ChallengePeriodInfo(
    val periodKey: String,
    val isRamadan: Boolean,
    val titleAr: String,
    val scheduleHintAr: String
)

class WeeklyStorage(private val context: Context) {

    private val keyFamilyCode = stringPreferencesKey("family_code")
    private val keyWeeklyEntries = stringPreferencesKey("weekly_entries_json")

    fun currentPeriod(): ChallengePeriodInfo {
        val hijri = IslamicCalendar()
        val hijriMonth = hijri.get(IslamicCalendar.MONTH)
        val hijriDay = hijri.get(IslamicCalendar.DAY_OF_MONTH)
        val hijriYear = hijri.get(IslamicCalendar.YEAR)

        if (hijriMonth == IslamicCalendar.RAMADAN) {
            return ChallengePeriodInfo(
                periodKey = "RAMADAN_${hijriYear}_$hijriDay",
                isRamadan = true,
                titleAr = "تحدي رمضان اليومي • اليوم $hijriDay",
                scheduleHintAr = "يتجدد يومياً طوال شهر رمضان المبارك — محاولة واحدة لكل عضو"
            )
        }

        // Compute current Friday-anchored week key
        val cal = Calendar.getInstance()
        val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
        val daysSinceFriday = (dayOfWeek - Calendar.FRIDAY + 7) % 7
        cal.add(Calendar.DAY_OF_YEAR, -daysSinceFriday)
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        val d = cal.get(Calendar.DAY_OF_MONTH)
        val periodKey = "FRIDAY_${y}_${m}_$d"

        return ChallengePeriodInfo(
            periodKey = periodKey,
            isRamadan = false,
            titleAr = "تحدي الجمعة الأسبوعي",
            scheduleHintAr = "يتجدد كل يوم جمعة (ويومياً في رمضان) — محاولة واحدة لكل عضو"
        )
    }

    val familyCodeFlow: Flow<String> = context.majlisDataStore.data.map { prefs ->
        prefs[keyFamilyCode] ?: ""
    }

    val entriesFlow: Flow<List<WeeklyEntry>> = context.majlisDataStore.data.map { prefs ->
        parseEntries(prefs[keyWeeklyEntries].orEmpty())
    }

    suspend fun ensureFamilyCode(): String {
        val current = familyCodeFlow.first()
        if (current.isNotBlank()) return current
        val generated = "FAM-${Random.nextInt(1000, 9999)}"
        setFamilyCode(generated)
        return generated
    }

    suspend fun setFamilyCode(code: String) {
        val normalized = code.trim().uppercase().ifBlank { "FAM-${Random.nextInt(1000, 9999)}" }
        context.majlisDataStore.edit { prefs ->
            prefs[keyFamilyCode] = normalized
        }
    }

    suspend fun hasAttempted(familyCode: String, periodKey: String, playerName: String): Boolean {
        val normalized = playerName.trim().lowercase()
        val entries = entriesFlow.first()
        return entries.any {
            it.familyCode.equals(familyCode.trim(), ignoreCase = true) &&
                it.periodKey == periodKey &&
                it.playerName.trim().lowercase() == normalized
        }
    }

    suspend fun recordEntry(entry: WeeklyEntry) {
        context.majlisDataStore.edit { prefs ->
            val current = parseEntries(prefs[keyWeeklyEntries].orEmpty()).toMutableList()
            val alreadyExists = current.any {
                it.familyCode.equals(entry.familyCode, ignoreCase = true) &&
                    it.periodKey == entry.periodKey &&
                    it.playerName.trim().equals(entry.playerName.trim(), ignoreCase = true)
            }
            if (!alreadyExists) {
                current.add(entry)
                prefs[keyWeeklyEntries] = serializeEntries(current)
            }
        }
    }

    private fun parseEntries(raw: String): List<WeeklyEntry> {
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        WeeklyEntry(
                            familyCode = o.optString("familyCode"),
                            periodKey = o.optString("periodKey"),
                            playerName = o.optString("playerName"),
                            avatarId = o.optInt("avatarId", 0),
                            score = o.optInt("score", 0),
                            correctCount = o.optInt("correctCount", 0),
                            totalQuestions = o.optInt("totalQuestions", 5),
                            completedAtMillis = o.optLong("completedAtMillis", 0L)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun serializeEntries(entries: List<WeeklyEntry>): String {
        val arr = JSONArray()
        for (e in entries) {
            arr.put(
                JSONObject().apply {
                    put("familyCode", e.familyCode)
                    put("periodKey", e.periodKey)
                    put("playerName", e.playerName)
                    put("avatarId", e.avatarId)
                    put("score", e.score)
                    put("correctCount", e.correctCount)
                    put("totalQuestions", e.totalQuestions)
                    put("completedAtMillis", e.completedAtMillis)
                }
            )
        }
        return arr.toString()
    }
}
