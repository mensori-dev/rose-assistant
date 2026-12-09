package com.rose.assistant.ui.island

import android.graphics.Rect
import android.view.DisplayCutout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import com.rose.assistant.RoseStatus
import com.rose.assistant.UiMessage
import com.rose.assistant.data.RoseSettings
import com.rose.assistant.ui.AvatarEmotion
import kotlin.math.abs

/**
 * Хозяин композиции для окна оверлея. У службы нет Activity, поэтому
 * ComposeView нужен ручной lifecycle owner и реестр состояния.
 */
class IslandHost : LifecycleOwner, SavedStateRegistryOwner {

    private val registry = LifecycleRegistry(this)
    private val controller = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = controller.savedStateRegistry

    fun start() {
        runCatching {
            controller.performAttach()
            controller.performRestore(null)
        }
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun stop() {
        runCatching { registry.currentState = Lifecycle.State.DESTROYED }
    }
}

/** Пилюля в экранных координатах: то, что видит человек и что накрывает вырез. */
data class PillBox(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
)

/**
 * Геометрия островка, которую читает Compose. Координаты в пикселях экрана,
 * чтобы морф расширения стартовал ровно из камеры, а не из угла окна.
 */
data class IslandFrame(
    val pillLeft: Int = 0,
    val pillTop: Int = 0,
    val pillWidth: Int = 0,
    val pillHeight: Int = 0,
    val cutoutBottom: Int = 0,
    val hit: Int = 0,
    val cameraHome: Boolean = true,
)

/** Действия островка. Служба передаёт их композиции как обычные лямбды. */
class IslandActions(
    val onOpen: () -> Unit = {},
    val onClose: () -> Unit = {},
    /** true — сообщение принято и ушло в чат; false — Rose ещё думает. */
    val onSend: (String) -> Boolean = { true },
    val onMic: () -> Unit = {},
    val onStop: () -> Unit = {},
    val onClosed: () -> Unit = {},
)

/**
 * Живое состояние островка. Держится в службе, а не в композиции: окно
 * пересоздаётся ради фокуса, и композиция не должна от этого мигать.
 */
class IslandUi {
    var settings by mutableStateOf(RoseSettings())
    var open by mutableStateOf(false)
    var closeRequested by mutableStateOf(false)
    var status by mutableStateOf(RoseStatus.IDLE)
    var pillText by mutableStateOf("На связи")
    var partial by mutableStateOf("")
    var notice by mutableStateOf("")
    var level by mutableStateOf(0f)
    var voiceLevel by mutableStateOf(0f)
    var emotion by mutableStateOf(AvatarEmotion.NEUTRAL)
    var narration by mutableStateOf("")
    var messages by mutableStateOf<List<UiMessage>>(emptyList())
    var taskActive by mutableStateOf(false)
    var taskStep by mutableStateOf(0)
    var taskMax by mutableStateOf(0)
    var wakeTick by mutableStateOf(0)
    var inputFocused by mutableStateOf(false)
    var typing by mutableStateOf(false)
    var frame by mutableStateOf(IslandFrame())
}

object IslandGeometry {

    /**
     * Вырез фронтальной камеры. Скруглённые углы дисплея Android тоже
     * присылает как «вырезы», но их центр у самой кромки: настоящая камера
     * стоит по центру, поэтому боковые углы игнорируем.
     */
    fun pickCutout(cutout: DisplayCutout?, screenWidth: Int): Rect? {
        val rects = cutout?.boundingRects ?: return null
        if (rects.isEmpty() || screenWidth <= 0) return null
        val center = screenWidth / 2
        val best = rects.minByOrNull { abs(it.centerX() - center) } ?: return null
        if (abs(best.centerX() - center) > screenWidth / 8) return null
        return Rect(best)
    }
}
