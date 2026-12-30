package dev.mydiary

import android.graphics.Bitmap
import android.view.WindowManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import dev.mydiary.domain.model.Mood
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Fresh disposable test install only. */
@OptIn(ExperimentalTestApi::class)
class NotebookUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private fun waitText(text: String) {
        try { compose.waitUntil(30_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() } }
        catch (e: Exception) { throw AssertionError("Не найдено: $text\n" + compose.onRoot(useUnmergedTree = true).printToString(), e) }
    }
    private fun screenshot(name: String) {
        compose.activityRule.scenario.onActivity { it.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE); it.window.decorView.postInvalidateOnAnimation() }
        compose.waitForIdle(); android.os.SystemClock.sleep(300)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val folder = File(instrumentation.targetContext.filesDir, "notebook-screenshots").apply { mkdirs() }
        instrumentation.uiAutomation.takeScreenshot()?.let { bitmap ->
            File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
    @Test fun eightMoodsTagsAndSearchOnNotebookPages() {
        // This test uses synthetic data; remove the flag before sheets inherit it, for screenshots only.
        compose.activityRule.scenario.onActivity { it.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        waitText("Создать дневник")
        compose.onNodeWithText("PIN", substring = false).performTextInput("123456")
        compose.onNodeWithText("Повторите PIN").performTextInput("123456")
        compose.onNodeWithText("Создать дневник").performScrollTo().performClick()
        waitText("Мои страницы")
        compose.onNodeWithContentDescription("Новая запись").performClick()
        waitText("Пусть мысли станут словами")
        compose.onNodeWithContentDescription("Форматирование").assertDoesNotExist()
        compose.onNodeWithContentDescription("Настроение: Спокойный").performClick()
        waitText("Как вы себя чувствуете?")
        Mood.entries.forEach { compose.onNodeWithContentDescription("Выбрать настроение: ${it.label}").assertExists() }
        screenshot("01-moods")
        compose.onNodeWithContentDescription("Выбрать настроение: Крутой").performClick()
        compose.onNodeWithText("Заголовок").performTextInput("Мой прекрасный день")
        val body = compose.onNodeWithText("Что хочется запомнить сегодня?")
        body.performScrollTo().performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("Форматирование").fetchSemanticsNodes().isNotEmpty() }
        body.performTextInput("Солнце заглянуло в окно")
        val entered = compose.onNodeWithText("Солнце заглянуло в окно")
        entered.performTextInputSelection(androidx.compose.ui.text.TextRange(0, 6))
        compose.onNodeWithContentDescription("Курсив").performClick()
        screenshot("selection-format")
        entered.performTextInputSelection(androidx.compose.ui.text.TextRange(6))
        compose.onNodeWithContentDescription("Курсив").assertDoesNotExist()
        compose.onNodeWithContentDescription("Форматирование").performClick()
        waitText("Шрифт")
        compose.waitUntil(5000) {
            !androidx.core.view.ViewCompat.getRootWindowInsets(compose.activity.window.decorView)!!
                .isVisible(androidx.core.view.WindowInsetsCompat.Type.ime())
        }
        compose.onNodeWithContentDescription("Полужирный").performClick()
        compose.onNodeWithContentDescription("По центру").performClick()
        compose.onNodeWithContentDescription("Заголовок H2").performClick()
        compose.onNodeWithContentDescription("Книжный").performClick()
        screenshot("page-format")
        compose.onNodeWithContentDescription("Вернуться к клавиатуре").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithContentDescription("Списки").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Списки").performClick()
        compose.onNodeWithText("•  Точки").performClick()
        listOf("Работа", "Семья").forEach { tag ->
            compose.onNodeWithContentDescription("Добавить тег").performClick()
            compose.onNodeWithText("Тег").performTextInput(tag)
            compose.onNodeWithContentDescription("Готово").performClick()
        }
        compose.onNodeWithContentDescription("Форматирование").performClick()
        compose.onNodeWithContentDescription("Вернуться к клавиатуре").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithContentDescription("Списки").fetchSemanticsNodes().isNotEmpty() }
        Espresso.closeSoftKeyboard()
        compose.onNodeWithContentDescription("Форматирование").assertDoesNotExist()
        compose.waitForIdle()
        screenshot("02-editor")
        compose.onNodeWithText("Сохранить").performClick()
        waitText("Страница дневника")
        compose.onNodeWithContentDescription("Настроение: Крутой").assertExists()
        compose.onNodeWithText("#работа").assertExists()
        compose.onNodeWithText("#семья").assertExists()
        screenshot("03-reader")
        compose.onNodeWithContentDescription("Назад").performClick()
        waitText("Мои страницы")
        compose.onNodeWithContentDescription("Новая запись").performClick()
        waitText("Пусть мысли станут словами")
        compose.onNodeWithText("Заголовок").performTextInput("Другая история")
        compose.onNodeWithText("Сохранить").performClick()
        waitText("Страница дневника")
        compose.onNodeWithContentDescription("Назад").performClick()
        waitText("Мои страницы")
        waitText("Другая история")
        screenshot("04-list")
        compose.onNodeWithContentDescription("Тема дневника").performClick()
        screenshot("07-theme-picker")
        compose.onNodeWithText("Хвойный лес").performScrollTo().performClick()
        compose.activityRule.scenario.recreate()
        waitText("Мои страницы")
        compose.onNodeWithContentDescription("Тема дневника").performClick()
        compose.onNodeWithText("Хвойный лес").assertIsSelected()
        compose.onNodeWithText("Ночные").performClick()
        val nightScenes = listOf("Лес светлячков", "Лунные вершины", "Лодка на реке")
        nightScenes.forEachIndexed { index, scene ->
            compose.onNodeWithText(scene).performScrollTo().performClick()
            waitText("Мои страницы")
            screenshot("night-$index-feed")
            compose.onNodeWithText("Мой прекрасный день").performClick()
            waitText("Страница дневника")
            screenshot("night-$index-page")
            compose.onNodeWithContentDescription("Редактировать").performClick()
            waitText("Редактирование")
            screenshot("night-$index-editor")
            compose.onNodeWithContentDescription("Назад").performClick()
            waitText("Страница дневника")
            compose.onNodeWithContentDescription("Назад").performClick()
            waitText("Мои страницы")
            compose.onNodeWithContentDescription("Тема дневника").performClick()
            compose.onNodeWithText(scene).assertIsSelected()
        }
        compose.onNodeWithText("Дневные").performClick()
        compose.onNodeWithText("Альпийское озеро").performScrollTo().performClick()
        compose.onNodeWithText("Мой прекрасный день").performClick()
        waitText("Страница дневника")
        compose.onNodeWithText("#работа").performClick()
        waitText("Мои страницы")
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Другая история").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Мой прекрасный день").assertExists()
        screenshot("05-tag-filter")
        compose.onNodeWithText("Все теги").performClick()
        waitText("Другая история")
        compose.onNodeWithContentDescription("Поиск и фильтры").performClick()
        compose.onNodeWithText("Поиск", substring = false).performTextInput("#сем")
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Другая история").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Мой прекрасный день").assertExists()
        Espresso.closeSoftKeyboard()
        screenshot("06-tag-search")
    }
}
