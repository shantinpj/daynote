package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AiPlanResult
import com.example.data.model.AiUiState
import com.example.data.model.ScheduleBlock
import com.example.data.model.SuggestedTask
import com.example.ui.theme.DayNoteThemeExtras

@Composable
fun AiOutputCard(
    aiState: AiUiState,
    onRetry: () -> Unit,
    onDismissError: () -> Unit,
    onAddSuggestedTask: (SuggestedTask) -> Unit,
    onAddAllSuggestedTasks: (List<SuggestedTask>) -> Unit,
    onApplyScheduleBlock: (ScheduleBlock) -> Unit,
    modifier: Modifier = Modifier
) {
    val extra = DayNoteThemeExtras.colors

    when (aiState) {
        AiUiState.Idle -> Unit

        AiUiState.Loading -> {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = extra.aiContainer.copy(alpha = if (extra.isDark) 0.45f else 0.7f),
                border = BorderStroke(1.dp, extra.aiContainerBorder),
                modifier = modifier
                    .fillMaxWidth()
                    .testTag("ai_loading_card")
            ) {
                Row(
                    modifier = Modifier.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CircularProgressIndicator(
                        color = extra.aiAccent,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(24.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.ai_organizing),
                            style = MaterialTheme.typography.titleSmall,
                            color = extra.aiOnContainer
                        )
                        Text(
                            text = "Extracting tasks, building time blocks & summarizing takeaways…",
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.aiOnContainer.copy(alpha = 0.78f)
                        )
                    }
                }
            }
        }

        is AiUiState.Error -> {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                modifier = modifier
                    .fillMaxWidth()
                    .testTag("ai_error_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(20.dp)
                        )
                        Text(
                            text = aiState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onDismissError) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Dismiss error",
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        TextButton(
                            onClick = onRetry,
                            modifier = Modifier.testTag("ai_retry_button")
                        ) {
                            Text(
                                text = stringResource(R.string.ai_retry),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }

        is AiUiState.Success -> {
            AiPlanSuccessCard(
                result = aiState.result,
                onAddSuggestedTask = onAddSuggestedTask,
                onAddAllSuggestedTasks = onAddAllSuggestedTasks,
                onApplyScheduleBlock = onApplyScheduleBlock,
                modifier = modifier
            )
        }
    }
}

@Composable
private fun AiPlanSuccessCard(
    result: AiPlanResult,
    onAddSuggestedTask: (SuggestedTask) -> Unit,
    onAddAllSuggestedTasks: (List<SuggestedTask>) -> Unit,
    onApplyScheduleBlock: (ScheduleBlock) -> Unit,
    modifier: Modifier = Modifier
) {
    val extra = DayNoteThemeExtras.colors

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = extra.aiContainer.copy(alpha = if (extra.isDark) 0.4f else 0.65f),
        border = BorderStroke(1.dp, extra.aiContainerBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("ai_result_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Card Header
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(extra.aiAccent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = extra.aiAccent,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.ai_plan_card_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = extra.aiOnContainer
                )
            }

            if (result.summary.isNotBlank()) {
                Text(
                    text = result.summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // Key Takeaways
            if (result.keyTakeaways.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, extra.aiContainerBorder.copy(alpha = 0.6f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.ai_takeaways_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = extra.aiOnContainer
                        )
                        result.keyTakeaways.forEach { takeaway ->
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 7.dp)
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(extra.aiAccent)
                                )
                                Text(
                                    text = takeaway,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            // Extracted Actionable Tasks
            if (result.extractedTasks.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, extra.aiContainerBorder.copy(alpha = 0.6f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.ai_tasks_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = extra.aiOnContainer,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { onAddAllSuggestedTasks(result.extractedTasks) },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = extra.aiAccent,
                                    contentColor = MaterialTheme.colorScheme.onSecondary
                                ),
                                modifier = Modifier.testTag("ai_add_all_tasks_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.PlaylistAdd,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.ai_add_all),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }

                        result.extractedTasks.forEachIndexed { idx, task ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = task.title,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (task.timeSlot.isNotBlank()) {
                                            Text(
                                                text = task.timeSlot,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        PriorityBadge(priority = task.priority)
                                    }
                                }
                                IconButton(
                                    onClick = { onAddSuggestedTask(task) },
                                    modifier = Modifier.testTag("ai_add_task_$idx")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = "Add task to plan",
                                        tint = extra.aiAccent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            if (idx < result.extractedTasks.lastIndex) {
                                HorizontalDivider(thickness = 1.dp, color = extra.borderSubtle.copy(alpha = 0.7f))
                            }
                        }
                    }
                }
            }

            // Suggested Time-Blocked Schedule
            if (result.timeBlocks.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, extra.aiContainerBorder.copy(alpha = 0.6f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Schedule,
                                contentDescription = null,
                                tint = extra.aiAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.ai_schedule_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = extra.aiOnContainer
                            )
                        }

                        result.timeBlocks.forEachIndexed { idx, block ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    if (block.timeSlot.isNotBlank()) {
                                        Text(
                                            text = block.timeSlot,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = extra.aiAccent
                                        )
                                    }
                                    Text(
                                        text = block.activity,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (block.note.isNotBlank()) {
                                        Text(
                                            text = block.note,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onApplyScheduleBlock(block) },
                                    modifier = Modifier.testTag("ai_apply_block_$idx")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = "Add time block to tasks",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            if (idx < result.timeBlocks.lastIndex) {
                                Spacer(modifier = Modifier.height(2.dp))
                                HorizontalDivider(thickness = 1.dp, color = extra.borderSubtle.copy(alpha = 0.7f))
                                Spacer(modifier = Modifier.height(2.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
