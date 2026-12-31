package dev.mydiary

import android.app.UiModeManager
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import dev.mydiary.presentation.ui.theme.DiaryScene
import dev.mydiary.presentation.ui.theme.colors
import dev.mydiary.domain.model.*
import androidx.activity.BackEventCompat
import android.content.Context
import android.graphics.Bitmap
import android.view.WindowManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Run on a fresh test install: this test creates a test PIN and diary entries. */
@RunWith(AndroidJUnit4::class)
class DiaryUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private fun waitText(text: String) {
        try { compose.waitUntil(30_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() } }
        catch (e: Exception) { throw AssertionError("Не найдено: $text\n" + compose.onRoot(useUnmergedTree = true).printToString(), e) }
    }
    private fun waitFeed() {
        compose.waitUntil(30_000) { compose.onAllNodesWithTag("diary-header").fetchSemanticsNodes().isNotEmpty() }
    }
    private fun menuItem(title: String) {
        compose.onNodeWithContentDescription("Меню").performClick()
        waitText("Вид ленты")
        if (title == "Компактный") screenshot("v152-menu")
        compose.onNode(hasText(title) and hasClickAction()).performScrollTo().performClick()
        compose.waitForIdle()
    }
    private fun settingsPage(label: String) {
        waitText("Оформление")
        compose.onNodeWithText(label).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun back() {
        compose.onNodeWithContentDescription("Назад").performClick()
        compose.waitForIdle()
    }

    private fun checkPageBack() {
        compose.waitForIdle()
        val dispatcher = compose.activity.onBackPressedDispatcher
        fun event(progress: Float) = BackEventCompat(200f * progress, 480f, progress, BackEventCompat.EDGE_LEFT)
        fun pageX() = compose.onNodeWithText("Страница дневника").fetchSemanticsNode().boundsInRoot.left
        val origin = pageX()
        compose.mainClock.autoAdvance = false
        try {
            // Drive the same callbacks that Android's predictive gesture sends to NavHost.
            compose.runOnUiThread { dispatcher.dispatchOnBackStarted(event(0f)) }
            compose.mainClock.advanceTimeBy(48)
            compose.runOnUiThread { dispatcher.dispatchOnBackProgressed(event(.32f)) }
            compose.mainClock.advanceTimeBy(96)
            check(pageX() > origin + 10f) { "Страница не сдвинулась при жесте" }
            compose.runOnUiThread { dispatcher.dispatchOnBackCancelled() }
            compose.mainClock.advanceTimeBy(600)
            check(kotlin.math.abs(pageX() - origin) < 2f) { "Страница не вернулась после отмены" }
            compose.onNodeWithContentDescription("Назад").performClick()
            compose.mainClock.advanceTimeBy(112)
            check(pageX() > origin + 10f) { "Не видно движения при закрытии" }
            compose.mainClock.advanceTimeBy(500)
            compose.onNodeWithText("Страница дневника").assertDoesNotExist()
        } finally { compose.mainClock.autoAdvance = true }
        waitFeed()
        compose.onNodeWithText("Переходы").performClick()
        waitText("Страница дневника")
        compose.waitForIdle()
        compose.runOnUiThread { dispatcher.dispatchOnBackStarted(event(0f)) }
        compose.runOnUiThread { dispatcher.dispatchOnBackProgressed(event(.55f)) }
        compose.runOnUiThread { dispatcher.onBackPressed() }
        waitFeed()
        compose.waitForIdle()
        compose.onNodeWithText("Страница дневника").assertDoesNotExist()
    }

    private fun screenshot(name: String) {
        // Only the test removes FLAG_SECURE, for inspecting the app's own synthetic test data.
        compose.activityRule.scenario.onActivity { it.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        compose.waitForIdle()
        android.os.SystemClock.sleep(if (name.endsWith("25")) 1400 else 300)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val folder = File(instrumentation.targetContext.filesDir, "test-screenshots").apply { mkdirs() }
        instrumentation.uiAutomation.takeScreenshot()?.let { bitmap ->
            File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
    private fun previewFrame(): Bitmap {
        compose.waitForIdle()
        val bounds = compose.onNodeWithTag("scene-preview", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val screen = requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        return Bitmap.createBitmap(screen, bounds.left.toInt() + 2, bounds.top.toInt() + 2,
            bounds.width.toInt() - 4, bounds.height.toInt() - 4)
    }

    private fun checkSceneMotion() {
        menuItem("Настройки")
        settingsPage("Оформление")
        compose.activityRule.scenario.onActivity { it.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        val toggle = compose.onNodeWithText("Анимация пейзажей")
        if (InstrumentationRegistry.getArguments().getString("systemMotionOff") == "true") {
            toggle.assertIsOn()
            android.os.SystemClock.sleep(400)
            val still = previewFrame()
            android.os.SystemClock.sleep(850)
            check(still.sameAs(previewFrame()))
            return
        }
        for (scene in dev.mydiary.presentation.ui.theme.DiaryScene.entries) {
            compose.onNodeWithContentDescription("Сменить тему").performClick()
            compose.onNodeWithText(if (scene.night) "Ночные" else "Дневные").performClick()
            if (scene == dev.mydiary.presentation.ui.theme.DiaryScene.ALPINE ||
                scene == dev.mydiary.presentation.ui.theme.DiaryScene.FIREFLIES) {
                compose.waitForIdle()
                screenshot(if (scene.night) "v156-night" else "v156-day")
            }
            compose.onNode(hasText(scene.label) and hasAnyAncestor(isDialog())).performScrollTo().performClick()
            compose.waitForIdle()
            android.os.SystemClock.sleep(350)
            val first = previewFrame()
            android.os.SystemClock.sleep(850)
            check(!first.sameAs(previewFrame())) { "Неподвижный пейзаж: ${scene.label}" }
        }
        screenshot("v155-appearance")
        val folder = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "test-screenshots")
        repeat(24) { frame ->
            val image = previewFrame()
            File(folder, "motion-$frame.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
            android.os.SystemClock.sleep(130)
        }
        toggle.performClick().assertIsOff()
        android.os.SystemClock.sleep(400)
        val still = previewFrame()
        android.os.SystemClock.sleep(850)
        check(still.sameAs(previewFrame())) { "Пейзаж движется после отключения" }
        back()
        settingsPage("Оформление")
        toggle.assertIsOff()
        toggle.performClick().assertIsOn()
        back()
        back()
        waitFeed()
        screenshot("v155-feed")
        if (InstrumentationRegistry.getArguments().getString("checkPage") == "true") {
            waitText("Тёплый день")
            compose.onNodeWithText("Тёплый день").performClick()
            waitText("Страница дневника")
            screenshot("v156-page")
            back()
            waitFeed()
            compose.waitForIdle()
        }
        lateinit var active: android.graphics.drawable.AnimatedVectorDrawable
        compose.activityRule.scenario.onActivity { activity ->
            fun find(view: android.view.View): android.graphics.drawable.AnimatedVectorDrawable? {
                if (view is android.widget.ImageView) return view.drawable as? android.graphics.drawable.AnimatedVectorDrawable
                if (view is android.view.ViewGroup) {
                    for (i in 0 until view.childCount) find(view.getChildAt(i))?.let { return it }
                }
                return null
            }
            active = requireNotNull(find(activity.window.decorView))
            check(active.isRunning)
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME)
        val deadline = android.os.SystemClock.elapsedRealtime() + 8000
        var running = true
        while (running && android.os.SystemClock.elapsedRealtime() < deadline) {
            android.os.SystemClock.sleep(120)
            instrumentation.runOnMainSync { running = active.isRunning }
        }
        check(!running) { "Анимация осталась активной в фоне" }
    }

    private fun verifyDeletedEntry() {
        val session = compose.activity.session
        val rows = runBlocking { session.access { it.entries().trash().first() } }
        check(rows.any { it.title == "Тёплый день" }) { "Запись не попала в корзину" }
    }

    private fun checkPageDesign() {
        fun icon(name: String) = compose.onNodeWithContentDescription(name)
        fun waitIcon(name: String) = compose.waitUntil(15_000) {
            compose.onAllNodesWithContentDescription(name).fetchSemanticsNodes().isNotEmpty()
        }
        fun landscape() = compose.onNodeWithTag("paper-landscape", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        fun checkFixedScene(name: String) {
            compose.waitForIdle()
            val before = landscape()
            icon("Текст записи").performScrollTo().performClick()
            waitIcon("Форматирование")
            screenshot("${name}Keyboard25")
            val after = landscape()
            check(kotlin.math.abs(before.bottom - after.bottom) <= 1f &&
                kotlin.math.abs(before.top - after.top) <= 1f) { "Фон сдвинулся при вводе: $before → $after" }
            icon("Форматирование").performClick()
            waitText("Шрифт")
            compose.waitForIdle()
            check(kotlin.math.abs(landscape().bottom - before.bottom) <= 1f)
            icon("Вернуться к клавиатуре").performClick()
            waitIcon("Списки")
            androidx.test.espresso.Espresso.closeSoftKeyboard()
            waitText("Вставить")
        }
        val title = "Тихое утро у озера"
        val body = "Вышла к воде до рассвета. На другом берегу ещё горели редкие огни.\n\nМы сели на старый причал и слушали, как в камышах просыпаются птицы."
        icon("Новая запись").performClick()
        waitText("Новая страница")
        screenshot("emptyPage25")
        compose.onNodeWithText("Вставить").performClick()
        waitText("Добавить на страницу")
        screenshot("insert25")
        compose.onNodeWithText("Задача").performScrollTo().performClick()
        waitText("Задача")
        compose.onAllNodes(hasSetTextAction())[2].performTextInput("Распечатать фотографии")
        icon("Заголовок записи").performTextInput(title)
        icon("Текст записи").performTextInput(body)
        androidx.test.espresso.Espresso.closeSoftKeyboard()
        waitText("Вставить")
        icon("Текст записи").performScrollTo()
        screenshot("dayEditor25")
        checkFixedScene("day")
        icon("Предпросмотр").performScrollTo().performClick()
        waitText("Предпросмотр")
        compose.onNodeWithText(title).assertExists()
        icon("К редактированию").performClick()
        compose.onNodeWithText("Сохранить").performClick()
        waitText("Страница дневника")
        waitText(title)
        screenshot("dayReader25")
        back()
        waitFeed()
        icon("Тема дневника").performClick()
        compose.onNodeWithText("Ночные").performClick()
        compose.onNodeWithText("Ночная сакура").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText(title).performClick()
        waitText("Страница дневника")
        screenshot("nightReader25")
        icon("Действия с записью").performClick()
        waitText("История изменений")
        compose.onNodeWithText("В корзину").performClick()
        waitText("Оставить")
        compose.onNodeWithText("Оставить").performClick()
        icon("Редактировать").performClick()
        waitText("Редактирование")
        screenshot("nightEditor25")
        checkFixedScene("night")
        back()
        waitText("Страница дневника")
        back()
        waitFeed()
        compose.onNodeWithText("Календарь").performClick()
        waitText("Сегодня")
        compose.waitForIdle()
        val day = java.time.LocalDate.now()
        val fmt = java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.forLanguageTag("ru"))
        val middle = day.withDayOfMonth(15).format(fmt)
        val origin = icon(middle).fetchSemanticsNode().boundsInRoot.left
        compose.mainClock.autoAdvance = false
        try {
            icon("Следующий месяц").performClick()
            compose.mainClock.advanceTimeBy(125)
            val x = icon(middle).fetchSemanticsNode().boundsInRoot.left
            check(x < origin - 3f) { "Календарь не сдвинулся: $origin → $x" }
            screenshot("calendarSlide25")
            compose.mainClock.advanceTimeBy(650)
        } finally { compose.mainClock.autoAdvance = true }
        waitText(day.plusMonths(1).format(fmt))
        compose.onNodeWithTag("month-grid").performTouchInput { swipeRight() }
        waitText(day.format(fmt))
        val month = day.format(java.time.format.DateTimeFormatter.ofPattern("LLLL yyyy", java.util.Locale.forLanguageTag("ru")))
        compose.onNodeWithText(month.replaceFirstChar { it.titlecase() }).performClick()
        waitIcon("Следующий год")
        icon("Следующий год").performClick()
        waitText(day.plusYears(1).format(fmt))
        compose.onNodeWithTag("month-grid").performTouchInput { swipeRight() }
        waitText(day.format(fmt))
        compose.onNodeWithText("Сегодня").performClick()
        waitIcon("Предыдущий месяц")
        screenshot("calendar25")
    }

    private fun checkJournalUx() {
        for (scene in listOf(DiaryScene.SPRING, DiaryScene.NIGHT_SAKURA)) {
            val palette = scene.colors()
            with(palette) {
                for ((ink, background) in listOf(onSurface to surface, onSurfaceVariant to surface,
                    onPrimary to primary, onPrimaryContainer to primaryContainer, error to surface,
                    onSurfaceVariant to this.background)) {
                    val a = ink.luminance() + .05f
                    val b = background.luminance() + .05f
                    check(maxOf(a, b) / minOf(a, b) >= 4.5f) { "$scene $ink $background" }
                }
            }
        }
        fun target(node: SemanticsNodeInteraction) {
            node.assertWidthIsAtLeast(47.5.dp).assertHeightIsAtLeast(47.5.dp)
        }
        waitText("Написать первую запись")
        target(compose.onNodeWithContentDescription("Меню"))
        target(compose.onNodeWithContentDescription("Поиск и фильтры"))
        target(compose.onNodeWithContentDescription("Новая запись"))
        screenshot("start25")
        compose.onNodeWithText("Написать первую запись").performScrollTo().performClick()
        waitText("Новая страница")
        compose.onNodeWithText("Сохранить").assertIsNotEnabled()
        screenshot("blank25")
        val note = "Сегодня впервые увидела снег за окном."
        compose.onNodeWithContentDescription("Текст записи").performScrollTo().performTextInput(note)
        compose.onNodeWithText("Сохранить").assertIsEnabled().performClick()
        waitText("Страница дневника")
        waitText(note)
        screenshot("first25")
        back()
        waitFeed()
        waitText(note)
        target(compose.onNodeWithContentDescription("В избранное"))
        screenshot("saved25")
        compose.onNodeWithText(note).performTouchInput { longClick() }
        waitText("Показать в календаре")
        screenshot("actions25")
        compose.onNodeWithText("Показать в календаре").performScrollTo().performClick()
        compose.waitUntil(20_000) { compose.onAllNodesWithTag("month-grid").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        screenshot("month25")
        val date = java.time.LocalDate.now()
        val format = java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.forLanguageTag("ru"))
        target(compose.onNodeWithContentDescription(date.withDayOfMonth(1).format(format)))
        val current = hasContentDescription(date.format(format))
        val number = hasText(date.dayOfMonth.toString()) and hasAnyAncestor(current)
        val mood = hasContentDescription("Настроение:", substring = true) and hasAnyAncestor(current)
        compose.onNode(number, useUnmergedTree = true).assertExists()
        compose.onNode(mood, useUnmergedTree = true).assertDoesNotExist()
        val other = date.withDayOfMonth(if (date.dayOfMonth == 1) 2 else 1)
        compose.onNodeWithContentDescription(other.format(format)).performClick()
        compose.onNode(mood, useUnmergedTree = true).assertExists()
        compose.onNode(number, useUnmergedTree = true).assertDoesNotExist()
        compose.onNode(current).performClick()
        compose.onNode(number, useUnmergedTree = true).assertExists()
        compose.onNode(mood, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("month-grid").performTouchInput { swipeLeft() }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithContentDescription(date.plusMonths(1).withDayOfMonth(1).format(format)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Предыдущий месяц").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription(date.withDayOfMonth(1).format(format)).assertExists()
    }

    @Test fun dailySticker() {
        waitText("Создать дневник")
        compose.onNodeWithText("PIN").performTextInput("123456")
        compose.onNodeWithText("Повторите PIN").performTextInput("123456")
        compose.onNodeWithText("Создать дневник").performScrollTo().performClick()
        waitFeed()
        compose.onNodeWithContentDescription("Новая запись").performClick()
        waitText("Новая страница")
        compose.onNodeWithContentDescription("Настроение: Спокойный").performClick()
        waitText("Больше")
        compose.onNodeWithText("Коты").assertDoesNotExist()
        compose.onNodeWithContentDescription("Выбрать настроение: Улыбающийся").performClick()
        compose.onNodeWithContentDescription("Настроение: Улыбающийся").performClick()
        compose.onNodeWithText("Больше").performClick()
        waitText("Коты")
        compose.onNodeWithText("Коллаж").assertDoesNotExist()
        compose.onNodeWithText("Моно").assertDoesNotExist()
        compose.onNodeWithContentDescription("Стикер: Крутой").performClick()
        val label = "Настроение: Крутой. Стикер: Крутой"
        compose.onNodeWithContentDescription(label).assertExists()
        fun addSticker(name: String, mono: Boolean = false) {
            compose.onNodeWithText("Вставить").performClick()
            waitText("Стикеры")
            compose.onNodeWithText("Стикеры").performClick()
            waitText("Стикеры на странице")
            if (mono) compose.onNodeWithText("Моно").performClick()
            compose.onNodeWithContentDescription("Стикер: $name").performClick()
            compose.waitForIdle()
        }
        val butterfly = "На странице: Звёздная бабочка"
        addSticker("Звёздная бабочка")
        val node = compose.onNodeWithContentDescription(butterfly)
        val before = node.fetchSemanticsNode().boundsInRoot
        node.performTouchInput { swipe(center, center - androidx.compose.ui.geometry.Offset(120f, 0f), 400) }
        check(node.fetchSemanticsNode().boundsInRoot.left < before.left - 30f)
        node.performClick()
        compose.onNodeWithText("Маленький").performClick()
        check(node.fetchSemanticsNode().boundsInRoot.width < before.width)
        addSticker("Гербера", mono = true)
        compose.onNodeWithContentDescription("На странице: Гербера").performClick()
        compose.onNodeWithText("Убрать стикер").performClick()
        compose.onNodeWithContentDescription("На странице: Гербера").assertDoesNotExist()
        compose.onNodeWithContentDescription(label).assertExists()
        compose.onNodeWithContentDescription("Заголовок записи").performTextInput("Стикер дня")
        compose.onNodeWithText("Сохранить").performClick()
        waitText("Страница дневника")
        compose.onNodeWithContentDescription(label).assertExists()
        node.assertIsDisplayed()
        check(node.fetchSemanticsNode().boundsInRoot.width < before.width)
        back()
        waitFeed()
        compose.onNodeWithContentDescription(label).assertExists()

        compose.onNodeWithContentDescription("Новая запись").performClick()
        waitText("Новая страница")
        compose.onNodeWithContentDescription("Настроение: Спокойный. Стикер: Спокойный").performClick()
        compose.onNodeWithText("Больше").performClick()
        waitText("Эмодзи")
        compose.onNodeWithText("Эмодзи").performClick()
        compose.onNodeWithContentDescription("Настроение: Спокойный").assertExists()
        compose.onNodeWithContentDescription("Заголовок записи").performTextInput("Вторая запись")
        compose.onNodeWithText("Сохранить").performClick()
        waitText("Страница дневника")
        back()
        waitFeed()
        compose.onNodeWithContentDescription(label).assertExists()
        compose.onNodeWithContentDescription("Новая запись").performClick()
        waitText("Новая страница")
        compose.onNodeWithContentDescription("Настроение: Спокойный").assertExists()
    }

    @Test fun resumeImportAfterPickerLock() {
        val file = File(compose.activity.cacheDir, "many.txt")
        try {
            file.bufferedWriter().use { writer ->
                repeat(3000) { i ->
                    writer.appendLine("2026/12/16 11:20").appendLine().appendLine("Day $i")
                    writer.appendLine("A note").appendLine("-".repeat(45))
                }
            }
            waitText("Создать дневник")
            compose.onNodeWithText("PIN").performTextInput("123456")
            compose.onNodeWithText("Повторите PIN").performTextInput("123456")
            compose.onNodeWithText("Создать дневник").performScrollTo().performClick()
            waitFeed()
            val vm = compose.runOnIdle {
                androidx.lifecycle.ViewModelProvider(compose.activity)[dev.mydiary.presentation.viewmodel.AppViewModel::class.java]
            }
            compose.runOnIdle { vm.lock() }
            waitText("Открыть дневник")
            compose.runOnIdle { vm.parseImport(listOf(android.net.Uri.fromFile(file).toString())) }
            waitText("Разблокируйте дневник, чтобы продолжить импорт.")
            compose.onNodeWithText("PIN").performTextInput("123456")
            compose.onNodeWithText("Открыть дневник").performScrollTo().performClick()
            waitText("Импорт из My Diary")
            waitText("Найдено записей: 3000")
            compose.onNodeWithText("Импортировать (3000)").performScrollTo().performClick()
            waitText("Сохранение записей")
            compose.waitUntil(90000) {
                compose.onAllNodesWithText("Добавлено или обновлено записей: 3000").fetchSemanticsNodes().isNotEmpty()
            }
        } finally { file.delete() }
    }

    @Test fun firstRunTransfer() {
        org.junit.Assume.assumeFalse(english)
        waitText("Создать дневник")
        compose.onNodeWithText("Восстановить из копии").performScrollTo().performClick()
        waitText("Где хранится копия?")
        compose.onNodeWithText("Файл или облачная папка").assertExists()
        compose.onNodeWithText("WebDAV").assertExists()
        if (!BuildConfig.HAS_DRIVE) compose.onNodeWithText("Google Drive", substring = true).assertDoesNotExist()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.waitUntil(10_000) { compose.onAllNodesWithText("WebDAV").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("PIN").performTextInput("123456")
        compose.onNodeWithText("Повторите PIN").performTextInput("123456")
        compose.onNodeWithText("Создать дневник").performScrollTo().performClick()
        waitFeed()
        waitText("Перенести записи")
        compose.onNodeWithText("Перенести записи").performScrollTo().performClick()
        waitText("Мастер переноса")
    }

    @Test fun englishFirstRunTransfer() {
        org.junit.Assume.assumeTrue(english)
        waitText("Create diary")
        compose.onNodeWithText("Restore from backup").performScrollTo().performClick()
        waitText("Where is your backup?")
        compose.onNodeWithText("File or cloud folder").assertExists()
        compose.onNodeWithText("WebDAV").assertExists()
        if (!BuildConfig.HAS_DRIVE) compose.onNodeWithText("Google Drive", substring = true).assertDoesNotExist()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.waitUntil(10_000) { compose.onAllNodesWithText("WebDAV").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("PIN").performTextInput("123456")
        compose.onNodeWithText("Repeat PIN").performTextInput("123456")
        compose.onNodeWithText("Create diary").performScrollTo().performClick()
        waitFeed()
        waitText("Import entries")
        compose.onNodeWithText("Import entries").performScrollTo().performClick()
        waitText("Import wizard")
    }

    @Test fun drawPatternAndReopen() {
        fun draw() {
            compose.onNodeWithContentDescription("Графический ключ, сетка три на три")
                .performScrollTo().performTouchInput {
                    down(percentOffset(.17f, .17f))
                    moveTo(percentOffset(.5f, .17f))
                    moveTo(percentOffset(.83f, .17f))
                    moveTo(percentOffset(.83f, .5f))
                    moveTo(percentOffset(.83f, .83f))
                    up()
                }
        }
        waitText("Создать дневник")
        compose.onNodeWithText("PIN").performTextInput("123456")
        compose.onNodeWithText("Повторите PIN").performTextInput("123456")
        compose.onNodeWithText("Создать дневник").performScrollTo().performClick()
        waitFeed()
        menuItem("Настройки")
        settingsPage("Конфиденциальность")
        compose.onNodeWithText("Настроить графический ключ").performScrollTo().performClick()
        draw()
        waitText("Повторите рисунок")
        draw()
        waitText("Текущий PIN")
        compose.onNodeWithText("Текущий PIN").performTextInput("123456")
        compose.onNodeWithText("Подтвердить").performClick()
        waitText("Перейти на PIN")
        back()
        compose.onNodeWithText("Выйти и заблокировать").performScrollTo().performClick()
        waitText("Нарисуйте графический ключ")
        draw()
        waitFeed()
    }

    @Test fun createReadEditDelete() {
        val ux = InstrumentationRegistry.getArguments().getString("journalUx") == "true"
        waitText("PIN")
        if (InstrumentationRegistry.getArguments().getString("design25") == "true") screenshot("pin25")
        if (ux) {
            screenshot("welcome25")
            compose.onNodeWithText("Восстановить из копии").performScrollTo().performClick()
            waitText("WebDAV")
            screenshot("recover25")
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            compose.waitUntil(10_000) { compose.onAllNodesWithText("WebDAV").fetchSemanticsNodes().isEmpty() }
        }
        val creating = compose.onAllNodesWithText("Создать дневник").fetchSemanticsNodes().isNotEmpty()
        compose.onNodeWithText("PIN", substring = false).performTextInput("123456")
        if (ux) {
            compose.onNodeWithText("Повторите PIN").performTextInput("654321")
            waitText("Коды не совпадают. Проверьте оба поля.")
            compose.onNodeWithText("Создать дневник").assertIsNotEnabled()
            compose.onNodeWithText("Повторите PIN").performTextClearance()
        }
        if (creating) compose.onNodeWithText("Повторите PIN").performTextInput("123456")
        compose.onNodeWithText(if (creating) "Создать дневник" else "Открыть дневник").performScrollTo().performClick()
        waitFeed()
        if (InstrumentationRegistry.getArguments().getString("pageDesign") == "true") return checkPageDesign()
        if (ux) return checkJournalUx()
        if (InstrumentationRegistry.getArguments().getString("design25") == "true") {
            val session = compose.activity.session
            runBlocking {
                session.access { db ->
                    suspend fun page(day: Int, title: String, body: String, tags: List<String> = emptyList()) {
                        val time = java.time.LocalDateTime.of(2026, 12, day, when (day) { 5 -> 14; 2 -> 8; else -> 10 },
                            when (day) { 5 -> 4; 2 -> 49; else -> 0 }).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                        db.entries().write(Entry("sample$day", title, body, time, tags = tags))
                    }
                    page(12, "Имба дневник", "Ну все, навайбкодил безопасный дневник. Теперь никто не прочитает его я надеюсь.")
                    page(5, "Ух ты почему это так плохо выглядит?", "Надо оптимизировать приложение. Почему то оно лагает на старом телефоне. Причём даже при открытии.", listOf("ух ты теги!"))
                    page(2, "Да у нас все путем", "Первая страница из нового приложения дневника.")
                }
            }
            waitText("Имба дневник")
            screenshot("feed25")
            compose.onNodeWithText("#ух ты теги!").assertHeightIsAtLeast(47.5.dp)
            compose.onNodeWithContentDescription("Тема дневника").performClick()
            compose.onNodeWithText("Ночные").performClick()
            compose.onNodeWithText("Ночная сакура").performScrollTo().performClick()
            compose.waitForIdle()
            screenshot("cardsnight25")
            compose.onNodeWithContentDescription("Тема дневника").performClick()
            compose.onNodeWithText("Дневные").performClick()
            compose.onNodeWithText("Весенний свет").performScrollTo().performClick()
            compose.waitForIdle()
            compose.onNodeWithText("Имба дневник").performClick()
            waitText("Страница дневника")
            waitText("Имба дневник")
            screenshot("read25")
            compose.onNodeWithContentDescription("Редактировать").performClick()
            waitText("Редактирование")
            waitText("Имба дневник")
            screenshot("edit25")
            back()
            waitText("Страница дневника")
            back()
            waitFeed()
            compose.onAllNodesWithContentDescription("В избранное")[0].performClick()
            compose.onNodeWithText("Избранное").performClick()
            waitText("Имба дневник")
            compose.onNodeWithText("Дневник").performClick()
            compose.waitForIdle()
            compose.onNodeWithText("Календарь").performClick()
            waitText("Сегодня")
            screenshot("calendar25")
            compose.onNodeWithText("Статистика").performClick()
            waitText("365 дней")
            screenshot("stats25")
            compose.onNodeWithText("Дневник").performClick()
            waitFeed()
            menuItem("Настройки")
            waitText("Оформление")
            screenshot("settings25")
            back()
            waitFeed()
            compose.onNodeWithContentDescription("Тема дневника").performClick()
            compose.onNodeWithText("Ночные").performClick()
            compose.onNodeWithText("Ночная сакура").performScrollTo().performClick()
            compose.waitForIdle()
            screenshot("night25")
            menuItem("Настройки")
            return
        }
        if (InstrumentationRegistry.getArguments().getString("check24") == "true") {
            menuItem("Настройки")
            settingsPage("Резервные копии")
            waitText("Отправить в облако")
            if (!BuildConfig.HAS_DRIVE) compose.onNodeWithText("Google Drive", substring = true).assertDoesNotExist()
            compose.onNodeWithText("Сохранить зашифрованную копию").performScrollTo().assertIsEnabled()
            compose.onNodeWithText("Восстановить из файла").performScrollTo().assertIsEnabled()
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Облачная папка"))
            compose.onNodeWithText("Облачная папка").performClick()
            compose.onNodeWithText("Выбрать облачную папку").performScrollTo().assertIsEnabled()
            compose.onNodeWithText("Облачная папка").performScrollTo().performClick()
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("WebDAV"))
            compose.onNodeWithText("WebDAV").performClick()
            compose.onNodeWithText("Подключить WebDAV").performScrollTo().performClick()
            waitText("Пароль приложения")
            return
        }
        if (InstrumentationRegistry.getArguments().getString("check23") == "true") {
            compose.onNodeWithContentDescription("Новая запись").performClick()
            waitText("Новая страница")
            compose.onNodeWithContentDescription("Шаблоны").performClick()
            waitText("Итоги дня")
            compose.onNodeWithText("Итоги дня").performClick()
            compose.waitForIdle()
            compose.onNodeWithContentDescription("Порядок блоков").performClick()
            waitText("Порядок блоков")
            compose.onNodeWithContentDescription("Переместить блок 1").performTouchInput {
                swipe(center, center.copy(y = center.y + height * 1.4f), durationMillis = 450)
            }
            compose.onNodeWithText("Готово").performClick()
            compose.onNodeWithText("Вставить").performClick()
            compose.onNodeWithText("Разделитель").performScrollTo().performClick()
            compose.onNodeWithContentDescription("Предпросмотр").performScrollTo().performClick()
            waitText("Предпросмотр")
            compose.onNodeWithText("✦").assertExists()
            compose.onNodeWithContentDescription("К редактированию").performClick()
            compose.onNodeWithText("Сохранить").performClick()
            waitText("Страница дневника")
            compose.onNodeWithText("✦").assertExists()
            val page = runBlocking { compose.activity.session.access { it.entries().allForExport().single().domain() } }
            check(page.body.startsWith("Что я чувствую?")) { "Не изменён порядок блоков" }
            check(page.blocks.last().kind == BlockKind.DIVIDER && !page.draft)
            return
        }
        if (InstrumentationRegistry.getArguments().getString("check20") == "true") {
            compose.activityRule.scenario.onActivity { it.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
            val session = compose.activity.session
            val now = System.currentTimeMillis()
            runBlocking {
                session.access { db ->
                    db.entries().write(Entry("forest", "Дорога к озеру", "Утром мы вышли на горный маршрут. Сосновый лес пах хвоей. Вечером у озера разожгли костёр.", now))
                    db.entries().write(Entry("hike", "Выходные в горах", "Горный маршрут через сосновый лес к озеру.", now - 86400000L, tags = listOf("поход")))
                }
            }
            waitText("Дорога к озеру")
            compose.onNodeWithText("Дорога к озеру").performClick()
            waitText("Страница дневника")
            compose.waitForIdle()
            compose.onNodeWithContentDescription("Действия с записью").performClick()
            waitText("Анализ записи")
            compose.onNodeWithText("Анализ записи").performClick()
            waitText("Предложенные теги")
            screenshot("v20-insights")
            compose.onNodeWithText("#поход").performClick()
            compose.waitUntil(10000) { runBlocking { session.access { it.entries().get("forest")?.tags == "поход" } } }
            compose.onNodeWithText("Выходные в горах").performScrollTo().performClick()
            compose.waitForIdle()
            waitText("Выходные в горах")
            back()
            back()
            waitFeed()
            menuItem("Настройки")
            settingsPage("Синхронизация")
            waitText("Настроить WebDAV")
            screenshot("v20-sync")
            return
        }
        if (InstrumentationRegistry.getArguments().getString("check19") == "true") {
            val session = compose.activity.session
            val zone = java.time.ZoneId.systemDefault()
            val year = java.time.LocalDate.now().year
            val photo = java.io.ByteArrayOutputStream().use { out ->
                val art = compose.activity.getDrawable(R.drawable.landscape_alpine)!!
                val bitmap = Bitmap.createBitmap(480, 204, Bitmap.Config.ARGB_8888)
                art.setBounds(0,0,480,204)
                art.draw(android.graphics.Canvas(bitmap))
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
                out.toByteArray()
            }
            runBlocking {
                session.access { db ->
                    val rows = (1..12).flatMap { m ->
                        (1..(4 + (m * 5 % 9))).map { n ->
                            val day = java.time.LocalDate.of(year, m, n * 2)
                            Entry("year-$m-$n", "Прогулка у озера", "Вечером зажглись первые звёзды над водой.",
                                day.atStartOfDay(zone).toInstant().toEpochMilli(), if (m == 7) Mood.SMILE else Mood.entries[n % 8],
                                tags = if (n % 2 == 0) listOf("природа","лето") else listOf("природа"))
                        }
                    }
                    db.entries().insertAll(rows.map(dev.mydiary.data.local.EntryEntity::from))
                    db.entries().write(rows.first().copy(title = "На перевале", blocks = listOf(Block(BlockKind.PHOTO, jpeg = photo))))
                }
            }
            menuItem("Мой год")
            waitText("Самые счастливые месяцы")
            screenshot("v19-year")
            compose.onNodeWithText("Июль").performClick()
            compose.waitForIdle()
            compose.onNode(hasText("Июль ·", substring = true)).assertExists()
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            compose.waitForIdle()
            if (compose.onAllNodesWithTag("diary-header").fetchSemanticsNodes().isNotEmpty()) menuItem("Мой год")
            val list = compose.onNode(hasScrollToIndexAction() and
                SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange))
            list.performScrollToIndex(4)
            compose.waitForIdle()
            screenshot("v19-activity")
            list.performScrollToIndex(6)
            compose.onNodeWithContentDescription("Другое воспоминание").performClick()
            compose.onNode(hasContentDescription("Фото от", substring = true)).performClick()
            waitText("Страница дневника")
            back()
            waitText("Мой год")
            back()
            waitFeed()
            compose.onNodeWithContentDescription("Поиск и фильтры").performClick()
            compose.onNodeWithText("Фото").performClick()
            waitText("На перевале")
            compose.onNodeWithText("Период").performClick()
            waitText("Применить")
            compose.onNodeWithContentDescription("Отмена").performClick()
            screenshot("v19-search")
            return
        }
        if (InstrumentationRegistry.getArguments().getString("check18") == "true") {
            if (creating) {
                compose.onNodeWithContentDescription("Новая запись").performClick()
                waitText("Новая страница")
                compose.onNodeWithContentDescription("Заголовок записи").performTextInput("Переходы")
                compose.onNodeWithText("Сохранить").performClick()
                waitText("Страница дневника")
                back()
            }
            waitText("Переходы")
            menuItem("Дневники")
            waitText("Новый дневник")
            compose.onNodeWithText("Новый дневник").performClick()
            compose.onNodeWithText("Название дневника").performTextInput("Путешествия")
            compose.onNodeWithText("Создать").performClick()
            waitText("Путешествия")
            compose.waitForIdle()
            compose.onNodeWithText("Переходы").assertDoesNotExist()
            menuItem("Дневники")
            waitText("Новый дневник")
            screenshot("v18-books")
            compose.onNodeWithText("Мои страницы").performClick()
            waitText("Переходы")
            menuItem("Мой год")
            waitText("Записи по месяцам")
            screenshot("v18-year")
            back()
            waitText("Переходы")
            compose.onNodeWithText("Переходы").performClick()
            waitText("Страница дневника")
            compose.onNodeWithContentDescription("Действия с записью").performClick()
            compose.onNodeWithText("В другой дневник").performClick()
            compose.onNodeWithText("Путешествия").performClick()
            waitFeed()
            compose.waitForIdle()
            compose.onNodeWithText("Переходы").assertDoesNotExist()
            menuItem("Дневники")
            waitText("Новый дневник")
            compose.onNodeWithText("Путешествия").performClick()
            waitText("Переходы")
            compose.onNodeWithText("Переходы").performClick()
            waitText("Страница дневника")
            compose.onNodeWithContentDescription("Действия с записью").performClick()
            compose.onNodeWithText("В капсулу времени").performClick()
            compose.onNodeWithText("Далее").performClick()
            compose.onNodeWithText("Запечатать").performClick()
            waitText("Путешествия")
            compose.waitForIdle()
            compose.onNodeWithText("Переходы").assertDoesNotExist()
            menuItem("Капсула времени")
            waitText("Письмо себе в будущее")
            compose.onNodeWithText("Откроется", substring = true).assertExists()
            screenshot("v18-capsule")
            return
        }
        if (InstrumentationRegistry.getArguments().getString("checkNavigation") == "true") {
            fun tab(label: String) = compose.onNode(hasText(label) and hasClickAction()).performClick()
            val empty = "В избранном пока пусто"
            compose.waitForIdle()
            compose.mainClock.autoAdvance = false
            try {
                tab("Избранное")
                compose.mainClock.advanceTimeBy(80)
                compose.onNodeWithTag("diary-header").assertExists()
                val entering = compose.onNodeWithText(empty).fetchSemanticsNode().boundsInRoot.left
                compose.mainClock.advanceTimeBy(400)
                compose.onNodeWithTag("diary-header").assertDoesNotExist()
                val settled = compose.onNodeWithText(empty).fetchSemanticsNode().boundsInRoot.left
                check(entering > settled) { "Вкладка не сдвинулась: $entering → $settled" }
                tab("Статистика")
                compose.mainClock.advanceTimeBy(64)
                tab("Календарь")
                compose.mainClock.advanceTimeBy(64)
                tab("Дневник")
                compose.mainClock.advanceTimeBy(500)
            } finally { compose.mainClock.autoAdvance = true }
            waitFeed()
            menuItem("Корзина")
            waitText("Корзина пуста")
            back()
            waitFeed()
            menuItem("Медиатека")
            waitText("Рисунки")
            back()
            waitFeed()
            menuItem("Настройки")
            settingsPage("Оформление")
            back()
            back()
            waitFeed()
            compose.onNodeWithContentDescription("Новая запись").performClick()
            waitText("Новая страница")
            compose.onNodeWithContentDescription("Заголовок записи").performTextInput("Переходы")
            compose.onNodeWithText("Сохранить").performClick()
            waitText("Страница дневника")
            back()
            waitFeed()
            compose.waitForIdle()
            compose.mainClock.autoAdvance = false
            try {
                compose.onNodeWithText("Переходы").performClick()
                compose.mainClock.advanceTimeBy(96)
                // Title must already be on the incoming page while the outgoing card is still present.
                val titles = compose.onAllNodesWithText("Переходы").fetchSemanticsNodes()
                check(titles.size == 2) { "Во время перехода нет заголовка страницы" }
                val startX = titles.maxOf { it.boundsInRoot.left }
                compose.mainClock.advanceTimeBy(400)
                val endX = compose.onNodeWithText("Переходы").fetchSemanticsNode().boundsInRoot.left
                check(startX > endX + 10f) { "Нет сдвига страницы: $startX → $endX" }
            } finally { compose.mainClock.autoAdvance = true }
            waitText("Страница дневника")
            compose.onNodeWithContentDescription("Редактировать").performClick()
            waitText("Редактирование")
            compose.onNodeWithText("Сохранить").performClick()
            waitText("Страница дневника")
            checkPageBack()
            return
        }
        if (InstrumentationRegistry.getArguments().getString("check17") == "true") {
            compose.onNodeWithContentDescription("Новая запись").performClick()
            waitText("Новая страница")
            compose.onNodeWithText("Вставить").performClick()
            compose.onNodeWithText("Рисунок").performScrollTo().performClick()
            waitText("Прикрепить")
            compose.onNodeWithTag("drawing").performTouchInput { swipe(topLeft, bottomRight) }
            compose.onNodeWithTag("drawing").performTouchInput { swipeLeft() }
            compose.onNodeWithContentDescription("Отменить штрих").performClick()
            compose.onNodeWithText("Прикрепить").performClick()
            compose.waitUntil(10000) { compose.onAllNodesWithContentDescription("Фотография").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Вставить").performClick()
            compose.onNodeWithText("Аудио").performScrollTo().performClick()
            waitText("Начать")
            compose.onNodeWithText("Начать").performClick()
            waitText("Идёт запись")
            compose.waitUntil(10000) { compose.onAllNodes(hasText("Прикрепить") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
            android.os.SystemClock.sleep(1600)
            compose.onNodeWithText("Прикрепить").performClick()
            waitText("Аудиозапись")
            compose.onNodeWithText("Сохранить").performClick()
            waitText("Страница дневника")
            back()
            waitFeed()
            menuItem("Медиатека")
            waitText("Рисунки")
            compose.onNodeWithText("Аудио").performClick()
            compose.onNodeWithText("Рисунок").assertDoesNotExist()
            compose.onNodeWithText("Все").performClick()
            waitText("Рисунок")
            screenshot("v17-library")
            compose.onNodeWithText("Аудиозапись").performClick()
            waitText("Страница дневника")
            compose.onNodeWithContentDescription("Воспроизвести").performScrollTo().performClick()
            compose.waitUntil(8000) { compose.onAllNodesWithContentDescription("Пауза").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("Пауза").performClick()
            screenshot("v17-page")
            return
        }
        if (InstrumentationRegistry.getArguments().getString("checkRestored") == "true") {
            waitText("Тёплый день")
            compose.onNodeWithText("Тёплый день").performClick()
            waitText("Страница дневника")
            waitText("Тёплый день")
            return
        }
        if (InstrumentationRegistry.getArguments().getString("checkFolder") == "true") {
            menuItem("Настройки")
            settingsPage("Резервные копии")
            val cloud = InstrumentationRegistry.getArguments().getString("cloud") == "true"
            val folder = if (cloud) "Облачная папка" else "Папка на устройстве"
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(folder))
            compose.onNodeWithText(folder).performClick()
            compose.onNodeWithText(if (cloud) "Выбрать облачную папку" else "Выбрать папку").performScrollTo().performClick()
            // Select a disposable directory in Android's system picker during this optional test.
            compose.waitUntil(120000) { runCatching { compose.onAllNodesWithText("Открыть дневник").fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false) }
            compose.onNodeWithText("PIN").performTextInput("123456")
            compose.onNodeWithText("Открыть дневник").performScrollTo().performClick()
            compose.waitUntil(30000) { compose.onAllNodesWithText("Создать копию сейчас").fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithTag("diary-header").fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText("Оформление").fetchSemanticsNodes().isNotEmpty() }
            if (compose.onAllNodesWithTag("diary-header").fetchSemanticsNodes().isNotEmpty()) menuItem("Настройки")
            if (compose.onAllNodesWithText("Оформление").fetchSemanticsNodes().isNotEmpty()) settingsPage("Резервные копии")
            waitText("Создать копию сейчас")
            compose.onNodeWithText("Создать копию сейчас").performScrollTo().performClick()
            waitText("Копия сохранена. Контрольная сумма совпала")
            compose.onNodeWithText("Проверить или восстановить").performScrollTo().performClick()
            compose.waitUntil(10000) { compose.onAllNodes(hasText(" · ", substring = true) and hasClickAction() and hasAnyAncestor(isDialog())).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(hasText(" · ", substring = true) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
            compose.onNodeWithText("PIN резервной копии").performTextInput("123456")
            compose.onNodeWithText("Проверить без замены").performClick()
            compose.waitUntil(10000) { compose.onAllNodesWithText("Копия проверена.", substring = true).fetchSemanticsNodes().isNotEmpty() }
            return
        }
        if (InstrumentationRegistry.getArguments().getString("check16") == "true") {
            check(!creating)
            waitText("Поход к озеру")
            compose.onNodeWithText("Поход к озеру").performClick()
            waitText("Взять термос")
            val task = compose.onNodeWithText("Взять термос")
            if (compose.onAllNodes(isOff() and hasText("Взять термос")).fetchSemanticsNodes().isNotEmpty()) task.performClick()
            compose.waitUntil(10000) { compose.onAllNodes(isOn() and hasText("Взять термос")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("Действия с записью").performClick()
            compose.onNodeWithText("История изменений").performClick()
            waitText("История изменений")
            compose.onAllNodes(hasText("Поход к озеру") and hasClickAction()).onFirst().performClick()
            waitText("Восстановить версию")
            compose.onNodeWithText("Восстановить версию").performClick()
            compose.waitUntil(10000) { compose.onAllNodes(isOff() and hasText("Взять термос")).fetchSemanticsNodes().isNotEmpty() }
            screenshot("v16-history")
            back()
            menuItem("Настройки")
            settingsPage("Резервные копии")
            waitText("Подключить WebDAV")
            screenshot("v16-backups")
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Облачная папка"))
            compose.onNodeWithText("Облачная папка").performClick()
            compose.onNodeWithText("Выбрать облачную папку").performScrollTo().assertIsEnabled()
            compose.onNodeWithText("Облачная папка").performScrollTo().performClick()
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("WebDAV"))
            compose.onNodeWithText("WebDAV").performClick()
            compose.onNodeWithText("Подключить WebDAV").performScrollTo().performClick()
            waitText("Пароль приложения")
            return
        }
        if (InstrumentationRegistry.getArguments().getString("checkTrash") == "true") {
            verifyDeletedEntry()
            menuItem("Корзина")
            waitText("Восстановить")
            compose.onNodeWithText("Восстановить").performClick()
            waitText("Корзина пуста")
            back()
            waitText("Тёплый день")
            return
        }
        if (InstrumentationRegistry.getArguments().getString("checkPolish") == "true") {
            check(!creating)
            waitText("Поход к озеру")
            compose.onNodeWithText("Поход к озеру").performClick()
            waitText("Собрать рюкзак")
            val task = compose.onNodeWithText("Взять термос")
            fun waitDescription(label: String) {
                compose.waitUntil(10000) { compose.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty() }
            }
            // Also support re-running after an interrupted test on the same diary.
            if (compose.onAllNodes(isOn() and hasText("Взять термос")).fetchSemanticsNodes().isNotEmpty()) {
                task.performClick()
                waitDescription("Выполнено задач: 1 из 2")
            }
            if (compose.onAllNodesWithContentDescription("Убрать из избранного").fetchSemanticsNodes().isNotEmpty()) {
                compose.onNodeWithContentDescription("Убрать из избранного").performClick()
                waitDescription("В избранное")
            }
            task.assertIsOff()
            compose.onNodeWithContentDescription("Выполнено задач: 1 из 2").assertExists()
            compose.onNodeWithContentDescription("В избранное").performClick()
            waitDescription("Убрать из избранного")
            task.performClick()
            waitDescription("Выполнено задач: 2 из 2")
            task.assertIsOn()
            compose.onNodeWithText("Все задачи выполнены", useUnmergedTree = true).assertIsDisplayed()
            screenshot("v158-complete")
            back()
            waitFeed()
            compose.onNode(hasText("Избранное") and hasClickAction()).performClick()
            waitText("Поход к озеру")
            compose.onNodeWithContentDescription("Выполнено задач: 2 из 2").assertExists()
            screenshot("v158-favorites")
            compose.onNodeWithText("Поход к озеру").performClick()
            waitText("Взять термос")
            task.assertIsOn().performClick()
            compose.waitUntil(10000) { compose.onAllNodes(isOff() and hasText("Взять термос")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("Убрать из избранного").performClick()
            compose.waitUntil(10000) { compose.onAllNodesWithContentDescription("В избранное").fetchSemanticsNodes().isNotEmpty() }
            back()
            waitText("Тёплый день")
            compose.onNodeWithText("Поход к озеру").assertDoesNotExist()
            return
        }
        if (InstrumentationRegistry.getArguments().getString("verifyPinUpdate") == "true") {
            check(!creating)
            waitText("Тёплый день")
            waitText("Вечерняя прогулка по первому снегу")
            menuItem("Настройки")
            settingsPage("Конфиденциальность")
            waitText("Последний вход по PIN")
            for (stage in listOf("Проверка PIN ·", "Открытие базы ·", "Подготовка ленты ·")) {
                val node = compose.onNodeWithText(stage, substring = true).performScrollTo().assertIsDisplayed()
                android.util.Log.i("PinUpdateTest", node.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].first().text)
            }
            return
        }
        if (InstrumentationRegistry.getArguments().getString("checkMotion") == "true") {
            checkSceneMotion()
            return
        }
        if (InstrumentationRegistry.getArguments().getString("checkPaperUpgrade") == "true") {
            check(!creating)
            waitText("Тёплый день")
            waitText("Поход к озеру")
            compose.onNodeWithText("Тёплый день").performClick()
            waitText("Страница дневника")
            compose.waitUntil(15000) { compose.onAllNodesWithContentDescription("Фотография").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("Редактировать").performClick()
            waitText("Редактирование")
            compose.onNodeWithContentDescription("Оформление страницы").performClick()
            waitText("Тёмная")
            compose.onNodeWithText("Тёмная").performClick()
            compose.onNodeWithText("Готово").performClick()
            compose.onNodeWithContentDescription("Назад").performClick()
            waitText("Страница дневника")
            waitText("Тёплый день")
            screenshot("v153-dark")
            return
        }
        if (InstrumentationRegistry.getArguments().getString("checkHeading") == "true") {
            check(!creating)
            waitText("Тёплый день")
            menuItem("Настройки")
            settingsPage("Оформление")
            compose.onNodeWithText("Рукописный · Caveat").assertIsSelected()
            return
        }
        if (InstrumentationRegistry.getArguments().getString("upgrade") == "true") {
            waitText("Тёплый день")
            waitText("Вечерняя прогулка по первому снегу")
            compose.onNodeWithText("Тёплый день").performClick()
            waitText("Страница дневника")
            compose.onNodeWithContentDescription("Убрать из избранного").assertExists()
            compose.onNodeWithContentDescription("Редактировать").performClick()
            waitText("Редактирование")
            compose.onNodeWithText("Вставить").performClick()
            compose.onNodeWithText("Фото").performScrollTo().performClick()
            // The test host selects a synthetic image in the system picker.
            compose.waitUntil(90000) {
                compose.activityRule.scenario.state == androidx.lifecycle.Lifecycle.State.RESUMED && (compose.onAllNodesWithText("PIN").fetchSemanticsNodes().isNotEmpty() ||
                    compose.onAllNodesWithContentDescription("Фотография").fetchSemanticsNodes().isNotEmpty())
            }
            if (compose.onAllNodesWithText("PIN").fetchSemanticsNodes().isNotEmpty()) {
                compose.onNodeWithText("PIN").performTextInput("123456")
                compose.onNodeWithText("Открыть дневник").performScrollTo().performClick()
            }
            compose.waitUntil(30000) { compose.onAllNodesWithContentDescription("Фотография").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Сохранить").performClick()
            waitText("Страница дневника")
            compose.waitUntil(10000) { compose.onAllNodesWithContentDescription("Фотография").fetchSemanticsNodes().isNotEmpty() }
            screenshot("v13-photo")
            compose.onNodeWithContentDescription("Назад").performClick()
            waitFeed()
            compose.waitUntil(15000) { compose.onAllNodesWithContentDescription("Фото 1 из 1").fetchSemanticsNodes().isNotEmpty() }
            screenshot("v152-feed")
            menuItem("Галерея")
            compose.waitUntil(15000) { compose.onAllNodesWithContentDescription("Фото 1 из 1").fetchSemanticsNodes().isNotEmpty() }
            screenshot("v152-gallery")
            menuItem("Классический")
            return
        }
        screenshot("01-empty-light")
        compose.onNodeWithContentDescription("Новая запись").performClick()
        waitText("Новая страница")
        compose.onNodeWithContentDescription("Заголовок записи").performTextInput("Маленькие радости")
        compose.onNodeWithText("Что хочется запомнить сегодня?").performTextInput("Горячий кофе, хорошая книга и немного времени для себя.\n\nСегодня получилось замедлиться и услышать свои мысли.")
        compose.onNodeWithText("Сохранить").performClick()
        waitText("Страница дневника")
        compose.onNodeWithText("Маленькие радости").assertIsDisplayed()
        screenshot("02-reader-light")
        compose.onNodeWithContentDescription("Редактировать").performClick()
        waitText("Редактирование")
        compose.onNodeWithContentDescription("Заголовок записи").performTextReplacement("Тёплый день")
        compose.onNodeWithText("Сохранить").performClick()
        waitText("Страница дневника")
        waitText("Тёплый день")
        compose.onNodeWithText("Тёплый день").assertIsDisplayed()
        compose.onNodeWithContentDescription("Назад").performClick()
        waitFeed()
        screenshot("03-list-light")
        compose.onNodeWithText("Тёплый день").performClick()
        waitText("Страница дневника")
        compose.onNodeWithContentDescription("Действия с записью").performClick()
        compose.onNodeWithText("В корзину").performClick()
        compose.onNodeWithText("Удалить", substring = false).performClick()
        waitFeed()
        waitText("Написать первую запись")
        verifyDeletedEntry()
        menuItem("Корзина")
        waitText("Восстановить")
        screenshot("v12-trash")
        compose.onNodeWithText("Восстановить").performClick()
        waitText("Корзина пуста")
        compose.onNode(hasText("Дневник") and hasClickAction()).performClick()
        waitText("Тёплый день")
        compose.onNodeWithContentDescription("В избранное").performClick()
        compose.onNode(hasText("Избранное") and hasClickAction()).performClick()
        waitText("Тёплый день")
        compose.onNode(hasText("Календарь") and hasClickAction()).performClick()
        waitText("Сегодня")
        compose.onNodeWithContentDescription("Предыдущий месяц").performClick()
        val date = java.time.LocalDate.now().minusMonths(1)
        val label = date.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.forLanguageTag("ru")))
        waitText(label)
        compose.onNodeWithContentDescription("Новая запись").performClick()
        waitText("Новая страница")
        compose.onNodeWithContentDescription("Настроение: Спокойный").performClick()
        waitText("Как прошёл день?")
        compose.onNodeWithContentDescription("Выбрать настроение: Улыбающийся").performClick()
        compose.onNodeWithText("Что хочется запомнить сегодня?").performTextInput("Вечерняя прогулка по первому снегу")
        compose.onNodeWithText("Сохранить").performClick()
        waitText("Страница дневника")
        compose.onNodeWithContentDescription("В избранное").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("Убрать из избранного").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Назад").performClick()
        waitText(label)
        waitText("Вечерняя прогулка по первому снегу")
        screenshot("v12-calendar")
        compose.onNode(hasText("Избранное") and hasClickAction()).performClick()
        waitText("Тёплый день")
        waitText("Вечерняя прогулка по первому снегу")
        screenshot("v12-favorites")
        compose.onNode(hasText("Дневник") and hasClickAction()).performClick()
        waitFeed()
        screenshot("v12-diary")
        menuItem("Компактный")
        waitText("Тёплый день")
        screenshot("v152-compact")
        menuItem("Классический")
        menuItem("Настройки")
        waitText("Оформление")
        screenshot("v154-settings")
        settingsPage("Редактор")
        compose.onNodeWithText("В точку").performClick()
        screenshot("v154-editor")
        back()
        waitText("В точку · 17 sp · 153%")
        settingsPage("Конфиденциальность")
        waitText("Вход по биометрии")
        waitText("Последний вход по PIN")
        for (stage in listOf("Проверка PIN ·", "Открытие базы ·", "Подготовка ленты ·")) {
            compose.onNodeWithText(stage, substring = true).performScrollTo().assertIsDisplayed()
        }
        back()
        settingsPage("Резервные копии")
        waitText("Сохранить зашифрованную копию")
        compose.onNodeWithText("Копировать раз в сутки").performScrollTo().assertIsDisplayed()
        back()
        settingsPage("Импорт и экспорт")
        compose.onNodeWithText("PDF").assertIsEnabled()
        compose.onNodeWithText("Markdown").assertIsEnabled()
        compose.onNodeWithText("Импорт из My Diary").performClick()
        waitText("Выбрать файлы")
        back()
        waitText("Экспорт записей")
        back()
        settingsPage("Корзина")
        waitText("Корзина пуста")
        back()
        settingsPage("О приложении")
        compose.onNodeWithText("Lora · SIL OFL 1.1").performClick()
        waitText("Закрыть")
        compose.onNodeWithText("Закрыть").performClick()
        back()
        settingsPage("Оформление")
        compose.onNodeWithContentDescription("Сменить тему").performClick()
        waitText("Ночные")
        compose.onNodeWithText("Закрыть").performClick()
        val book = compose.onNodeWithText("Книжный · Lora")
        val modern = compose.onNodeWithText("Современный · Системный")
        val script = compose.onNodeWithText("Рукописный · Caveat")
        book.assertIsSelected()
        screenshot("v154-appearance")
        modern.performClick().assertIsSelected()
        script.performClick().assertIsSelected()
        back()
        back()
        waitText("Тёплый день")
        screenshot("v151-script")
        menuItem("Настройки")
        settingsPage("Оформление")
        script.assertIsSelected()
        book.performClick().assertIsSelected()
        back()
        back()
        waitFeed()
        compose.onNode(hasText("Статистика") and hasClickAction()).performClick()
        compose.onNodeWithText("7 дней").performClick()
        waitText("1 запись")
        compose.onNodeWithText("365 дней").performClick()
        waitText("Улыбающийся")
        compose.onAllNodesWithText("50%").assertCountEquals(2)
        screenshot("v14-stats")
        compose.onNodeWithText("Спокойный").performClick()
        waitText("Тёплый день")
        compose.onNodeWithText("Вечерняя прогулка по первому снегу").assertDoesNotExist()
        compose.onNodeWithText("Тёплый день").performClick()
        waitText("Страница дневника")
        compose.onNodeWithContentDescription("Назад").performClick()
        waitText("Тёплый день")
        compose.onNodeWithContentDescription("Назад").performClick()
        waitText("Статистика")
        compose.onNodeWithContentDescription("Назад").performClick()
        waitFeed()
        if (InstrumentationRegistry.getArguments().getString("reminder") == "true") {
            menuItem("Настройки")
            settingsPage("Напоминания")
            waitText("Каждый день")
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val reminder = dev.mydiary.reminder.Reminder(context)
            val toggle = compose.onNode(isToggleable())
            toggle.performScrollTo().performClick()
            compose.waitUntil(5000) { reminder.enabled }
            screenshot("v14-reminder")
            val notifications = context.getSystemService(android.app.NotificationManager::class.java)
            val intent = android.content.Intent(dev.mydiary.reminder.Reminder.ACTION)
            dev.mydiary.reminder.ReminderReceiver().onReceive(context, intent)
            compose.waitUntil(5000) { notifications.activeNotifications.any { it.notification.channelId == "daily_reminder" } }
            toggle.performClick()
            compose.waitUntil(5000) { !reminder.enabled && notifications.activeNotifications.isEmpty() }
            back()
            back()
            waitFeed()
        }
        compose.onNodeWithContentDescription("Новая запись").performClick()
        waitText("Новая страница")
        compose.onNodeWithText("Вставить").performClick()
        compose.onNodeWithText("Задача").performScrollTo().performClick()
        compose.onAllNodes(hasSetTextAction())[2].performTextInput("Собрать рюкзак")
        compose.onNodeWithContentDescription("Отменить действие").performClick()
        compose.onNodeWithText("Собрать рюкзак").assertDoesNotExist()
        compose.onNodeWithContentDescription("Повторить действие").performClick()
        waitText("Собрать рюкзак")
        compose.onAllNodes(hasSetTextAction())[2].performImeAction()
        compose.onAllNodes(hasSetTextAction())[3].performTextInput("Взять термос")
        compose.onNodeWithContentDescription("Заголовок записи").performTextInput("Поход к озеру")
        compose.onNodeWithText("Что хочется запомнить сегодня?").performTextInput("Завтра выходим на рассвете.")
        compose.activityRule.scenario.onActivity { it.getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(it.window.decorView.windowToken, 0) }
        compose.waitUntil(10000) { compose.onAllNodesWithText("Вставить").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Оформление страницы").performScrollTo().performClick()
        waitText("В клетку")
        compose.onNodeWithText("В клетку").performClick()
        compose.onNodeWithText("180%").performScrollTo().performClick()
        screenshot("v153-paper")
        compose.onNodeWithText("Готово").performClick()
        compose.onNodeWithContentDescription("На весь экран").performClick()
        compose.onNodeWithText("Сохранить").assertDoesNotExist()
        screenshot("v153-focus")
        compose.onNodeWithContentDescription("Выйти из полноэкранного режима").performClick()
        waitText("Сохранено ✓")
        screenshot("v13-editor")
        compose.onNodeWithText("Сохранить").performClick()
        waitText("Страница дневника")
        waitText("Собрать рюкзак")
        compose.onNodeWithText("Собрать рюкзак").performClick()
        compose.waitUntil(10000) { compose.onAllNodes(isOn() and hasText("Собрать рюкзак")).fetchSemanticsNodes().isNotEmpty() }
        screenshot("v13-reader")
        compose.onNodeWithContentDescription("Редактировать").performClick()
        waitText("Редактирование")
        compose.onAllNodesWithContentDescription("Действия с блоком")[0].performClick()
        compose.onNodeWithText("Переместить ниже").performClick()
        compose.onAllNodes(hasSetTextAction())[2].assertTextContains("Взять термос")
        compose.onAllNodesWithContentDescription("Действия с блоком")[0].performClick()
        compose.onNodeWithText("Удалить блок").performClick()
        compose.onNodeWithText("Взять термос").assertDoesNotExist()
        compose.onNodeWithContentDescription("Отменить действие").performClick()
        waitText("Взять термос")
        if (InstrumentationRegistry.getArguments().getString("persistHeading") == "true") {
            compose.onNodeWithText("Сохранить").performClick()
            waitText("Страница дневника")
            compose.onNodeWithContentDescription("Назад").performClick()
            waitFeed()
            menuItem("Настройки")
            settingsPage("Оформление")
            compose.onNodeWithText("Рукописный · Caveat").performClick().assertIsSelected()
        }
    }
}
