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

data class ProjectMetadataSummary(
    val title: String?,
    val chapterCount: Int,
    val fontSizePt: Int,
    val coverDataUri: String?
)

object ProjectJsonSerializer {

    fun toJson(
        chapters: List<ChapterState>,
        fontSizePt: Int,
        includeCover: Boolean,
        coverDataUri: String?,
        bookTitle: String? = null
    ): String {
        val root = JSONObject()
        val chaptersArray = JSONArray()
        for (chapter in chapters) {
            val chapterObj = JSONObject()
            chapterObj.put("text", chapter.textValue.text)
            if (chapter.customTitle.isNotBlank()) {
                chapterObj.put("title", chapter.customTitle.trim())
            }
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
        if (!bookTitle.isNullOrBlank()) {
            root.put("bookTitle", bookTitle.trim())
        }
        return root.toString()
    }

    fun fromJson(jsonString: String, fileName: String? = null): LoadedProject {
        val cleanJson = jsonString.trimStart('\uFEFF').trim()
        val root = JSONObject(cleanJson)
        val parsedChapters = ArrayList<ChapterState>()

        if (root.has("chapters") && !root.isNull("chapters")) {
            val chaptersArr = root.getJSONArray("chapters")
            for (i in 0 until chaptersArr.length()) {
                val item = chaptersArr.get(i)
                when (item) {
                    is String -> {
                        parsedChapters.add(ChapterState(textValue = TextFieldValue(item)))
                    }
                    is JSONObject -> {
                        val text = if (item.isNull("text")) "" else item.optString("text", "")
                        val explicitTitle = if (item.isNull("title")) "" else item.optString("title", "").trim()
                        val resolvedTitle = explicitTitle.ifBlank {
                            BookTextProcessor.extractFirstHeadingTitle(text, "")
                        }
                        val imagesMap = LinkedHashMap<String, String>()
                        val imagesObj = item.optJSONObject("images")
                        if (imagesObj != null) {
                            val keys = imagesObj.keys()
                            while (keys.hasNext()) {
                                val key = keys.next()
                                if (!imagesObj.isNull(key)) {
                                    imagesMap[key] = imagesObj.optString(key, "")
                                }
                            }
                        }
                        parsedChapters.add(
                            ChapterState(
                                customTitle = resolvedTitle,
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
            root.has("fontSize") && !root.isNull("fontSize") -> {
                val raw = root.opt("fontSize")?.toString()?.toIntOrNull() ?: 12
                raw.coerceIn(8, 32)
            }
            else -> 12
        }

        val cover = safeNonNullString(root, "cover")
        val fileBaseTitle = fileName
            ?.removeSuffix(".json")
            ?.removeSuffix(".JSON")
            ?.takeIf { it.isNotBlank() }
        val storedBookTitle = safeNonNullString(root, "bookTitle")

        return LoadedProject(
            title = fileBaseTitle ?: storedBookTitle,
            chapters = parsedChapters,
            fontSizePt = fontSize,
            includeCover = cover != null,
            coverDataUri = cover
        )
    }

    fun readSummaryOrNull(jsonString: String, fileName: String? = null): ProjectMetadataSummary? {
        return try {
            val cleanJson = jsonString.trimStart('\uFEFF').trim()
            if (cleanJson.isEmpty()) return null
            val root = JSONObject(cleanJson)
            if (!root.has("chapters") || root.isNull("chapters")) return null
            val chaptersArr = root.optJSONArray("chapters") ?: return null
            val fontSize = if (!root.isNull("fontSize")) {
                (root.opt("fontSize")?.toString()?.toIntOrNull() ?: 12).coerceIn(8, 32)
            } else {
                12
            }
            val cover = safeNonNullString(root, "cover")
            val fileBaseTitle = fileName
                ?.removeSuffix(".json")
                ?.removeSuffix(".JSON")
                ?.takeIf { it.isNotBlank() }
            val storedBookTitle = safeNonNullString(root, "bookTitle")
            ProjectMetadataSummary(
                title = fileBaseTitle ?: storedBookTitle,
                chapterCount = chaptersArr.length().coerceAtLeast(1),
                fontSizePt = fontSize,
                coverDataUri = cover
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun safeNonNullString(obj: JSONObject, key: String): String? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val raw = obj.optString(key, "").trim()
        return raw.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }
}
