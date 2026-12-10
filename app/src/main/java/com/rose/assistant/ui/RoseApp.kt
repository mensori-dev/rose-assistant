package com.rose.assistant.ui

import android.content.Intent
import android.provider.AlarmClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rose.assistant.RoseViewModel
import com.rose.assistant.SalesViewModel
import com.rose.assistant.data.ActionCard
import com.rose.assistant.ui.settings.ScenariosScreen
import com.rose.assistant.ui.settings.SettingsHubScreen
import com.rose.assistant.ui.settings.SettingsSection
import com.rose.assistant.ui.theme.RoseBackgroundBrush

private enum class WorkSection { HUB, LEADS, BATCH, REPORTS, NOTES }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RoseApp(
    wakeTick: Int = 0,
    vm: RoseViewModel = viewModel(),
    sales: SalesViewModel = viewModel(),
) {
    var tab by rememberSaveable { mutableStateOf(RoseTab.CHAT) }
    var workSection by rememberSaveable { mutableStateOf(WorkSection.HUB) }
    var moreEntry by rememberSaveable { mutableStateOf(SettingsSection.HUB) }
    val context = LocalContext.current
    // Карточка действия ведёт туда, где это действие живёт.
    val openAction: (ActionCard) -> Unit = { card ->
        when (card.target) {
            "notes" -> {
                workSection = WorkSection.NOTES
                tab = RoseTab.WORK
            }
            "reminders" -> {
                moreEntry = SettingsSection.REMINDERS
                tab = RoseTab.MORE
            }
            "clock" -> {
                runCatching {
                    context.startActivity(
                        Intent(AlarmClock.ACTION_SHOW_ALARMS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            }
        }
    }
    val imeVisible = WindowInsets.isImeVisible

    // Позвали словом «Роуз»: открываем чат и сразу слушаем.
    LaunchedEffect(wakeTick) {
        if (wakeTick > 0) {
            tab = RoseTab.CHAT
            vm.closeSettings()
            vm.onWake()
        }
    }

    // Фоновые записи (партии, входящие) подтягиваем при каждом возврате в приложение.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.reloadChat()
        vm.refreshReminders()
        sales.refreshAll()
    }

    // Настройки могут открыться сами, например когда не заполнен ключ.
    LaunchedEffect(vm.showSettings) {
        if (vm.showSettings && tab != RoseTab.MORE) {
            tab = RoseTab.MORE
        }
    }

    BackHandler(
        enabled = tab != RoseTab.CHAT || (tab == RoseTab.WORK && workSection != WorkSection.HUB),
    ) {
        when {
            tab == RoseTab.MORE -> {
                vm.closeSettings()
                tab = RoseTab.CHAT
            }
            tab == RoseTab.WORK && workSection != WorkSection.HUB -> {
                workSection = WorkSection.HUB
            }
            else -> tab = RoseTab.CHAT
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(RoseBackgroundBrush),
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (!imeVisible) {
                    RoseBar(
                        current = tab,
                        status = vm.status,
                        level = vm.level,
                        onSelect = { next ->
                            if (tab == RoseTab.MORE) vm.closeSettings()
                            tab = next
                        },
                        onWake = {
                            tab = RoseTab.CHAT
                            vm.closeSettings()
                            vm.onWake()
                        },
                    )
                }
            },
        ) { padding ->
            AnimatedContent(
                targetState = tab,
                transitionSpec = {
                    val forward = targetState.ordinal > initialState.ordinal
                    val enter = fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) +
                        slideInHorizontally(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioLowBouncy,
                                stiffness = Spring.StiffnessMediumLow,
                            ),
                        ) { full ->
                            if (forward) full / 10 else -full / 10
                        }
                    val exit = fadeOut(tween(140)) +
                        slideOutHorizontally(
                            animationSpec = spring(stiffness = Spring.StiffnessMedium),
                        ) { full ->
                            if (forward) -full / 10 else full / 10
                        }
                    enter togetherWith exit
                },
                label = "roseTab",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) { current ->
                when (current) {
                    RoseTab.CHAT -> MainScreen(
                        status = vm.status,
                        messages = vm.messages,
                        partial = vm.partial,
                        banner = vm.banner,
                        pendingAttachments = vm.pendingAttachments,
                        draft = vm.draft,
                        onDraftChange = vm::updateDraft,
                        level = vm.level,
                        onMicTap = vm::onMicTap,
                        onCancelListening = vm::cancelListening,
                        onStopListening = vm::stopListening,
                        onStopAndSend = vm::stopListeningAndSend,
                        onSendDraft = vm::sendDraft,
                        onReact = vm::setReaction,
                        onOpenAction = openAction,
                        onAttachImages = vm::attachImages,
                        onAttachFiles = vm::attachFiles,
                        onRemoveAttachment = vm::removeAttachment,
                        onClearAttachments = vm::clearAttachments,
                        model = vm.settings.model,
                        onOpenModel = {
                            moreEntry = SettingsSection.BRAIN
                            tab = RoseTab.MORE
                        },
                        onDismissBanner = vm::dismissBanner,
                        onPermissionDenied = vm::permissionDenied,
                    )

                    RoseTab.WORK -> WorkTab(
                        section = workSection,
                        vm = vm,
                        sales = sales,
                        onSection = { workSection = it },
                        onBack = { tab = RoseTab.CHAT },
                        onOpenReminders = {
                            moreEntry = SettingsSection.REMINDERS
                            tab = RoseTab.MORE
                        },
                    )

                    RoseTab.SCENARIOS -> ScenariosScreen(
                        vm = vm,
                        onBack = { tab = RoseTab.CHAT },
                    )

                    RoseTab.MORE -> {
                        SettingsHubScreen(
                            vm = vm,
                            onBack = {
                                vm.closeSettings()
                                tab = RoseTab.CHAT
                            },
                            initialSection = moreEntry,
                        )
                        LaunchedEffect(Unit) {
                            moreEntry = SettingsSection.HUB
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkTab(
    section: WorkSection,
    vm: RoseViewModel,
    sales: SalesViewModel,
    onSection: (WorkSection) -> Unit,
    onBack: () -> Unit,
    onOpenReminders: () -> Unit,
) {
    AnimatedContent(
        targetState = section,
        transitionSpec = {
            val forward = targetState.ordinal > initialState.ordinal
            val enter = fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) +
                slideInHorizontally(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                ) { full ->
                    if (forward) full / 6 else -full / 6
                }
            val exit = fadeOut(tween(140)) +
                slideOutHorizontally(
                    animationSpec = spring(stiffness = Spring.StiffnessMedium),
                ) { full ->
                    if (forward) -full / 6 else full / 6
                }
            enter togetherWith exit
        },
        label = "workSection",
        modifier = Modifier.fillMaxSize(),
    ) { current ->
        when (current) {
            WorkSection.HUB -> TodayScreen(
                vm = vm,
                sales = sales,
                onOpenLeads = { onSection(WorkSection.LEADS) },
                onOpenBatch = { onSection(WorkSection.BATCH) },
                onOpenReports = { onSection(WorkSection.REPORTS) },
                onOpenNotes = { onSection(WorkSection.NOTES) },
                onOpenReminders = onOpenReminders,
                onBack = onBack,
            )

            WorkSection.LEADS -> LeadsScreen(
                vm = sales,
                onBack = { onSection(WorkSection.HUB) },
            )

            WorkSection.BATCH -> BatchScreen(
                vm = sales,
                onBack = { onSection(WorkSection.HUB) },
            )

            WorkSection.REPORTS -> ReportsScreen(
                vm = sales,
                onBack = { onSection(WorkSection.HUB) },
            )

            WorkSection.NOTES -> NotesScreen(
                vm = vm,
                onBack = { onSection(WorkSection.HUB) },
            )
        }
    }
}
