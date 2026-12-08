package com.rose.assistant.ui.settings

import android.content.Intent
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.rose.assistant.CrashLog
import com.rose.assistant.RoseViewModel

@Composable
fun TroubleScreen(vm: RoseViewModel, onBack: () -> Unit) {
    val context = LocalContext.current

    SectionScaffold(title = "Если сломалось", onBack = onBack) {
        SectionTitle("Если что-то сломалось")

        Text(
            text = "Rose ведёт журнал на телефоне: озвучка, микрофон, падения. " +
                "Если что-то не работает, отправь его, и я разберусь без кабеля.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        )
        TextButton(
            onClick = {
                val log = CrashLog.readTail(context)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "Rose: лог")
                    putExtra(Intent.EXTRA_TEXT, log.ifBlank { "Лог пуст." })
                }
                context.startActivity(Intent.createChooser(send, "Отправить лог"))
            },
        ) {
            Text("Отправить лог")
        }

        Spacer(Modifier.height(32.dp))
    }
}
