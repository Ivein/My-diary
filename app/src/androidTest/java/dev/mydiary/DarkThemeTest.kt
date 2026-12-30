package dev.mydiary

import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.view.WindowManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File

class DarkThemeTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private fun shell(command: String) {
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes() }
    }
    private fun waitText(text: String) {
        try { compose.waitUntil(30_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() } }
        catch (e: Exception) { throw AssertionError("Не найдено: $text\n" + compose.onRoot(useUnmergedTree = true).printToString(), e) }
    }
    @Test fun manualSceneOverridesPhoneTheme() {
        val context = instrumentation.targetContext
        val prefs = context.getSharedPreferences("appearance", android.content.Context.MODE_PRIVATE)
        val originalScene = prefs.getString("scene", null)
        val mask = Configuration.UI_MODE_NIGHT_MASK
        val originalNight = context.resources.configuration.uiMode and mask
        fun checkScene(scene: String?, phoneDark: Boolean, expectLight: Boolean) {
            prefs.edit().putString("scene", scene).commit()
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.waitUntil(30_000) { compose.onAllNodesWithText("PIN").fetchSemanticsNodes().isNotEmpty() }
                compose.waitForIdle()
                scenario.onActivity { activity ->
                    val mode = activity.resources.configuration.uiMode and mask
                    assertEquals(phoneDark, mode == Configuration.UI_MODE_NIGHT_YES)
                    // DiaryApp derives system-bar contrast directly from the active Material surface.
                    val bars = androidx.core.view.WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                    assertEquals("scene=$scene, phoneDark=$phoneDark", expectLight, bars.isAppearanceLightStatusBars)
                    assertEquals(expectLight, bars.isAppearanceLightNavigationBars)
                }
            }
        }
        try {
            shell("cmd uimode night yes")
            checkScene(null, phoneDark = true, expectLight = false)
            checkScene("SPRING", phoneDark = true, expectLight = true)
            checkScene("ALPINE", phoneDark = true, expectLight = true)
            shell("cmd uimode night no")
            checkScene("NIGHT_SAKURA", phoneDark = false, expectLight = false)
        } finally {
            prefs.edit().putString("scene", originalScene).commit()
            shell(if (originalNight == Configuration.UI_MODE_NIGHT_YES) "cmd uimode night yes" else "cmd uimode night no")
        }
    }

    @Test fun followsSystemDarkTheme() {
        // Change the system before launching, avoiding a hot Activity recreation inside Espresso.
        shell("cmd uimode night yes")
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.waitUntil(20_000) { compose.onAllNodesWithText("PIN", substring = false).fetchSemanticsNodes().isNotEmpty() }
                val creating = compose.onAllNodesWithText("Создать дневник").fetchSemanticsNodes().isNotEmpty()
                compose.onNodeWithText("PIN", substring = false).performTextInput("123456")
                if (creating) compose.onNodeWithText("Повторите PIN").performTextInput("123456")
                compose.onNodeWithText(if (creating) "Создать дневник" else "Открыть дневник").performScrollTo().performClick()
                waitText("Мои страницы")
                compose.onNodeWithContentDescription("Новая запись").performClick()
                waitText("Новая страница")
                compose.onNodeWithText("Заголовок").performTextInput("Вечерние страницы")
                compose.onNodeWithText("Что хочется запомнить сегодня?").performTextInput("Сегодня получилось замедлиться и услышать свои мысли.")
                compose.onNodeWithText("Сохранить").performClick()
                waitText("Страница дневника")
                compose.onNodeWithContentDescription("Назад").performClick()
                waitText("Вечерние страницы")
                scenario.onActivity {
                    assertEquals(Configuration.UI_MODE_NIGHT_YES, it.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK)
                    it.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    it.window.decorView.postInvalidateOnAnimation()
                }
                compose.waitForIdle()
                instrumentation.waitForIdleSync()
                android.os.SystemClock.sleep(300) // Wait for the compositor to apply the test-only secure-flag change.
                val folder = File(instrumentation.targetContext.filesDir, "test-screenshots").apply { mkdirs() }
                instrumentation.uiAutomation.takeScreenshot()?.let { bitmap ->
                    File(folder, "04-list-dark.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
                compose.onNodeWithText("Вечерние страницы").performClick()
                waitText("Страница дневника")
                compose.onNodeWithContentDescription("Действия с записью").performClick()
                compose.onNodeWithText("В корзину").performClick()
                compose.onNodeWithText("Удалить", substring = false).performClick()
                waitText("Мои страницы")
            }
        } finally { shell("cmd uimode night no") }
    }
}
