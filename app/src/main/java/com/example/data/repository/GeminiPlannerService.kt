package com.example.data.repository

import android.util.Log
import com.example.data.model.AiPlanResult
import com.example.data.model.PriorityItem
import com.example.data.model.TaskItem
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "GeminiPlannerService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

private val planSchema = Schema.obj(
    properties = mapOf(
        "summary" to Schema.string(
            description = "A calm, encouraging 1-2 sentence overview of how to tackle the day."
        ),
        "keyTakeaways" to Schema.array(
            items = Schema.string(),
            description = "2 to 5 concise bullet-point takeaways, decisions, or insights from the notes."
        ),
        "extractedTasks" to Schema.array(
            items = Schema.obj(
                properties = mapOf(
                    "title" to Schema.string(description = "Clear, concise actionable task title"),
                    "priority" to Schema.enumeration(
                        values = listOf("HIGH", "MEDIUM", "LOW"),
                        description = "Priority level based on urgency and impact"
                    ),
                    "timeSlot" to Schema.string(
                        description = "Suggested start time in 12-hour format like 09:00 AM, or empty string if flexible"
                    )
                )
            ),
            description = "Actionable new tasks extracted from the messy notes (avoid duplicating completed tasks)."
        ),
        "timeBlocks" to Schema.array(
            items = Schema.obj(
                properties = mapOf(
                    "timeSlot" to Schema.string(description = "Time range e.g. 09:00 AM – 10:30 AM"),
                    "activity" to Schema.string(description = "Focus block or task group name"),
                    "note" to Schema.string(description = "Brief execution tip or context for this block")
                )
            ),
            description = "A realistic, balanced time-blocked schedule for the workday (4 to 7 blocks)."
        )
    )
)

class GeminiPlannerService {
    private val systemPrompt = content {
        text(
            "You are a calm, practical executive productivity assistant inside a Daily Work Plan & Notes app. " +
                "Given the user's Top 3 Priorities, current task list, and messy scratchpad notes, " +
                "extract concrete actionable tasks (without duplicating already existing tasks), " +
                "organize a realistic time-blocked schedule (with short breaks), " +
                "and summarize key takeaways clearly and concisely."
        )
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = planSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    suspend fun organizeAndPlan(
        dateLabel: String,
        priorities: List<PriorityItem>,
        tasks: List<TaskItem>,
        notes: String
    ): AiPlanResult {
        val prompt = buildPrompt(dateLabel, priorities, tasks, notes)
        val rawJson = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val text = chunk.text
                if (!text.isNullOrEmpty()) {
                    buffer.append(text)
                }
            }
            buffer.toString()
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("AI returned an empty plan. Please try again.")
        }

        return parseAiPlanJson(rawJson)
    }

    private fun buildPrompt(
        dateLabel: String,
        priorities: List<PriorityItem>,
        tasks: List<TaskItem>,
        notes: String
    ): String {
        val priorityText = priorities
            .filter { it.text.isNotBlank() }
            .joinToString("\n") { p ->
                val mark = if (p.isCompleted) "[DONE]" else "[TODO]"
                "${p.slot + 1}. $mark ${p.text.trim()}"
            }
            .ifBlank { "(None set yet)" }

        val taskText = tasks
            .joinToString("\n") { t ->
                val mark = if (t.isCompleted) "[DONE]" else "[TODO]"
                val time = if (t.timeSlot.isNotBlank()) " @ ${t.timeSlot}" else ""
                "- $mark (${t.priority.name})$time ${t.title}"
            }
            .ifBlank { "(No tasks listed yet)" }

        val noteText = notes.trim().ifBlank { "(No scratchpad notes yet)" }

        return """
            Date: $dateLabel

            TOP 3 PRIORITIES:
            $priorityText

            CURRENT TASKS:
            $taskText

            SCRATCHPAD & BRAIN-DUMP NOTES:
            $noteText

            Please extract actionable tasks from the notes (avoid duplicates of existing tasks), propose a realistic time-blocked schedule for the day incorporating priorities and incomplete tasks, and summarize key takeaways.
        """.trimIndent()
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }
}

private fun parseAiPlanJson(
    jsonString: String,
    generatedAt: Long = System.currentTimeMillis()
): AiPlanResult {
    val json = org.json.JSONObject(jsonString)
    val summary = json.optString("summary", "").trim()

    val takeawaysArray = json.optJSONArray("keyTakeaways") ?: org.json.JSONArray()
    val takeaways = (0 until takeawaysArray.length())
        .mapNotNull { takeawaysArray.optString(it).trim().takeIf(String::isNotEmpty) }

    val tasksArray = json.optJSONArray("extractedTasks") ?: org.json.JSONArray()
    val tasks = (0 until tasksArray.length()).mapNotNull { i ->
        val obj = tasksArray.optJSONObject(i) ?: return@mapNotNull null
        val title = obj.optString("title", "").trim()
        if (title.isEmpty()) return@mapNotNull null
        com.example.data.model.SuggestedTask(
            title = title,
            priority = com.example.data.model.TaskPriority.fromString(
                obj.optString("priority", "MEDIUM")
            ),
            timeSlot = obj.optString("timeSlot", "").trim()
        )
    }

    val blocksArray = json.optJSONArray("timeBlocks") ?: org.json.JSONArray()
    val blocks = (0 until blocksArray.length()).mapNotNull { i ->
        val obj = blocksArray.optJSONObject(i) ?: return@mapNotNull null
        val activity = obj.optString("activity", "").trim()
        val timeSlot = obj.optString("timeSlot", "").trim()
        if (activity.isEmpty()) return@mapNotNull null
        com.example.data.model.ScheduleBlock(
            timeSlot = timeSlot,
            activity = activity,
            note = obj.optString("note", "").trim()
        )
    }

    return AiPlanResult(
        summary = summary,
        keyTakeaways = takeaways,
        extractedTasks = tasks,
        timeBlocks = blocks,
        generatedAt = generatedAt
    )
}
