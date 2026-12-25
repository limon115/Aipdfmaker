package com.example.ui.screens.processing

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.work.WorkInfo
import com.example.ui.components.glass.GlassBackground
import com.example.ui.components.glass.GlassCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProcessingScreen(
    viewModel: ProcessingViewModel = viewModel(),
    projectId: Int,
    onProcessingFinished: (com.example.domain.models.BlueprintSummary?) -> Unit,
    onNavigateBack: () -> Unit
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.startProcessing(context, projectId)
    }

    LaunchedEffect(state.isFinished) {
        if (state.isFinished) {
            onProcessingFinished(state.blueprintSummary)
        }
    }

    val progressAnim = remember { Animatable(0f) }
    LaunchedEffect(state.workState) {
        when (state.workState) {
            WorkInfo.State.RUNNING, WorkInfo.State.ENQUEUED, null -> {
                if (progressAnim.value < 0.95f) {
                    launch { progressAnim.animateTo(0.40f, animationSpec = tween(800, easing = FastOutSlowInEasing)) }
                    delay(800)
                    launch { progressAnim.animateTo(0.85f, animationSpec = tween(3000, easing = LinearOutSlowInEasing)) }
                    delay(3000)
                    launch { progressAnim.animateTo(0.95f, animationSpec = tween(8000, easing = LinearOutSlowInEasing)) }
                }
            }
            WorkInfo.State.SUCCEEDED -> {
                progressAnim.animateTo(1f, animationSpec = tween(400))
            }
            WorkInfo.State.FAILED -> {}
            else -> {}
        }
    }

    val phaseLabels = listOf("Loading", "Extracting", "Analyzing", "Building")
    val fallbackSteps = listOf(
        "File loaded",
        "Extracting raw text...",
        "Building blueprint",
        "Generating LaTeX notes"
    )
    var statusIndex by remember { mutableStateOf(1) }

    LaunchedEffect(state.workState) {
        while (state.workState != WorkInfo.State.SUCCEEDED && state.workState != WorkInfo.State.FAILED) {
            delay(2500)
            statusIndex = ((statusIndex + 1) % fallbackSteps.size).coerceAtLeast(1)
        }
    }

    val isFailed = state.workState == WorkInfo.State.FAILED
    val isSucceeded = state.workState == WorkInfo.State.SUCCEEDED

    val ringColor = when {
        isFailed -> MaterialTheme.colorScheme.error
        isSucceeded -> Color(0xFF10B981)
        else -> MaterialTheme.colorScheme.primary
    }

    val displayedChecklist = remember(state.checklist, statusIndex, isSucceeded, isFailed) {
        if (state.checklist.isNotEmpty()) {
            state.checklist
        } else {
            fallbackSteps.mapIndexed { idx, title ->
                val stepState = when {
                    isSucceeded -> StepState.COMPLETED
                    isFailed && idx == statusIndex -> StepState.FAILED
                    idx < statusIndex -> StepState.COMPLETED
                    idx == statusIndex -> StepState.IN_PROGRESS
                    else -> StepState.PENDING
                }
                ChecklistItem(title, stepState)
            }
        }
    }

    val ringCaption = when {
        isFailed -> "Failed"
        isSucceeded -> "Complete"
        else -> displayedChecklist.firstOrNull { it.state == StepState.IN_PROGRESS }?.title
            ?.substringBefore(" ")
            ?: phaseLabels[statusIndex.coerceIn(0, phaseLabels.lastIndex)]
    }

    GlassBackground(modifier = Modifier.fillMaxSize()) {
        Scaffold(containerColor = Color.Transparent) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = when {
                        isFailed -> "Processing Failed"
                        isSucceeded -> "Blueprint Ready"
                        else -> "Processing Document"
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = when {
                        isFailed -> state.errorMessage ?: "Something went wrong."
                        isSucceeded -> "All steps completed."
                        else -> "This may take a moment depending on document size."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.weight(1f))

                // Single clean circular progress ring
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(216.dp)
                ) {
                    CircularProgressIndicator(
                        progress = { progressAnim.value },
                        modifier = Modifier.fillMaxSize(),
                        color = ringColor,
                        trackColor = ringColor.copy(alpha = 0.16f),
                        strokeWidth = 10.dp,
                        strokeCap = StrokeCap.Round
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "${(progressAnim.value * 100).toInt()}%",
                            style = MaterialTheme.typography.displayMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        AnimatedContent(
                            targetState = ringCaption,
                            transitionSpec = {
                                fadeIn(tween(300)) togetherWith fadeOut(tween(300))
                            },
                            label = "ring_caption"
                        ) { label ->
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(32.dp))

                // Frosted Glass Step Checklist Card
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        displayedChecklist.forEach { item ->
                            ChecklistRow(item = item)
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                if (isFailed) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { viewModel.retry(context, projectId) },
                            shape = RoundedCornerShape(28.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                        ) {
                            Text(
                                text = "Retry",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = onNavigateBack,
                            shape = RoundedCornerShape(28.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                        ) {
                            Text(
                                text = "Go Back",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onNavigateBack,
                            shape = RoundedCornerShape(28.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                        ) {
                            Text(
                                text = "Run in Background",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                viewModel.cancelProcessing(context, projectId)
                                onNavigateBack()
                            },
                            shape = RoundedCornerShape(28.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.7f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                        ) {
                            Text(
                                text = "Cancel",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
fun ChecklistRow(item: ChecklistItem) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(26.dp),
            contentAlignment = Alignment.Center
        ) {
            when (item.state) {
                StepState.COMPLETED -> {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF16A34A).copy(alpha = 0.14f))
                            .border(1.5.dp, Color(0xFF16A34A), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Completed",
                            tint = Color(0xFF16A34A),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                StepState.IN_PROGRESS -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                        strokeWidth = 2.5.dp,
                        strokeCap = StrokeCap.Round
                    )
                }
                StepState.PENDING -> {
                    Icon(
                        imageVector = Icons.Outlined.Schedule,
                        contentDescription = "Pending",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.size(20.dp)
                    )
                }
                StepState.FAILED -> {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.error),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "!",
                            color = MaterialTheme.colorScheme.onError,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.bodyMedium,
            color = when (item.state) {
                StepState.IN_PROGRESS -> MaterialTheme.colorScheme.primary
                StepState.FAILED -> MaterialTheme.colorScheme.error
                StepState.PENDING -> MaterialTheme.colorScheme.onSurfaceVariant
                StepState.COMPLETED -> MaterialTheme.colorScheme.onSurface
            },
            fontWeight = if (item.state == StepState.IN_PROGRESS || item.state == StepState.FAILED) {
                FontWeight.SemiBold
            } else {
                FontWeight.Normal
            }
        )
    }
}
