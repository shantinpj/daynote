package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.AiUiState
import com.example.data.model.PriorityItem
import com.example.data.model.ScheduleBlock
import com.example.data.model.SuggestedTask
import com.example.data.model.TaskItem
import com.example.data.model.TaskPriority
import com.example.ui.components.EmptyTasksState
import com.example.ui.components.HeaderBar
import com.example.ui.components.NotesAndAiPane
import com.example.ui.components.TaskEditorDialog
import com.example.ui.components.TaskItemCard
import com.example.ui.components.TaskSectionHeaderAndProgress
import com.example.ui.components.TopPrioritiesCard
import com.example.ui.state.DailyPlanViewModel
import com.example.ui.state.NoteSaveState
import com.example.ui.theme.DayNoteThemeExtras

@Composable
fun DayNoteScreen(
    viewModel: DailyPlanViewModel,
    onSignOutClick: () -> Unit
) {
    val context = LocalContext.current
    val dateInfo by viewModel.dateInfo.collectAsStateWithLifecycle()
    val isDarkMode by viewModel.isDarkMode.collectAsStateWithLifecycle()
    val priorities by viewModel.priorities.collectAsStateWithLifecycle()
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val noteText by viewModel.noteText.collectAsStateWithLifecycle()
    val noteSaveState by viewModel.noteSaveState.collectAsStateWithLifecycle()
    val aiState by viewModel.aiState.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Work Plan, 1 = Notes & AI
    var showTaskDialog by remember { mutableStateOf(false) }
    var editingTask by remember { mutableStateOf<TaskItem?>(null) }
    var showClearDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.refreshDateIfNeeded()
        viewModel.events.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val copiedMessage = stringResource(R.string.copied_markdown_toast)
    var exportTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(exportTick) {
        if (exportTick > 0) {
            snackbarHostState.showSnackbar(copiedMessage)
        }
    }

    val openNewTaskDialog = {
        editingTask = null
        showTaskDialog = true
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isTwoColumn = maxWidth >= 720.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            floatingActionButton = {
                if (!isTwoColumn && selectedTab == 0) {
                    FloatingActionButton(
                        onClick = openNewTaskDialog,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .imePadding()
                            .testTag("fab_add_task")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.add_task)
                        )
                    }
                }
            },
            topBar = {
                HeaderBar(
                    dateInfo = dateInfo,
                    isDarkMode = isDarkMode,
                    isCompact = !isTwoColumn,
                    onToggleTheme = viewModel::toggleDarkMode,
                    onExportSummary = {
                        val markdown = viewModel.buildMarkdownSummary()
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("Daily Work Plan", markdown))
                        exportTick++
                    },
                    onClearDayClick = { showClearDialog = true },
                    onSignOutClick = onSignOutClick
                )
            }
        ) { innerPadding ->
            if (isTwoColumn) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .imePadding()
                ) {
                    // Left Column: Daily Work Plan
                    DailyWorkPlanColumn(
                        priorities = priorities,
                        tasks = tasks,
                        onPriorityTextChange = viewModel::updatePriorityText,
                        onPriorityToggle = viewModel::togglePriorityComplete,
                        onAddTaskClick = openNewTaskDialog,
                        onTaskToggle = viewModel::toggleTaskComplete,
                        onTaskEdit = { task ->
                            editingTask = task
                            showTaskDialog = true
                        },
                        onTaskDelete = { viewModel.deleteTask(it.id) },
                        modifier = Modifier
                            .weight(1.08f)
                            .fillMaxHeight()
                    )

                    VerticalDivider(
                        thickness = 1.dp,
                        color = DayNoteThemeExtras.colors.borderSubtle
                    )

                    // Right Column: Scratchpad & AI Assistant
                    Box(
                        modifier = Modifier
                            .weight(0.92f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 20.dp)
                    ) {
                        NotesAndAiPane(
                            noteText = noteText,
                            noteSaveState = noteSaveState,
                            aiState = aiState,
                            onNoteChange = viewModel::updateNoteText,
                            onInsertSnippet = viewModel::appendNoteSnippet,
                            onOrganizeWithAi = viewModel::organizeWithAi,
                            onDismissAiError = viewModel::dismissAiError,
                            onAddSuggestedTask = viewModel::addSuggestedTask,
                            onAddAllSuggestedTasks = viewModel::addAllSuggestedTasks,
                            onApplyScheduleBlock = viewModel::applyScheduleBlock
                        )
                    }
                }
            } else {
                // Compact single-column layout with crisp segmented switcher
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .imePadding()
                ) {
                    CompactPaneSwitcher(
                        selectedTab = selectedTab,
                        taskCount = tasks.count { !it.isCompleted },
                        hasAiPlan = aiState is AiUiState.Success,
                        onSelectTab = { selectedTab = it },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )

                    if (selectedTab == 0) {
                        DailyWorkPlanColumn(
                            priorities = priorities,
                            tasks = tasks,
                            onPriorityTextChange = viewModel::updatePriorityText,
                            onPriorityToggle = viewModel::togglePriorityComplete,
                            onAddTaskClick = openNewTaskDialog,
                            onTaskToggle = viewModel::toggleTaskComplete,
                            onTaskEdit = { task ->
                                editingTask = task
                                showTaskDialog = true
                            },
                            onTaskDelete = { viewModel.deleteTask(it.id) },
                            bottomPadding = 88.dp,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp)
                        ) {
                            NotesAndAiPane(
                                noteText = noteText,
                                noteSaveState = noteSaveState,
                                aiState = aiState,
                                onNoteChange = viewModel::updateNoteText,
                                onInsertSnippet = viewModel::appendNoteSnippet,
                                onOrganizeWithAi = viewModel::organizeWithAi,
                                onDismissAiError = viewModel::dismissAiError,
                                onAddSuggestedTask = viewModel::addSuggestedTask,
                                onAddAllSuggestedTasks = viewModel::addAllSuggestedTasks,
                                onApplyScheduleBlock = viewModel::applyScheduleBlock
                            )
                        }
                    }
                }
            }
        }
    }

    if (showTaskDialog) {
        TaskEditorDialog(
            initialTask = editingTask,
            onDismiss = { showTaskDialog = false },
            onConfirm = { title, timeSlot, priority ->
                val current = editingTask
                if (current == null) {
                    viewModel.addTask(title, timeSlot, priority)
                } else {
                    viewModel.updateTask(
                        current.copy(
                            title = title,
                            timeSlot = timeSlot,
                            priority = priority
                        )
                    )
                }
                showTaskDialog = false
            }
        )
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            shape = RoundedCornerShape(20.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = stringResource(R.string.clear_day_title),
                    style = MaterialTheme.typography.headlineSmall
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.clear_day_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearDialog = false },
                    modifier = Modifier.testTag("clear_day_cancel_button")
                ) {
                    Text(stringResource(R.string.cancel))
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearDay()
                        showClearDialog = false
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("clear_day_confirm_button")
                ) {
                    Text(stringResource(R.string.clear_day_confirm))
                }
            }
        )
    }
}

@Composable
private fun DailyWorkPlanColumn(
    priorities: List<PriorityItem>,
    tasks: List<TaskItem>,
    onPriorityTextChange: (slot: Int, text: String) -> Unit,
    onPriorityToggle: (slot: Int) -> Unit,
    onAddTaskClick: () -> Unit,
    onTaskToggle: (TaskItem) -> Unit,
    onTaskEdit: (TaskItem) -> Unit,
    onTaskDelete: (TaskItem) -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: androidx.compose.ui.unit.Dp = 32.dp
) {
    val completedCount = tasks.count { it.isCompleted }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = bottomPadding
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "top_priorities") {
            TopPrioritiesCard(
                priorities = priorities,
                onTextChange = onPriorityTextChange,
                onToggleComplete = onPriorityToggle
            )
        }

        item(key = "task_header_progress") {
            Spacer(modifier = Modifier.height(4.dp))
            TaskSectionHeaderAndProgress(
                totalTasks = tasks.size,
                completedTasks = completedCount,
                onAddTaskClick = onAddTaskClick
            )
        }

        if (tasks.isEmpty()) {
            item(key = "empty_tasks") {
                EmptyTasksState(onAddTaskClick = onAddTaskClick)
            }
        } else {
            items(
                items = tasks,
                key = { it.id }
            ) { task ->
                TaskItemCard(
                    task = task,
                    onToggleComplete = { onTaskToggle(task) },
                    onEdit = { onTaskEdit(task) },
                    onDelete = { onTaskDelete(task) },
                    modifier = Modifier.animateItem()
                )
            }
        }
    }
}

@Composable
private fun CompactPaneSwitcher(
    selectedTab: Int,
    taskCount: Int,
    hasAiPlan: Boolean,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val extra = DayNoteThemeExtras.colors

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f),
        border = BorderStroke(1.dp, extra.borderSubtle),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SwitcherPill(
                selected = selectedTab == 0,
                label = stringResource(R.string.tab_work_plan),
                icon = Icons.Outlined.CheckBox,
                badgeText = if (taskCount > 0) "$taskCount" else null,
                showAccentDot = false,
                onClick = { onSelectTab(0) },
                testTag = "tab_work_plan",
                modifier = Modifier.weight(1f)
            )
            SwitcherPill(
                selected = selectedTab == 1,
                label = stringResource(R.string.tab_notes_ai),
                icon = Icons.Outlined.EditNote,
                badgeText = null,
                showAccentDot = hasAiPlan,
                onClick = { onSelectTab(1) },
                testTag = "tab_notes_ai",
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun SwitcherPill(
    selected: Boolean,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    badgeText: String?,
    showAccentDot: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val extra = DayNoteThemeExtras.colors

    Surface(
        shape = RoundedCornerShape(9.dp),
        color = if (selected) MaterialTheme.colorScheme.surface else androidx.compose.ui.graphics.Color.Transparent,
        shadowElevation = if (selected) 1.dp else 0.dp,
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            if (badgeText != null) {
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    shape = CircleShape,
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            if (showAccentDot) {
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(extra.aiAccent)
                )
            }
        }
    }
}
