package com.rose.assistant.ui.island

import android.graphics.Rect
import android.view.DisplayCutout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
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

/**
 * Канон размеров острова. Одна таблица для службы (пиксели) и композиции
 * (dp): пилюля, активный остров и раскрытый мини-чат нигде не расходятся.
 *
 * 09.12, ночь: геометрия переехала на «окно ставит система, контент считает
 * от выреза». Окно в покое и в активности живёт по центру (CENTER_HORIZONTAL),
 * а не по ручному x из cutout.left, поэтому окно и Compose не могут разъехаться
 * на пол-ширины. Окно при этом заметно больше капсулы: запас по краям и есть
 * хитбокс, а обрезать анимацию физически нечем.
 */
object IslandSpec {
    /** Капсула в покое: ровно по камере, чистый OLED-чёрный. */
    val pillWidth = 104.dp
    val pillHeight = 34.dp
    val pillCorner = 50f

    /** Окно покоя: капсула по центру сверху плюс невидимая полоса под пальцы. */
    val restWindowWidth = 128.dp
    val restWindowHeight = 59.dp
    /** Отступ капсулы от верха окна и запас на тап под ней. */
    val capsuleTop = 5.dp
    val hitBelow = 20.dp

    /** Активность: слушает, думает, отвечает короткой фразой. */
    val activeWidth = 280.dp
    val activeHeight = 68.dp
    val activeCorner = 34.dp

    /** Окно активности 300×93: та же полоса 20dp под капсулой. */
    val activeWindowWidth = 300.dp
    val activeWindowHeight = 93.dp

    /** Раскрытие: компактный верхний виджет мини-чата. */
    val expandedMargin = 12.dp
    val expandedTopGap = 6.dp
    val expandedCorner = 36.dp
    val expandedHeights = listOf(260.dp, 280.dp, 300.dp)

    /** Хитбокс в режиме прогулки, где окно ставится вручную. */
    val roamHit = 14.dp
}

/** Пилюля в экранных координатах: то, что видит человек и что накрывает вырез. */
data class PillBox(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
)

/**
 * Окно оверлея в пикселях экрана (левый верхний угол дисплея, не клиента).
 * Одна таблица и для WindowManager, и для Compose: разъехаться координатам
 * внутри окна и снаружи больше неоткуда.
 */
data class WindowGeom(
    val width: Int,
    val height: Int,
    val x: Int,
    val y: Int,
)

/**
 * Геометрия островка, которую читает Compose. Всё в пикселях экрана:
 * winLeft/winTop — начало текущего окна, остальные прямоугольники абсолютные,
 * поэтому композиция приводит их к локальным координатам одним вычитанием.
 */
data class IslandFrame(
    val pillLeft: Int = 0,
    val pillTop: Int = 0,
    val pillWidth: Int = 0,
    val pillHeight: Int = 0,
    val activeLeft: Int = 0,
    val activeTop: Int = 0,
    val activeWidth: Int = 0,
    val activeHeight: Int = 0,
    val cutoutTop: Int = 0,
    val cutoutBottom: Int = 0,
    val statusBarTop: Int = 0,
    val winLeft: Int = 0,
    val winTop: Int = 0,
    val hit: Int = 0,
    val cameraHome: Boolean = true,
)

/** Действия островка. Служба передаёт их композиции как обычные лямбды. */
class IslandActions(
    val onOpen: () -> Unit = {},
    val onClose: () -> Unit = {},
    /** Открыть полный чат в приложении. */
    val onOpenApp: () -> Unit = {},
    /** Долгий тап: сразу слушать, без раскрытия чата. */
    val onListen: () -> Unit = {},
    /** Любое касание острова: продлить послесвечение или авто-скрытие. */
    val onTouch: () -> Unit = {},
    /** Компактный остров сложился в пилюлю: служба сжимает окно. */
    val onSettled: () -> Unit = {},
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
    /** Служба просит компактный остров сложиться; после пружины окно сожмётся. */
    var collapsing by mutableStateOf(false)
    /** Послесвечение: короткий ответ ещё светится после конца речи. */
    var linger by mutableStateOf(false)
    /** Вторая фаза послесвечения: свечение и текст мягко гаснут перед сворачиванием. */
    var lingerSoft by mutableStateOf(false)
    /** Контекст: ночь, видео, учёба. Служба пересчитывает, Compose только читает. */
    var behavior by mutableStateOf(IslandBehavior())
    /** Тихий импульс: напоминание или контекстная реплика на несколько секунд. */
    var nudge by mutableStateOf<AmbientNudge?>(null)
    /** Тема, с которой открылся чат из импульса. Живёт до закрытия, в историю не пишется. */
    var chatTopic by mutableStateOf("")
    /** Черновик мини-чата. В IslandUi, а не в Compose: окно пересоздаётся ради фокуса. */
    var draft by mutableStateOf("")
    /** Раскрытие свернулось к пилюле, а жизнь уже вернулась: вырастить остров из пилюли. */
    var growOnLanding by mutableStateOf(false)
    var status by mutableStateOf(RoseStatus.IDLE)
    var pillText by mutableStateOf("")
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
    /** Реальный центр пилюли по X и верх по Y на экране в px; -1 — не измерен. */
    var anchorX by mutableStateOf(-1)
    var anchorY by mutableStateOf(-1)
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
