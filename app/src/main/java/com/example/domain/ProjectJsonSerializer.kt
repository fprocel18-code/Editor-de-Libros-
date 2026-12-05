package com.example.domain

import androidx.compose.ui.text.input.TextFieldValue
import com.example.model.ChapterState
import org.json.JSONArray
import org.json.JSONObject

data class LoadedProject(
    val title: String?,
    val chapters: List<ChapterState>,
    val fontSizePt: Int,
    val includeCover: Boolean,
    val coverDataUri: String?
)

object ProjectJsonSerializer {

    fun toJson(
        chapters: List<ChapterState>,
        fontSizePt: Int,
        includeCover: Boolean,
        coverDataUri: String?
    ): String {
        val root = JSONObject()
        val chaptersArray = JSONArray()
        for (chapter in chapters) {
            val chapterObj = JSONObject()
            chapterObj.put("text", chapter.textValue.text)
            val imagesObj = JSONObject()
            for ((k, v) in chapter.images) {
                imagesObj.put(k, v)
            }
            chapterObj.put("images", imagesObj)
            chaptersArray.put(chapterObj)
        }
        root.put("chapters", chaptersArray)
        root.put("fontSize", fontSizePt.toString())
        if (includeCover && !coverDataUri.isNullOrBlank()) {
            root.put("cover", coverDataUri)
        }
        return root.toString()
    }

    fun fromJson(jsonString: String, fileName: String? = null): LoadedProject {
        val root = JSONObject(jsonString)
        val parsedChapters = ArrayList<ChapterState>()

        if (root.has("chapters")) {
            val chaptersArr = root.getJSONArray("chapters")
            for (i in 0 until chaptersArr.length()) {
                val item = chaptersArr.get(i)
                when (item) {
                    is String -> {
                        parsedChapters.add(ChapterState(textValue = TextFieldValue(item)))
                    }
                    is JSONObject -> {
                        val text = item.optString("text", "")
                        val imagesMap = LinkedHashMap<String, String>()
                        val imagesObj = item.optJSONObject("images")
                        if (imagesObj != null) {
                            val keys = imagesObj.keys()
                            while (keys.hasNext()) {
                                val key = keys.next()
                                imagesMap[key] = imagesObj.optString(key, "")
                            }
                        }
                        parsedChapters.add(
                            ChapterState(
                                textValue = TextFieldValue(text),
                                images = imagesMap
                            )
                        )
                    }
                }
            }
        }

        if (parsedChapters.isEmpty()) {
            parsedChapters.add(ChapterState())
        }

        val fontSize = when {
            root.has("fontSize") -> {
                val raw = root.opt("fontSize")?.toString()?.toIntOrNull() ?: 12
                raw.coerceIn(8, 32)
            }
            else -> 12
        }

        val cover = root.optString("cover", "").takeIf { it.isNotBlank() }
        val cleanTitle = fileName
            ?.removeSuffix(".json")
            ?.removeSuffix(".JSON")
            ?.takeIf { it.isNotBlank() }

        return LoadedProject(
            title = cleanTitle,
            chapters = parsedChapters,
            fontSizePt = fontSize,
            includeCover = cover != null,
            coverDataUri = cover
        )
    }
}
