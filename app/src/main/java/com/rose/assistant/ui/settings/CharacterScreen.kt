package com.rose.assistant.ui.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.rose.assistant.RoseViewModel

@Composable
fun CharacterScreen(vm: RoseViewModel, onBack: () -> Unit) {
    val settings = vm.settings
    var personality by remember { mutableStateOf(settings.personality) }
    var saved by remember { mutableStateOf(false) }

    SectionScaffold(title = "Характер", onBack = onBack) {
        SectionTitle("Характер")

        Text(
            text = "Кто такая Rose: как она говорит, что считает важным, чего не делает.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
        )

        OutlinedTextField(
            value = personality,
            onValueChange = {
                personality = it
                saved = false
            },
            label = { Text("Кто такая Rose") },
            minLines = 6,
            maxLines = 14,
            modifier = Modifier.fillMaxWidth(),
        )

        Button(
            onClick = {
                vm.saveSettings(settings.copy(personality = personality))
                saved = true
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp),
        ) {
            Text("Сохранить")
        }

        if (saved) {
            Text(
                text = "Сохранено.",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFE86A8A),
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        Spacer(Modifier.height(32.dp))
    }
}
