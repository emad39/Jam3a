package com.example.ui.screens

import android.content.Intent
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.AvatarBadge
import com.example.ui.components.AvatarPickerRow
import com.example.ui.components.GoldAccentPill
import com.example.ui.theme.EmeraldDeep
import com.example.ui.theme.ErrorContainer
import com.example.ui.theme.ErrorTerracotta
import com.example.ui.theme.GoldBright
import com.example.viewmodel.MajlisUiState

@Composable
fun WeeklyScreen(
    state: MajlisUiState,
    onUpdateFamilyCode: (String) -> Unit,
    onStartChallenge: (playerName: String, avatarId: Int) -> Unit,
    contentPadding: PaddingValues
) {
    val context = LocalContext.current
    var memberName by remember { mutableStateOf(state.defaultDisplayName) }
    var memberAvatar by remember { mutableIntStateOf(state.savedAvatarId) }
    var showEditCodeDialog by remember { mutableStateOf(false) }

    LaunchedEffect(state.defaultDisplayName) {
        if (memberName.isBlank() && state.defaultDisplayName.isNotBlank()) {
            memberName = state.defaultDisplayName
        }
    }
    LaunchedEffect(state.savedAvatarId) {
        if (memberAvatar == 0 && state.savedAvatarId != 0) {
            memberAvatar = state.savedAvatarId
        }
    }

    val period = state.periodInfo
    val leaderboard = state.weeklyEntries

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Header Card
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = EmeraldDeep),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CalendarMonth,
                            contentDescription = null,
                            tint = GoldBright
                        )
                        Text(
                            text = period?.titleAr ?: "تحدي الجمعة الأسبوعي",
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color.White
                        )
                    }
                    Text(
                        text = period?.scheduleHintAr
                            ?: "يتجدد كل يوم جمعة (ويومياً في رمضان) — محاولة واحدة لكل عضو",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.88f)
                    )

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.White.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, GoldBright.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CloudDone,
                                contentDescription = null,
                                tint = GoldBright,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "متزامنة سحابياً لجميع أفراد العائلة",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White
                            )
                        }
                    }

                    // Permanent Family Code bar
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, GoldBright.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = stringResource(R.string.label_family_code),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = GoldBright
                                )
                                Text(
                                    text = state.familyCode.ifBlank { "FAM-0000" },
                                    style = MaterialTheme.typography.titleLarge.copy(letterSpacing = 2.sp),
                                    color = Color.White,
                                    modifier = Modifier.testTag("family_code_text")
                                )
                            }
                            Row {
                                IconButton(
                                    onClick = { showEditCodeDialog = true },
                                    modifier = Modifier.testTag("edit_family_code_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Edit,
                                        contentDescription = "تغيير رمز العائلة",
                                        tint = Color.White
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val msg = "انضم إلى ${period?.titleAr ?: "تحدي الجمعة"} في تطبيق «مجلس»!\nرمز عائلتنا الدائم: ${state.familyCode}"
                                        val intent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, msg)
                                        }
                                        context.startActivity(Intent.createChooser(intent, "مشاركة رمز العائلة"))
                                    },
                                    modifier = Modifier.testTag("share_family_code_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Share,
                                        contentDescription = stringResource(R.string.cd_share),
                                        tint = GoldBright
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Start Challenge Form
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "شارك في تحدي هذه الدورة",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "نفس الأسئلة الخمسة الموحدة لجميع أفراد العائلة، 12 ثانية لكل سؤال.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = memberName,
                        onValueChange = { if (it.length <= 24) memberName = it },
                        label = { Text(stringResource(R.string.label_player_name)) },
                        placeholder = { Text("اكتب اسمك للبدء") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("weekly_member_name_input")
                    )
                    AvatarPickerRow(
                        selectedAvatarId = memberAvatar,
                        onSelect = { memberAvatar = it }
                    )

                    if (!state.weeklyError.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ErrorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = state.weeklyError,
                                style = MaterialTheme.typography.bodyMedium,
                                color = ErrorTerracotta,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    Button(
                        onClick = { onStartChallenge(memberName, memberAvatar) },
                        enabled = memberName.isNotBlank() && !state.isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(60.dp)
                            .testTag("start_weekly_button"),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        if (state.isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = stringResource(R.string.action_start_weekly),
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                    }
                }
            }

            // Family Weekly Leaderboard (Cloud-Synced)
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.EmojiEvents,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = "لوحة متصدري العائلة",
                                style = MaterialTheme.typography.titleLarge
                            )
                        }
                        GoldAccentPill(text = "${leaderboard.size} مشارك")
                    }

                    if (leaderboard.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "لم يشارك أحد في هذه الدورة بعد. شارك رمز العائلة وكن أول من يفتتح لوحة الشرف العائلية!",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    } else {
                        leaderboard.forEachIndexed { idx, entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "#${idx + 1}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                                AvatarBadge(avatarId = entry.avatarId, size = 40.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(text = entry.playerName, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = "${entry.correctCount} من ${entry.totalQuestions} صحيحة",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = "${entry.score}",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditCodeDialog) {
        var codeInput by remember { mutableStateOf(state.familyCode) }
        AlertDialog(
            onDismissRequest = { showEditCodeDialog = false },
            title = { Text("تعديل رمز العائلة الدائم") },
            text = {
                OutlinedTextField(
                    value = codeInput,
                    onValueChange = { if (it.length <= 16) codeInput = it },
                    label = { Text("رمز العائلة (حروف وأرقام إنجليزية)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateFamilyCode(codeInput)
                        showEditCodeDialog = false
                    },
                    enabled = codeInput.isNotBlank()
                ) {
                    Text("حفظ")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditCodeDialog = false }) {
                    Text("إلغاء")
                }
            }
        )
    }
}
