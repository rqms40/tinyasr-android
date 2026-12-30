package com.tinyasr.lab.engine

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

object AsrJsonParser {

    fun parseEvents(json: String): List<AsrEvent> {
        if (json.isBlank() || json == "[]") return emptyList()
        val out = mutableListOf<AsrEvent>()
        try {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                when (obj.optString("type")) {
                    "commit" -> out += AsrEvent.Commit(parseWordArray(obj.optJSONArray("words")))
                    "replace" -> out += AsrEvent.Replace(parseWordArray(obj.optJSONArray("words")))
                    "partial" -> out += AsrEvent.Partial(
                        open = parseWordArray(obj.optJSONArray("open")),
                        tail = parseWordArray(obj.optJSONArray("tail"))
                    )
                    "eou" -> out += AsrEvent.Eou(
                        at = obj.optDouble("at", 0.0).toFloat(),
                        probability = obj.optDouble("p", 0.0).toFloat()
                    )
                }
            }
        } catch (_: Exception) {
            // Ignore malformed chunks defensively
        }
        return out
    }

    fun parseWordListJson(json: String?): List<WordToken> {
        if (json.isNullOrBlank() || json == "[]") return emptyList()
        return try {
            parseWordArray(JSONArray(json))
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseWordArray(arr: JSONArray?): List<WordToken> {
        if (arr == null) return emptyList()
        val list = ArrayList<WordToken>(arr.length())
        for (i in 0 until arr.length()) {
            val w: JSONObject = arr.optJSONObject(i) ?: continue
            list += WordToken(
                text = w.optString("text", ""),
                start = w.optDouble("start", 0.0).toFloat(),
                end = w.optDouble("end", 0.0).toFloat(),
                join = w.optBoolean("join", false)
            )
        }
        return list
    }

    fun formatWords(words: List<WordToken>): String {
        if (words.isEmpty()) return ""
        val sb = StringBuilder()
        for (w in words) {
            if (w.text.isEmpty()) continue
            val needsSpace = sb.isNotEmpty() &&
                !w.join &&
                !w.text.startsWith("\n") &&
                !sb.endsWith("\n")
            if (needsSpace) sb.append(' ')
            sb.append(w.text)
        }
        return sb.toString()
    }

    fun toSrt(words: List<WordToken>, maxWordsPerCue: Int = 10): String {
        if (words.isEmpty()) return ""
        val clean = words.filter { it.text.isNotBlank() }
        if (clean.isEmpty()) return ""
        val sb = StringBuilder()
        var cueIndex = 1
        var i = 0
        while (i < clean.size) {
            val endIdx = minOf(i + maxWordsPerCue, clean.size)
            val slice = clean.subList(i, endIdx)
            val startSec = slice.first().start
            val endSec = maxOf(slice.last().end, startSec + 0.1f)
            sb.append(cueIndex++).append('\n')
            sb.append(formatSrtTime(startSec)).append(" --> ").append(formatSrtTime(endSec)).append('\n')
            sb.append(formatWords(slice)).append("\n\n")
            i = endIdx
        }
        return sb.toString().trimEnd()
    }

    private fun formatSrtTime(sec: Float): String {
        val totalMs = (sec * 1000f).toLong().coerceAtLeast(0L)
        val hours = totalMs / 3_600_000
        val minutes = (totalMs % 3_600_000) / 60_000
        val seconds = (totalMs % 60_000) / 1000
        val millis = totalMs % 1000
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, minutes, seconds, millis)
    }
}
