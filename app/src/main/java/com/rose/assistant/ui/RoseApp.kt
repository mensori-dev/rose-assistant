package com.rose.assistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rose.assistant.RoseViewModel
import com.rose.assistant.SalesViewModel
import com.rose.assistant.ui.theme.RoseBackgroundBrush

enum class RoseTab(val label: String) {
    DIALOG("Диалог"),
    LEADS("Лиды"),
    BATCH("Партии"),
    REPORTS("Отчёты"),
}

@Composable
fun RoseApp(
    vm: RoseViewModel = viewModel(),
    sales: SalesViewModel = viewModel(),
) {
    if (vm.showSettings) {
        SettingsScreen(
            settings = vm.settings,
            onSave = vm::saveSettings,
            onBack = vm::closeSettings,
        )
        return
    }

    var tab by rememberSaveable { mutableStateOf(RoseTab.DIALOG) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(RoseBackgroundBrush),
    ) {
        Box(Modifier.weight(1f)) {
            when (tab) {
                RoseTab.DIALOG -> MainScreen(
                    status = vm.status,
                    messages = vm.messages,
                    partial = vm.partial,
                    banner = vm.banner,
                    onMicTap = vm::onMicTap,
                    onOpenSettings = vm::openSettings,
                    onDismissBanner = vm::dismissBanner,
                    onPermissionDenied = vm::permissionDenied,
                )

                RoseTab.LEADS -> LeadsScreen(sales)
                RoseTab.BATCH -> BatchScreen(sales)
                RoseTab.REPORTS -> ReportsScreen(sales)
            }
        }
        RoseBottomBar(current = tab, onSelect = { tab = it })
    }
}

@Composable
private fun RoseBottomBar(current: RoseTab, onSelect: (RoseTab) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoseTab.entries.forEach { tab ->
                val selected = tab == current
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onSelect(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = tabIcon(tab),
                        contentDescription = tab.label,
                        tint = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        },
                    )
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        },
                    )
                }
            }
        }
    }
}

private fun tabIcon(tab: RoseTab): ImageVector = when (tab) {
    RoseTab.DIALOG -> Icons.Filled.Mic
    RoseTab.LEADS -> Icons.Filled.Person
    RoseTab.BATCH -> Icons.AutoMirrored.Filled.Send
    RoseTab.REPORTS -> Icons.Filled.Assessment
}
