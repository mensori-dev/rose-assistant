package com.rose.assistant.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rose.assistant.RoseViewModel
import com.rose.assistant.SalesViewModel
import com.rose.assistant.ui.settings.SettingsHubScreen

enum class RoseScreen {
    CHAT,
    WORK,
    LEADS,
    BATCH,
    REPORTS,
    SETTINGS,
}

@Composable
fun RoseApp(
    wakeTick: Int = 0,
    vm: RoseViewModel = viewModel(),
    sales: SalesViewModel = viewModel(),
) {
    var screen by rememberSaveable { mutableStateOf(RoseScreen.CHAT) }

    // Позвали словом «Роуз»: открываем чат и сразу слушаем.
    LaunchedEffect(wakeTick) {
        if (wakeTick > 0) {
            screen = RoseScreen.CHAT
            vm.closeSettings()
            vm.onWake()
        }
    }

    // Фоновые записи (партии, входящие) подтягиваем при каждом возврате в приложение.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.reloadChat()
        sales.refreshAll()
    }

    // Настройки могут открыться сами, например когда не заполнен ключ.
    LaunchedEffect(vm.showSettings) {
        if (vm.showSettings && screen != RoseScreen.SETTINGS) {
            screen = RoseScreen.SETTINGS
        }
    }

    BackHandler(enabled = screen != RoseScreen.CHAT) {
        when (screen) {
            RoseScreen.SETTINGS -> {
                vm.closeSettings()
                screen = RoseScreen.CHAT
            }
            RoseScreen.LEADS, RoseScreen.BATCH, RoseScreen.REPORTS -> screen = RoseScreen.WORK
            RoseScreen.WORK -> screen = RoseScreen.CHAT
            RoseScreen.CHAT -> Unit
        }
    }

    AnimatedContent(
        targetState = screen,
        transitionSpec = {
            val forward = targetState.ordinal > initialState.ordinal
            val enter = fadeIn(tween(280, easing = FastOutSlowInEasing)) +
                slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { full ->
                    if (forward) full / 5 else -full / 5
                }
            val exit = fadeOut(tween(180)) +
                slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { full ->
                    if (forward) -full / 5 else full / 5
                }
            enter togetherWith exit
        },
        label = "roseScreen",
        modifier = Modifier.fillMaxSize(),
    ) { current ->
        when (current) {
            RoseScreen.CHAT -> MainScreen(
                status = vm.status,
                messages = vm.messages,
                partial = vm.partial,
                banner = vm.banner,
                pendingImage = vm.pendingImage,
                draft = vm.draft,
                onDraftChange = vm::updateDraft,
                level = vm.level,
                onMicTap = vm::onMicTap,
                onSendDraft = vm::sendDraft,
                onAttachImage = vm::attachImage,
                onClearImage = vm::clearImage,
                onOpenSettings = vm::openSettings,
                onOpenWork = { screen = RoseScreen.WORK },
                onDismissBanner = vm::dismissBanner,
                onPermissionDenied = vm::permissionDenied,
            )

            RoseScreen.WORK -> WorkScreen(
                counts = sales.counts,
                onOpenLeads = { screen = RoseScreen.LEADS },
                onOpenBatch = { screen = RoseScreen.BATCH },
                onOpenReports = { screen = RoseScreen.REPORTS },
                onBack = { screen = RoseScreen.CHAT },
            )

            RoseScreen.LEADS -> LeadsScreen(
                vm = sales,
                onBack = { screen = RoseScreen.WORK },
            )

            RoseScreen.BATCH -> BatchScreen(
                vm = sales,
                onBack = { screen = RoseScreen.WORK },
            )

            RoseScreen.REPORTS -> ReportsScreen(
                vm = sales,
                onBack = { screen = RoseScreen.WORK },
            )

            RoseScreen.SETTINGS -> SettingsHubScreen(
                vm = vm,
                onBack = {
                    vm.closeSettings()
                    screen = RoseScreen.CHAT
                },
            )
        }
    }
}
