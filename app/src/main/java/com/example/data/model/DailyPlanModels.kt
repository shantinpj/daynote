package com.example.data.model

enum class TaskPriority(val label: String) {
    HIGH("High"),
    MEDIUM("Medium"),
    LOW("Low");

    companion object {
        fun fromString(value: String): TaskPriority =
            entries.firstOrNull { it.name.equals(value.trim(), ignoreCase = true) } ?: MEDIUM
    }
}

data class PriorityItem(
    val slot: Int, // 0, 1, 2
    val text: String,
    val isCompleted: Boolean
)

data class TaskItem(
    val id: String = "",
    val title: String,
    val timeSlot: String = "",
    val priority: TaskPriority = TaskPriority.MEDIUM,
    val isCompleted: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

data class SuggestedTask(
    val title: String,
    val priority: TaskPriority,
    val timeSlot: String
)

data class ScheduleBlock(
    val timeSlot: String,
    val activity: String,
    val note: String
)

data class AiPlanResult(
    val summary: String,
    val keyTakeaways: List<String>,
    val extractedTasks: List<SuggestedTask>,
    val timeBlocks: List<ScheduleBlock>,
    val generatedAt: Long = System.currentTimeMillis()
)

sealed interface AiUiState {
    data object Idle : AiUiState
    data object Loading : AiUiState
    data class Success(val result: AiPlanResult) : AiUiState
    data class Error(val message: String) : AiUiState
}
