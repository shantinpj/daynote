package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AiUiState
import com.example.data.model.ScheduleBlock
import com.example.data.model.SuggestedTask
import com.example.ui.state.NoteSaveState
import com.example.ui.theme.DayNoteThemeExtras
import com.example.ui.theme.MonoFontFamily

private data class NoteSnippet(val label: String, val template: String)

private val NOTE_SNIPPETS = listOf(
    NoteSnippet("Meeting", "## Meeting Notes\n- Topic: \n- Decisions: \n- Follow-ups: "),
    NoteSnippet("Todo", "- [ ] "),
    NoteSnippet("Ideas", "## Ideas\n- "),
    NoteSnippet("Reflection", "## Daily Reflection\n- Wins: \n- Carry over: ")
)

@Composable
fun NotesAndAiPane(
    noteText: String,
    noteSaveState: NoteSaveState,
    aiState: AiUiState,
    onNoteChange: (String) -> Unit,
    onInsertSnippet: (String) -> Unit,
    onOrganizeWithAi: () -> Unit,
    onDismissAiError: () -> Unit,
    onAddSuggestedTask: (SuggestedTask) -> Unit,
    onAddAllSuggestedTasks: (List<SuggestedTask>) -> Unit,
    onApplyScheduleBlock: (ScheduleBlock) -> Unit,
    modifier: Modifier = Modifier
) {
    val extra = DayNoteThemeExtras.colors
    val wordCount = remember(noteText) {
        noteText.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
    }
    val isAiLoading = aiState is AiUiState.Loading

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Section Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.EditNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(19.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.scratchpad_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = stringResource(R.string.scratchpad_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Markdown-friendly Quick Notes Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, extra.borderSubtle),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("scratchpad_card")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Quick-insert template chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NOTE_SNIPPETS.forEach { snippet ->
                        OutlinedButton(
                            onClick = { onInsertSnippet(snippet.template) },
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, extra.borderSubtle),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            modifier = Modifier.testTag("snippet_chip_${snippet.label.lowercase()}")
                        ) {
                            Text(
                                text = "+ ${snippet.label}",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(extra.borderSubtle.copy(alpha = 0.7f))
                )

                // Clean multi-line editor
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 210.dp)
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    if (noteText.isEmpty()) {
                        Text(
                            text = stringResource(R.string.scratchpad_placeholder),
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontFamily = MonoFontFamily
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                        )
                    }
                    BasicTextField(
                        value = noteText,
                        onValueChange = onNoteChange,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 180.dp)
                            .testTag("scratchpad_notes_input")
                    )
                }

                // Subtle footer with word count & auto-save status
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(
                                if (noteSaveState == NoteSaveState.SAVED) extra.successAccent
                                else MaterialTheme.colorScheme.primary
                            )
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (noteSaveState == NoteSaveState.SAVED) {
                            stringResource(R.string.saved_status)
                        } else {
                            stringResource(R.string.saving_status)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "$wordCount word${if (wordCount == 1) "" else "s"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Prominent AI Organize & Plan action button
        Button(
            onClick = onOrganizeWithAi,
            enabled = !isAiLoading,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = extra.aiAccent,
                contentColor = MaterialTheme.colorScheme.onSecondary,
                disabledContainerColor = extra.aiAccent.copy(alpha = 0.55f),
                disabledContentColor = MaterialTheme.colorScheme.onSecondary
            ),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("ai_organize_button")
        ) {
            if (isAiLoading) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.onSecondary,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.ai_organizing),
                    style = MaterialTheme.typography.labelLarge
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(19.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.ai_organize_button),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }

        AnimatedVisibility(visible = aiState !is AiUiState.Idle) {
            AiOutputCard(
                aiState = aiState,
                onRetry = onOrganizeWithAi,
                onDismissError = onDismissAiError,
                onAddSuggestedTask = onAddSuggestedTask,
                onAddAllSuggestedTasks = onAddAllSuggestedTasks,
                onApplyScheduleBlock = onApplyScheduleBlock
            )
        }
    }
}
