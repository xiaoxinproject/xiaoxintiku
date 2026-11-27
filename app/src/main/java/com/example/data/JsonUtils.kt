package com.example.data

import org.json.JSONArray
import org.json.JSONObject

object JsonUtils {
    fun toJson(questions: List<QuizQuestion>): String {
        val array = JSONArray()
        for (q in questions) {
            val obj = JSONObject().apply {
                put("questionText", q.questionText)
                val optsArray = JSONArray()
                for (opt in q.options) {
                    optsArray.put(opt)
                }
                put("options", optsArray)
                put("correctOptionIndex", q.correctOptionIndex)
                put("explanation", q.explanation)
            }
            array.put(obj)
        }
        return array.toString()
    }

    fun fromJson(json: String): List<QuizQuestion>? {
        if (json.isBlank()) return null
        return try {
            val list = mutableListOf<QuizQuestion>()
            val array = JSONArray(json)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val text = obj.getString("questionText")
                val optsArray = obj.getJSONArray("options")
                val options = mutableListOf<String>()
                for (j in 0 until optsArray.length()) {
                    options.add(optsArray.getString(j))
                }
                val correctIndex = obj.getInt("correctOptionIndex")
                val explanation = obj.optString("explanation", "")
                list.add(QuizQuestion(text, options, correctIndex, explanation))
            }
            list
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun mapToJson(map: Map<String, Int>): String {
        val obj = JSONObject()
        for ((k, v) in map) {
            obj.put(k, v)
        }
        return obj.toString()
    }

    fun mapFromJson(json: String): Map<String, Int>? {
        if (json.isBlank()) return null
        return try {
            val map = mutableMapOf<String, Int>()
            val obj = JSONObject(json)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                map[key] = obj.getInt(key)
            }
            map
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}
