package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ConsentRecordEntity
import com.example.shizuku.ShizukuBridgeStatus
import com.example.shizuku.ShizukuSnapshot
import com.example.tools.ConsentCategory
import com.example.tools.RiskLevel
import com.example.ui.theme.AmberAttention
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.CrimsonRisk
import com.example.ui.theme.CyanPresence
import com.example.ui.theme.EmeraldNominal
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid

@Composable
fun PrivilegesConsentScreen(
    snapshot: ShizukuSnapshot,
    consents: Map<String, ConsentRecordEntity>,
    reducedMotion: Boolean,
    onRefresh: () -> Unit,
    onRequestShizuku: () -> Unit,
    onConsentDecision: (ConsentCategory, Boolean) -> Unit,
    onToggleReducedMotion: (Boolean) -> Unit,
    onKillSwitch: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingDialogCategory by remember { mutableStateOf<ConsentCategory?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = stringResource(R.string.shizuku_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.shizuku_notice_not_system),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item {
                ShizukuStatusCard(
                    snapshot = snapshot,
                    onRefresh = onRefresh,
                    onRequestPermission = onRequestShizuku
                )
            }

            items(ConsentCategory.entries) { category ->
                val accepted = consents[category.id]?.accepted == true
                ConsentCategoryCard(
                    category = category,
                    accepted = accepted,
                    onRequestEnable = { pendingDialogCategory = category },
                    onRevoke = { onConsentDecision(category, false) }
                )
            }

            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ObsidianSurface,
                    border = BorderStroke(1.dp, ObsidianOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_reduced_motion),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "Reemplaza animaciones de onda por indicadores estáticos.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = reducedMotion,
                            onCheckedChange = onToggleReducedMotion,
                            colors = SwitchDefaults.colors(
                                checkedTrackColor = CyanPresence,
                                checkedThumbColor = ObsidianVoid
                            ),
                            modifier = Modifier.testTag("reduced_motion_switch")
                        )
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = onKillSwitch,
                    border = BorderStroke(1.dp, CrimsonRisk.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonRisk),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("privileges_kill_switch_button")
                ) {
                    Icon(Icons.Outlined.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.shizuku_kill_switch))
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    pendingDialogCategory?.let { category ->
        ConsentDisclosureDialog(
            category = category,
            onAccept = {
                onConsentDecision(category, true)
                pendingDialogCategory = null
            },
            onDecline = {
                onConsentDecision(category, false)
                pendingDialogCategory = null
            }
        )
    }
}

@Composable
private fun ShizukuStatusCard(
    snapshot: ShizukuSnapshot,
    onRefresh: () -> Unit,
    onRequestPermission: () -> Unit
) {
    val accent = when {
        snapshot.isConnected -> EmeraldNominal
        snapshot.status == ShizukuBridgeStatus.PERMISSION_REQUIRED -> AmberAttention
        snapshot.status == ShizukuBridgeStatus.REVOKED -> CrimsonRisk
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, if (snapshot.isConnected) EmeraldNominal.copy(alpha = 0.5f) else ObsidianOutline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Shield, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.shizuku_status_label).uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = accent
                    )
                    Text(
                        text = snapshot.detail,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onRefresh,
                    border = BorderStroke(1.dp, ObsidianOutline),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("shizuku_refresh_button")
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.shizuku_refresh))
                }
                Button(
                    onClick = onRequestPermission,
                    enabled = snapshot.status == ShizukuBridgeStatus.PERMISSION_REQUIRED || snapshot.status == ShizukuBridgeStatus.NOT_RUNNING || snapshot.status == ShizukuBridgeStatus.REVOKED,
                    colors = ButtonDefaults.buttonColors(containerColor = CyanPresence, contentColor = ObsidianVoid),
                    modifier = Modifier
                        .weight(1.25f)
                        .height(48.dp)
                        .testTag("shizuku_request_button")
                ) {
                    Text(stringResource(R.string.shizuku_request_permission), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun ConsentCategoryCard(
    category: ConsentCategory,
    accepted: Boolean,
    onRequestEnable: () -> Unit,
    onRevoke: () -> Unit
) {
    val riskColor = when (category.risk) {
        RiskLevel.LOW -> CyanPresence
        RiskLevel.MEDIUM -> AmberAttention
        RiskLevel.HIGH -> CrimsonRisk
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ObsidianElevated,
        border = BorderStroke(1.dp, if (accepted) CyanPresence.copy(alpha = 0.45f) else ObsidianOutline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = category.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "RIESGO ${category.risk.label.uppercase()} · NIVEL ${category.risk.confirmationLevel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = riskColor
                    )
                }
                if (accepted) {
                    TextButton(
                        onClick = onRevoke,
                        modifier = Modifier.testTag("revoke_${category.id}")
                    ) {
                        Text(stringResource(R.string.shizuku_consent_revoke), color = CrimsonRisk)
                    }
                } else {
                    OutlinedButton(
                        onClick = onRequestEnable,
                        border = BorderStroke(1.dp, CyanPresence.copy(alpha = 0.6f)),
                        modifier = Modifier.testTag("review_consent_${category.id}")
                    ) {
                        Text("Revisar y aceptar", color = CyanPresence)
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = category.scopeSummary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = category.commandsCovered,
                style = MaterialTheme.typography.labelSmall,
                color = CyanPresence.copy(alpha = 0.85f)
            )
        }
    }
}

@Composable
private fun ConsentDisclosureDialog(
    category: ConsentCategory,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDecline,
        containerColor = ObsidianSurface,
        icon = {
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = null,
                tint = if (category.risk == RiskLevel.HIGH) CrimsonRisk else CyanPresence
            )
        },
        title = {
            Text(
                text = "Consentimiento: ${category.title}",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.shizuku_consent_scope).uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = CyanPresence
                )
                Text(
                    text = category.scopeSummary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = category.commandsCovered,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CrimsonContainer,
                    border = BorderStroke(1.dp, CrimsonRisk.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = stringResource(R.string.shizuku_consent_prohibited).uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = CrimsonRisk
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = category.prohibited,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onAccept,
                colors = ButtonDefaults.buttonColors(containerColor = CyanPresence, contentColor = ObsidianVoid),
                modifier = Modifier.testTag("consent_accept_button")
            ) {
                Text(stringResource(R.string.shizuku_consent_accept))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDecline,
                modifier = Modifier.testTag("consent_decline_button")
            ) {
                Text(stringResource(R.string.shizuku_consent_decline), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}
