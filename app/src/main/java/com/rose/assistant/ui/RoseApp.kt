package com.rose.assistant.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rose.assistant.RoseViewModel

@Composable
fun RoseApp(vm: RoseViewModel = viewModel()) {
    if (vm.showSettings) {
        SettingsScreen(
            settings = vm.settings,
            onSave = vm::saveSettings,
            onBack = vm::closeSettings,
        )
    } else {
        MainScreen(
            status = vm.status,
            messages = vm.messages,
            partial = vm.partial,
            banner = vm.banner,
            onMicTap = vm::onMicTap,
            onOpenSettings = vm::openSettings,
            onDismissBanner = vm::dismissBanner,
            onPermissionDenied = vm::permissionDenied,
        )
    }
}
