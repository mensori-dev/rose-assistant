package com.rose.assistant.ui.settings

import android.content.Intent
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.rose.assistant.CrashLog
import com.rose.assistant.RoseViewModel
import com.rose.assistant.ui.components.PrimaryButton
import com.rose.assistant.ui.components.RowItem
import com.rose.assistant.ui.components.SectionCard

@Composable
fun TroubleScreen(vm: RoseViewModel, onBack: () -> Unit) {
    val context = LocalContext.current

    SectionScaffold(title = "Если сломалось", onBack = onBack) {
        SectionCard {
            RowItem(
                title = "Журнал на телефоне",
                caption = "Озвучка, микрофон, падения",
                icon = Icons.Filled.BugReport,
                showChevron = false,
            )
        }

        Text(
            text = "Если что-то не работает, отправь журнал, и я разберусь без кабеля.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.padding(start = 4.dp, top = 10.dp, bottom = 14.dp),
        )

        PrimaryButton(
            text = "Отправить лог",
            onClick = {
                val log = CrashLog.readTail(context)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "Rose: лог")
                    putExtra(Intent.EXTRA_TEXT, log.ifBlank { "Лог пуст." })
                }
                context.startActivity(Intent.createChooser(send, "Отправить лог"))
            },
        )

        Spacer(Modifier.height(32.dp))
    }
}
