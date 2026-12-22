package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.Player
import com.example.ui.components.AvatarBadge
import com.example.ui.components.GoldAccentPill
import com.example.ui.components.TimerRing
import com.example.ui.theme.ChoiceBronze
import com.example.ui.theme.ChoiceEmerald
import com.example.ui.theme.ChoiceTeal
import com.example.ui.theme.EmeraldDeep
import com.example.ui.theme.ErrorContainer
import com.example.ui.theme.ErrorTerracotta
import com.example.ui.theme.GoldAntique
import com.example.ui.theme.GoldBright
import com.example.ui.theme.GoldSoft
import com.example.ui.theme.SuccessContainer
import com.example.ui.theme.SuccessGreen
import com.example.viewmodel.MajlisUiState
import com.example.viewmodel.SessionPhase

@Composable
fun GamePlayScreen(
    state: MajlisUiState,
    onSubmitAnswer: (Int) -> Unit,
    onAdvanceFromReveal: () -> Unit,
    onStartNewRoom: () -> Unit,
    onExitToHome: () -> Unit,
    contentPadding: PaddingValues
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding),
        contentAlignment = Alignment.TopCenter
    ) {
        when (state.phase) {
            SessionPhase.QUESTION_ACTIVE -> ActiveQuestionContent(
                state = state,
                onSelectOption = onSubmitAnswer,
                onExit = onExitToHome
            )
            SessionPhase.QUESTION_REVEAL -> QuestionRevealContent(
                state = state,
                onNext = onAdvanceFromReveal,
                onExit = onExitToHome
            )
            SessionPhase.PODIUM -> PodiumContent(
                state = state,
                onStartNewRoom = onStartNewRoom,
                onExitToHome = onExitToHome
            )
            else -> Unit
        }
    }
}

@Composable
private fun ActiveQuestionContent(
    state: MajlisUiState,
    onSelectOption: (Int) -> Unit,
    onExit: () -> Unit
) {
    val question = state.activeQuestion ?: return
    val myPlayer = state.currentUserPlayer
    val optionColors = listOf(ChoiceEmerald, ChoiceBronze, ChoiceTeal)
    val optionBadges = listOf("أ", "ب", "ج")

    Column(
        modifier = Modifier
            .widthIn(max = 600.dp)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header row: progress + timer + exit
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "السؤال ${question.questionNumber} من ${question.totalQuestions}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "${question.categoryAr} • ${question.topicAr}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            TimerRing(
                remainingMillis = state.remainingMillis,
                totalMillis = state.questionDurationMillis
            )

            IconButton(
                onClick = onExit,
                modifier = Modifier.testTag("active_exit_button")
            ) {
                Icon(Icons.Filled.Close, contentDescription = "خروج")
            }
        }

        LinearProgressIndicator(
            progress = { question.questionNumber.toFloat() / question.totalQuestions.toFloat() },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(50)),
            color = MaterialTheme.colorScheme.secondary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (myPlayer != null) {
                AvatarBadge(avatarId = myPlayer.avatarId, size = 36.dp)
                Text(
                    text = "${myPlayer.name} • ${myPlayer.score} نقطة",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f)
                )
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }

            if (!state.isWeeklyMode && state.players.size > 1) {
                GoldAccentPill(
                    text = "أجاب ${state.answeredCountForCurrentQuestion} من ${state.players.size}"
                )
            } else {
                GoldAccentPill(text = question.levelAr)
            }
        }

        // Question Card (High contrast, large readable Arabic font)
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 26.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = question.text,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        lineHeight = MaterialTheme.typography.headlineMedium.lineHeight
                    ),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("active_question_text")
                )
            }
        }

        // 3 Large Tactile Answer Buttons (accessible for elders & kids)
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            question.options.forEachIndexed { index, optionText ->
                val baseBg = optionColors[index % optionColors.size]
                val isSelected = state.hasCurrentUserAnswered && state.selectedOptionForCurrentTurn == index
                val isDimmed = state.hasCurrentUserAnswered && !isSelected
                val bg = if (isDimmed) baseBg.copy(alpha = 0.45f) else baseBg
                val badge = optionBadges.getOrElse(index) { "${index + 1}" }

                Surface(
                    onClick = { onSelectOption(index) },
                    enabled = !state.hasCurrentUserAnswered,
                    shape = RoundedCornerShape(20.dp),
                    color = bg,
                    border = if (isSelected) BorderStroke(3.dp, GoldBright) else null,
                    shadowElevation = if (isDimmed) 0.dp else 3.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("answer_option_$index")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = "إجابتك المختارة",
                                    tint = GoldBright,
                                    modifier = Modifier.size(24.dp)
                                )
                            } else {
                                Text(
                                    text = badge,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                        Text(
                            text = optionText,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Calm locked-in waiting banner in live online mode
        if (state.hasCurrentUserAnswered && !state.isWeeklyMode) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("answer_locked_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.HourglassTop,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = "تم تثبيت إجابتك — بانتظار بقية المشاركين أو انتهاء الوقت…",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun QuestionRevealContent(
    state: MajlisUiState,
    onNext: () -> Unit,
    onExit: () -> Unit
) {
    val revealed = state.revealedQuestion ?: return
    val context = LocalContext.current
    val myOutcome = revealed.playerOutcomes.firstOrNull { it.playerId == state.currentUserId }
        ?: revealed.playerOutcomes.singleOrNull()
    val isLastQuestion = revealed.questionNumber >= revealed.totalQuestions
    val canAdvance = state.isCurrentUserHost || state.isWeeklyMode

    Column(
        modifier = Modifier
            .widthIn(max = 600.dp)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            GoldAccentPill(text = "نتيجة السؤال ${revealed.questionNumber} من ${revealed.totalQuestions}")
            IconButton(
                onClick = onExit,
                modifier = Modifier.testTag("reveal_exit_button")
            ) {
                Icon(Icons.Filled.Close, contentDescription = "إنهاء")
            }
        }

        // Current player's personal feedback banner
        if (myOutcome != null) {
            val isCorrect = myOutcome.isCorrect
            val bannerBg = if (isCorrect) SuccessContainer else ErrorContainer
            val bannerFg = if (isCorrect) SuccessGreen else ErrorTerracotta
            val headline = when {
                isCorrect -> stringResource(R.string.status_correct)
                myOutcome.selectedIndex == null -> stringResource(R.string.status_timeout)
                else -> stringResource(R.string.status_wrong)
            }
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = bannerBg),
                border = BorderStroke(1.5.dp, bannerFg.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = if (isCorrect) Icons.Filled.CheckCircle else Icons.Filled.Close,
                        contentDescription = null,
                        tint = bannerFg,
                        modifier = Modifier.size(36.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = headline,
                            style = MaterialTheme.typography.titleLarge,
                            color = bannerFg
                        )
                        if (isCorrect) {
                            Text(
                                text = "+${myOutcome.pointsEarned} نقطة (منها +${myOutcome.speedBonus} مكافأة سرعة)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = bannerFg
                            )
                        }
                    }
                }
            }
        }

        // Correct Answer Card
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.5.dp, SuccessGreen.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = revealed.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.label_correct_answer),
                    style = MaterialTheme.typography.labelMedium,
                    color = SuccessGreen
                )
                Text(
                    text = revealed.correctText,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("revealed_correct_answer")
                )

                // Strictly show Quick Fact ONLY when present in facts.json
                if (!revealed.quickFact.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = GoldSoft,
                        border = BorderStroke(1.dp, GoldAntique.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lightbulb,
                                contentDescription = null,
                                tint = GoldAntique,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = stringResource(R.string.label_quick_fact),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = EmeraldDeep
                                )
                                Text(
                                    text = revealed.quickFact,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = EmeraldDeep
                                )
                            }
                        }
                    }
                }

                // Source link button (if present on question)
                if (!revealed.sourceLink.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(revealed.sourceLink))
                                context.startActivity(intent)
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .height(50.dp)
                            .testTag("open_source_link_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(stringResource(R.string.action_open_source))
                    }
                }
            }
        }

        // Standings Card
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.label_standings),
                    style = MaterialTheme.typography.titleLarge
                )
                state.sortedPlayers.forEachIndexed { idx, player ->
                    val outcome = revealed.playerOutcomes.firstOrNull { it.playerId == player.id }
                    val isMe = player.id == state.currentUserId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isMe) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "${idx + 1}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        AvatarBadge(avatarId = player.avatarId, size = 38.dp, highlighted = isMe)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isMe) "${player.name} (أنت)" else player.name,
                                style = MaterialTheme.typography.titleMedium
                            )
                            if (outcome != null && outcome.pointsEarned > 0) {
                                Text(
                                    text = "+${outcome.pointsEarned} نقطة (سرعة +${outcome.speedBonus})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SuccessGreen
                                )
                            } else if (outcome != null) {
                                Text(
                                    text = if (outcome.selectedIndex == null) "انتهى الوقت" else "إجابة خاطئة",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ErrorTerracotta
                                )
                            }
                        }
                        Text(
                            text = "${player.score}",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // Host Next CTA OR Guest Waiting Card
        if (canAdvance) {
            Button(
                onClick = onNext,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(62.dp)
                    .testTag("next_question_button"),
                shape = RoundedCornerShape(18.dp)
            ) {
                Text(
                    text = if (isLastQuestion) {
                        stringResource(R.string.action_show_podium)
                    } else {
                        stringResource(R.string.action_next_question)
                    },
                    style = MaterialTheme.typography.titleLarge
                )
                Spacer(modifier = Modifier.size(8.dp))
                Icon(
                    imageVector = if (isLastQuestion) Icons.Filled.EmojiEvents else Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null
                )
            }
        } else {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("guest_waiting_next_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.HourglassTop,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = if (isLastQuestion) {
                            "بانتظار المضيف لعرض منصة التتويج…"
                        } else {
                            "بانتظار المضيف للانتقال إلى السؤال التالي…"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun PodiumContent(
    state: MajlisUiState,
    onStartNewRoom: () -> Unit,
    onExitToHome: () -> Unit
) {
    val ranked = state.sortedPlayers
    val first = ranked.getOrNull(0)
    val second = ranked.getOrNull(1)
    val third = ranked.getOrNull(2)

    Column(
        modifier = Modifier
            .widthIn(max = 600.dp)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Icon(
            imageVector = Icons.Filled.WorkspacePremium,
            contentDescription = null,
            tint = GoldAntique,
            modifier = Modifier.size(56.dp)
        )
        Text(
            text = stringResource(R.string.label_podium_title),
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.primary
        )
        if (state.isWeeklyMode) {
            if (!state.weeklyError.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ErrorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = state.weeklyError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ErrorTerracotta,
                        modifier = Modifier.padding(12.dp),
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                GoldAccentPill(text = "تم تسجيل نتيجتك سحابياً في لوحة متصدري العائلة")
            }
        }

        // Top 3 Podium visual
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PodiumSlot(
                rank = 2,
                player = second,
                pedestalHeightDp = 92,
                accent = Color(0xFF9EA7AD),
                modifier = Modifier.weight(1f)
            )
            PodiumSlot(
                rank = 1,
                player = first,
                pedestalHeightDp = 128,
                accent = GoldBright,
                modifier = Modifier.weight(1.15f)
            )
            PodiumSlot(
                rank = 3,
                player = third,
                pedestalHeightDp = 72,
                accent = Color(0xFFB87849),
                modifier = Modifier.weight(1f)
            )
        }

        // Complete Scoreboard
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "ملخص النقاط",
                    style = MaterialTheme.typography.titleLarge
                )
                ranked.forEachIndexed { idx, p ->
                    val isMe = p.id == state.currentUserId
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "#${idx + 1}",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        AvatarBadge(avatarId = p.avatarId, size = 40.dp, highlighted = isMe)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isMe) "${p.name} (أنت)" else p.name,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "${p.correctCount} إجابات صحيحة من 5",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "${p.score} نقطة",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        if (!state.isWeeklyMode) {
            Button(
                onClick = onStartNewRoom,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .testTag("play_again_button"),
                shape = RoundedCornerShape(18.dp)
            ) {
                Icon(Icons.Filled.Replay, contentDescription = null)
                Spacer(modifier = Modifier.size(8.dp))
                Text("إنشاء جولة جديدة", style = MaterialTheme.typography.titleMedium)
            }
        }

        OutlinedButton(
            onClick = onExitToHome,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .testTag("podium_home_button"),
            shape = RoundedCornerShape(18.dp)
        ) {
            Text(stringResource(R.string.action_back_home), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun PodiumSlot(
    rank: Int,
    player: Player?,
    pedestalHeightDp: Int,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (player != null) {
            AvatarBadge(
                avatarId = player.avatarId,
                size = if (rank == 1) 60.dp else 48.dp,
                highlighted = rank == 1
            )
            Text(
                text = player.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                textAlign = TextAlign.Center
            )
            Text(
                text = "${player.score}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(pedestalHeightDp.dp)
                .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                .background(if (player != null) EmeraldDeep else MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "$rank",
                style = MaterialTheme.typography.headlineLarge,
                color = if (player != null) accent else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
            )
        }
    }
}
