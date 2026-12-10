package com.rose.assistant.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.rose.assistant.RoseViewModel
import com.rose.assistant.place.PlaceService
import com.rose.assistant.place.PlaceState
import kotlinx.coroutines.delay

/**
 * Экран места: включить понимание, выдать разрешения, отметить дом и работу.
 * Показывает правду о том, что Rose видит прямо сейчас, и честно говорит,
 * если разрешений не хватает.
 */
@Composable
fun PlaceScreen(vm: RoseViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val settings = vm.settings

    var phrase by remember { mutableStateOf(PlaceState.phrase(context)) }
    var updatedAt by remember { mutableStateOf(PlaceState.updatedAt) }
    var hasFix by remember { mutableStateOf(PlaceState.hasFix()) }
    var running by remember { mutableStateOf(PlaceService.isRunning()) }
    var hasFine by remember { mutableStateOf(hasFine(context)) }
    var hasBackground by remember { mutableStateOf(hasBackground(context)) }

    LaunchedEffect(Unit) {
        while (true) {
            phrase = PlaceState.phrase(context)
            updatedAt = PlaceState.updatedAt
            hasFix = PlaceState.hasFix()
            running = PlaceService.isRunning()
            hasFine = hasFine(context)
            hasBackground = hasBackground(context)
            delay(1_500L)
        }
    }

    val fineLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { granted ->
        if (granted.values.any { it }) {
            PlaceService.start(context)
        }
    }
    val backgroundLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        hasBackground = hasBackground(context)
    }

    SectionScaffold(title = "Место", onBack = onBack) {
        SectionTitle("Понимать, где я")

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Дом, работа, магазин, аптека, учёба",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = settings.placeEnabled,
                onCheckedChange = { enabled ->
                    vm.setPlaceEnabled(enabled)
                    if (enabled && !hasFine) {
                        fineLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                            ),
                        )
                    }
                },
            )
        }

        val status = when {
            !settings.placeEnabled -> "Выключено. Rose не знает, где ты."
            !hasFine -> "Нет разрешения на геолокацию."
            phrase != null -> "Сейчас: $phrase."
            running -> "Ищу тебя, нужно несколько секунд."
            else -> "Служба места не запустилась."
        }
        Text(
            text = status,
            style = MaterialTheme.typography.bodySmall,
            color = if (phrase != null || !settings.placeEnabled) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.error
            },
            modifier = Modifier.padding(start = 8.dp, top = 6.dp),
        )
        if (updatedAt > 0L) {
            Text(
                text = "Координаты обновлялись ${ago(updatedAt)}.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.padding(start = 8.dp, top = 2.dp),
            )
        }

        if (!hasFine) {
            TextButton(
                onClick = {
                    fineLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                        ),
                    )
                },
            ) { Text("Разрешить геолокацию") }
        } else if (!hasBackground) {
            TextButton(
                onClick = { backgroundLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) },
            ) { Text("Разрешить всегда в фоне") }
        }

        Spacer(Modifier.height(18.dp))
        SectionTitle("Мои места")
        Text(
            text = "Отметь один раз, когда будешь на месте. Дальше Rose сама " +
                "называет это домом или работой.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
        )
        Row {
            TextButton(
                enabled = hasFix,
                onClick = { vm.markHome() },
            ) { Text("Это мой дом") }
            TextButton(
                enabled = hasFix,
                onClick = { vm.markWork() },
            ) { Text("Это моя работа") }
        }
        val home = PlaceState.home(context) != null
        val work = PlaceState.work(context) != null
        Text(
            text = "Дом: ${if (home) "отмечен" else "не отмечен"}. " +
                "Работа: ${if (work) "отмечена" else "не отмечена"}.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.padding(start = 8.dp),
        )

        Spacer(Modifier.height(18.dp))
        Text(
            text = "Координаты остаются на телефоне и не пишутся в память или GitHub. " +
                "В памяти остаются только слова: дома, на работе, в аптеке. " +
                "Проверка раз в пять минут и при заметном перемещении.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        )

        Spacer(Modifier.height(32.dp))
    }
}

private fun hasFine(context: android.content.Context): Boolean {
    val fine = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED
    return fine
}

private fun hasBackground(context: android.content.Context): Boolean =
    ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_BACKGROUND_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED

private fun ago(at: Long): String {
    val seconds = (System.currentTimeMillis() - at).coerceAtLeast(0) / 1000
    return when {
        seconds < 60 -> "только что"
        seconds < 3600 -> "${seconds / 60} мин назад"
        else -> "${seconds / 3600} ч назад"
    }
}
