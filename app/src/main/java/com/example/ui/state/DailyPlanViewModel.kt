package com.example.ui.state

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.AiUiState
import com.example.data.model.PriorityItem
import com.example.data.model.ScheduleBlock
import com.example.data.model.SuggestedTask
import com.example.data.model.TaskItem
import com.example.data.model.TaskPriority
import com.example.data.repository.FirestoreDailyPlanRepository
import com.example.data.repository.GeminiPlannerService
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "DailyPlanViewModel"

data class DateDisplayInfo(
    val dayOfWeek: String,
    val shortDate: String,
    val fullDate: String
)

enum class NoteSaveState {
    SAVED,
    SAVING
}

class DailyPlanViewModel(
    private val repository: FirestoreDailyPlanRepository,
    systemDarkDefault: Boolean
) : ViewModel() {
    private val aiService = GeminiPlannerService()

    private val _dateInfo = MutableStateFlow(computeDateInfo())
    val dateInfo: StateFlow<DateDisplayInfo> = _dateInfo.asStateFlow()

    private val _isDarkMode = MutableStateFlow(repository.getDarkModePreference(systemDarkDefault))
    val isDarkMode: StateFlow<Boolean> = _isDarkMode.asStateFlow()

    private val _priorities = MutableStateFlow(
        (0..2).map { PriorityItem(slot = it, text = "", isCompleted = false) }
    )
    val priorities: StateFlow<List<PriorityItem>> = _priorities.asStateFlow()

    private val _noteText = MutableStateFlow("")
    val noteText: StateFlow<String> = _noteText.asStateFlow()

    private val _noteSaveState = MutableStateFlow(NoteSaveState.SAVED)
    val noteSaveState: StateFlow<NoteSaveState> = _noteSaveState.asStateFlow()

    val tasks: StateFlow<List<TaskItem>> = repository.tasksOrEmptyFlow()
        .map { list -> sortTasks(list) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            _events.tryEmit(firestoreError?.localizedMessage ?: "Couldn't sync tasks.")
            emit(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    private val _aiState = MutableStateFlow<AiUiState>(AiUiState.Idle)
    val aiState: StateFlow<AiUiState> = _aiState.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val prioritySaveJobs = mutableMapOf<Int, Job>()
    private var noteSaveJob: Job? = null
    private var hasLoadedInitialNote = false
    private var isEditingNoteLocally = false
    private var latestSavedAiPlan: com.example.data.model.AiPlanResult? = null

    init {
        viewModelScope.launch {
            repository.observePriorities()
                .catch { error ->
                    unwrapAndReport("priorities", error)
                }
                .collect { remote ->
                    val current = _priorities.value.toMutableList()
                    remote.forEach { item ->
                        val pendingSave = prioritySaveJobs[item.slot]?.isActive == true
                        if (!pendingSave && item.slot in current.indices) {
                            current[item.slot] = item
                        }
                    }
                    _priorities.value = current
                }
        }

        viewModelScope.launch {
            repository.observeDailyNote()
                .catch { error ->
                    unwrapAndReport("notes", error)
                }
                .collect { remote ->
                    if (!hasLoadedInitialNote || (!isEditingNoteLocally && noteSaveJob?.isActive != true)) {
                        _noteText.value = remote
                        hasLoadedInitialNote = true
                    }
                }
        }

        viewModelScope.launch {
            repository.observeAiPlan()
                .catch { error ->
                    unwrapAndReport("AI plan", error)
                }
                .collect { remote ->
                    latestSavedAiPlan = remote
                    if (_aiState.value !is AiUiState.Loading && _aiState.value !is AiUiState.Error) {
                        _aiState.value = remote?.let { AiUiState.Success(it) } ?: AiUiState.Idle
                    }
                }
        }
    }

    private fun unwrapAndReport(section: String, error: Throwable) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        Log.e(TAG, "Error observing $section", firestoreError ?: error)
        _events.tryEmit("Sync issue for $section: ${firestoreError?.localizedMessage ?: "check connection"}")
    }

    fun refreshDateIfNeeded() {
        _dateInfo.value = computeDateInfo()
    }

    fun toggleDarkMode() {
        val next = !_isDarkMode.value
        _isDarkMode.value = next
        repository.setDarkModePreference(next)
    }

    fun updatePriorityText(slot: Int, newText: String) {
        val current = _priorities.value.toMutableList()
        val index = current.indexOfFirst { it.slot == slot }
        if (index == -1) return
        val updated = current[index].copy(text = newText.take(300))
        current[index] = updated
        _priorities.value = current

        prioritySaveJobs[slot]?.cancel()
        prioritySaveJobs[slot] = viewModelScope.launch {
            delay(400L)
            repository.savePriority(updated).onFailure {
                _events.tryEmit("Couldn't save priority: ${it.localizedMessage ?: "error"}")
            }
        }
    }

    fun togglePriorityComplete(slot: Int) {
        val current = _priorities.value.toMutableList()
        val index = current.indexOfFirst { it.slot == slot }
        if (index == -1) return
        val updated = current[index].copy(isCompleted = !current[index].isCompleted)
        current[index] = updated
        _priorities.value = current

        prioritySaveJobs[slot]?.cancel()
        viewModelScope.launch {
            repository.savePriority(updated).onFailure {
                _events.tryEmit("Couldn't update priority: ${it.localizedMessage ?: "error"}")
            }
        }
    }

    fun addTask(title: String, timeSlot: String, priority: TaskPriority) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return
        viewModelScope.launch {
            repository.addTask(cleanTitle, timeSlot.trim(), priority)
                .onSuccess { _events.tryEmit("Task added") }
                .onFailure { _events.tryEmit("Couldn't add task: ${it.localizedMessage ?: "error"}") }
        }
    }

    fun updateTask(task: TaskItem) {
        if (task.title.trim().isEmpty()) return
        viewModelScope.launch {
            repository.updateTask(task)
                .onSuccess { _events.tryEmit("Task updated") }
                .onFailure { _events.tryEmit("Couldn't update task: ${it.localizedMessage ?: "error"}") }
        }
    }

    fun toggleTaskComplete(task: TaskItem) {
        viewModelScope.launch {
            repository.updateTask(task.copy(isCompleted = !task.isCompleted))
                .onFailure { _events.tryEmit("Couldn't update task: ${it.localizedMessage ?: "error"}") }
        }
    }

    fun deleteTask(taskId: String) {
        viewModelScope.launch {
            repository.deleteTask(taskId)
                .onSuccess { _events.tryEmit("Task removed") }
                .onFailure { _events.tryEmit("Couldn't delete task: ${it.localizedMessage ?: "error"}") }
        }
    }

    fun updateNoteText(newText: String) {
        isEditingNoteLocally = true
        _noteText.value = newText.take(50000)
        _noteSaveState.value = NoteSaveState.SAVING
        noteSaveJob?.cancel()
        noteSaveJob = viewModelScope.launch {
            delay(450L)
            repository.saveDailyNote(_noteText.value)
                .onSuccess {
                    _noteSaveState.value = NoteSaveState.SAVED
                    isEditingNoteLocally = false
                }
                .onFailure {
                    _noteSaveState.value = NoteSaveState.SAVED
                    isEditingNoteLocally = false
                    _events.tryEmit("Couldn't save notes: ${it.localizedMessage ?: "error"}")
                }
        }
    }

    fun appendNoteSnippet(snippet: String) {
        val current = _noteText.value
        val separator = when {
            current.isEmpty() -> ""
            current.endsWith("\n\n") -> ""
            current.endsWith("\n") -> "\n"
            else -> "\n\n"
        }
        updateNoteText(current + separator + snippet)
    }

    fun organizeWithAi() {
        val currentNotes = _noteText.value
        val currentTasks = tasks.value
        val currentPriorities = _priorities.value

        val hasAnyInput = currentNotes.isNotBlank() ||
            currentTasks.isNotEmpty() ||
            currentPriorities.any { it.text.isNotBlank() }

        if (!hasAnyInput) {
            _events.tryEmit("Add a few notes or tasks first for AI to organize.")
            return
        }

        viewModelScope.launch {
            _aiState.value = AiUiState.Loading
            try {
                noteSaveJob?.cancel()
                repository.saveDailyNote(currentNotes)
                _noteSaveState.value = NoteSaveState.SAVED
                isEditingNoteLocally = false

                val result = aiService.organizeAndPlan(
                    dateLabel = _dateInfo.value.fullDate,
                    priorities = currentPriorities,
                    tasks = currentTasks,
                    notes = currentNotes
                )
                latestSavedAiPlan = result
                _aiState.value = AiUiState.Success(result)
                repository.saveAiPlan(result).onFailure {
                    _events.tryEmit("Plan generated, but failed to sync to cloud.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI planning timed out", e)
                _aiState.value = AiUiState.Error(
                    "AI organization timed out. Please try again in a moment."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI planning failed", e)
                _aiState.value = AiUiState.Error(
                    e.localizedMessage ?: "Couldn't organize your plan right now."
                )
            }
        }
    }

    fun dismissAiError() {
        _aiState.value = latestSavedAiPlan?.let { AiUiState.Success(it) } ?: AiUiState.Idle
    }

    fun addSuggestedTask(suggested: SuggestedTask) {
        viewModelScope.launch {
            repository.addTask(suggested.title, suggested.timeSlot, suggested.priority)
                .onSuccess { _events.tryEmit("Added \"${suggested.title}\" to tasks") }
                .onFailure { _events.tryEmit("Couldn't add task: ${it.localizedMessage ?: "error"}") }
        }
    }

    fun addAllSuggestedTasks(suggested: List<SuggestedTask>) {
        if (suggested.isEmpty()) return
        val existingTitles = tasks.value.map { it.title.trim().lowercase(Locale.getDefault()) }.toSet()
        val toAdd = suggested.filter {
            it.title.trim().lowercase(Locale.getDefault()) !in existingTitles
        }
        if (toAdd.isEmpty()) {
            _events.tryEmit("All suggested tasks are already on your list")
            return
        }
        viewModelScope.launch {
            repository.addTasksBatch(toAdd)
                .onSuccess {
                    _events.tryEmit("Added ${toAdd.size} task${if (toAdd.size == 1) "" else "s"} to your plan")
                }
                .onFailure {
                    _events.tryEmit("Couldn't add tasks: ${it.localizedMessage ?: "error"}")
                }
        }
    }

    fun applyScheduleBlock(block: ScheduleBlock) {
        val startTime = block.timeSlot.substringBefore("–").substringBefore("-").trim()
        viewModelScope.launch {
            repository.addTask(block.activity, startTime, TaskPriority.MEDIUM)
                .onSuccess { _events.tryEmit("Added \"${block.activity}\" to schedule") }
                .onFailure { _events.tryEmit("Couldn't add schedule block: ${it.localizedMessage ?: "error"}") }
        }
    }

    fun buildMarkdownSummary(): String {
        val date = _dateInfo.value.fullDate
        val currentPriorities = _priorities.value.filter { it.text.isNotBlank() }
        val currentTasks = tasks.value
        val completedCount = currentTasks.count { it.isCompleted }
        val percent = if (currentTasks.isEmpty()) 0 else (completedCount * 100) / currentTasks.size
        val noteContent = _noteText.value.trim()
        val plan = (_aiState.value as? AiUiState.Success)?.result

        return buildString {
            appendLine("# Daily Work Plan — $date")
            appendLine()

            appendLine("## Top 3 Priorities")
            if (currentPriorities.isEmpty()) {
                appendLine("_No priorities recorded._")
            } else {
                currentPriorities.forEach { p ->
                    val check = if (p.isCompleted) "x" else " "
                    appendLine("- [$check] **${p.slot + 1}.** ${p.text.trim()}")
                }
            }
            appendLine()

            appendLine("## Time-Blocked Tasks ($completedCount/${currentTasks.size} • $percent%)")
            if (currentTasks.isEmpty()) {
                appendLine("_No tasks added._")
            } else {
                currentTasks.forEach { t ->
                    val check = if (t.isCompleted) "x" else " "
                    val time = if (t.timeSlot.isNotBlank()) "`${t.timeSlot}` " else ""
                    appendLine("- [$check] $time**[${t.priority.label}]** ${t.title}")
                }
            }
            appendLine()

            appendLine("## Scratchpad & Notes")
            if (noteContent.isEmpty()) {
                appendLine("_No notes captured._")
            } else {
                appendLine(noteContent)
            }

            if (plan != null) {
                appendLine()
                appendLine("## AI Plan & Takeaways")
                if (plan.summary.isNotBlank()) {
                    appendLine("> ${plan.summary}")
                    appendLine()
                }
                if (plan.keyTakeaways.isNotEmpty()) {
                    appendLine("### Key Takeaways")
                    plan.keyTakeaways.forEach { item -> appendLine("- $item") }
                    appendLine()
                }
                if (plan.timeBlocks.isNotEmpty()) {
                    appendLine("### Suggested Schedule")
                    plan.timeBlocks.forEach { block ->
                        val suffix = if (block.note.isNotBlank()) " — ${block.note}" else ""
                        appendLine("- **${block.timeSlot}**: ${block.activity}$suffix")
                    }
                }
            }
        }.trimEnd()
    }

    fun clearDay() {
        prioritySaveJobs.values.forEach { it.cancel() }
        prioritySaveJobs.clear()
        noteSaveJob?.cancel()
        isEditingNoteLocally = false

        _priorities.value = (0..2).map { PriorityItem(slot = it, text = "", isCompleted = false) }
        _noteText.value = ""
        _noteSaveState.value = NoteSaveState.SAVED
        latestSavedAiPlan = null
        _aiState.value = AiUiState.Idle

        viewModelScope.launch {
            repository.clearDay()
                .onSuccess { _events.tryEmit("Ready for a fresh day") }
                .onFailure { _events.tryEmit("Couldn't clear day: ${it.localizedMessage ?: "error"}") }
        }
    }

    private fun sortTasks(list: List<TaskItem>): List<TaskItem> {
        return list.sortedWith(
            compareBy<TaskItem> { it.isCompleted }
                .thenBy { parseTimeSlotMinutes(it.timeSlot) }
                .thenBy { it.createdAt }
        )
    }

    private fun parseTimeSlotMinutes(slot: String): Int {
        val clean = slot.trim().uppercase(Locale.getDefault())
        if (clean.isEmpty()) return Int.MAX_VALUE
        val match = Regex("""^(\d{1,2})(?::(\d{2}))?\s*(AM|PM)?""").find(clean)
            ?: return Int.MAX_VALUE - 1
        val rawHour = match.groupValues[1].toIntOrNull() ?: return Int.MAX_VALUE - 1
        val minute = match.groupValues[2].toIntOrNull() ?: 0
        val period = match.groupValues[3]
        val hour24 = when {
            period == "PM" && rawHour < 12 -> rawHour + 12
            period == "AM" && rawHour == 12 -> 0
            else -> rawHour
        }
        return hour24 * 60 + minute
    }

    private fun computeDateInfo(): DateDisplayInfo {
        val now = Date()
        val dayFmt = SimpleDateFormat("EEEE", Locale.getDefault())
        val shortFmt = SimpleDateFormat("MMM d", Locale.getDefault())
        val fullFmt = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault())
        return DateDisplayInfo(
            dayOfWeek = dayFmt.format(now),
            shortDate = shortFmt.format(now),
            fullDate = fullFmt.format(now)
        )
    }
}

private fun FirestoreDailyPlanRepository.tasksOrEmptyFlow() = observeTasks()
