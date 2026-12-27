package ru.sqltraining.app

import android.content.SharedPreferences
import org.json.JSONObject

/** A failed check or a viewed solution is worth revisiting even after a pass. */
data class Review(val dueDay: Long, val stage: Int) {
    fun passed(today: Long): Review {
        if (today < dueDay) return this
        val next = (stage + 1).coerceAtMost(intervals.lastIndex)
        return Review(today + intervals[next], next)
    }

    companion object {
        private val intervals = listOf(1, 3, 7, 14, 30)
        fun tomorrow(today: Long) = Review(today + intervals.first(), 0)
    }
}

object ReviewStore {
    fun load(prefs: SharedPreferences): Map<Int, Review> = runCatching {
        val json = JSONObject(prefs.getString("reviews", "{}") ?: "{}")
        json.keys().asSequence().associate { key ->
            val entry = json.getJSONObject(key)
            key.toInt() to Review(entry.getLong("due"), entry.getInt("stage"))
        }
    }.getOrDefault(emptyMap())

    fun save(prefs: SharedPreferences, reviews: Map<Int, Review>) {
        val json = JSONObject()
        reviews.forEach { (id, review) ->
            json.put(id.toString(), JSONObject().put("due", review.dueDay).put("stage", review.stage))
        }
        prefs.edit().putString("reviews", json.toString()).apply()
    }
}
