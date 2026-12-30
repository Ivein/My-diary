package dev.mydiary

import android.graphics.Bitmap
import android.view.WindowManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import dev.mydiary.data.repository.DiaryRepositoryImpl
import dev.mydiary.domain.model.Entry
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.*

class MemoriesUiTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private fun waitText(label: String) {
        ui.waitUntil(30_000) { ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
    }
    private fun screenshot(name: String) {
        ui.waitForIdle()
        val test = InstrumentationRegistry.getInstrumentation()
        val picture = test.uiAutomation.takeScreenshot()
        File(test.targetContext.filesDir, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun opensOnlySavedEntriesFromThisDayInEarlierYears() {
        ui.activityRule.scenario.onActivity { it.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        waitText("Создать дневник")
        ui.onNodeWithText("PIN").performTextInput("123456")
        ui.onNodeWithText("Повторите PIN").performTextInput("123456")
        ui.onNodeWithText("Создать дневник").performScrollTo().performClick()
        waitText("Мои страницы")
        ui.onNodeWithText("В этот день").assertDoesNotExist()
        val repo = DiaryRepositoryImpl(ui.activity.session)
        val today = LocalDate.now()
        val years = generateSequence(today.year - 3) { it - 1 }.filter { MonthDay.from(today).isValidYear(it) }.take(2).toList()
        val last = today.withYear(years.first())
        fun date(day: LocalDate) = day.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        runBlocking {
            repo.save(Entry("trip", "Поезд отправляется", "На перроне пахло кофе. За окном медленно поплыли огни города.", date(last)))
            repo.save(Entry("morning", "Утро у моря", "Я проснулся до будильника и успел увидеть рассвет.", date(today.withYear(years.last()))))
            repo.save(Entry("off", "Соседняя дата", "", date(last.minusDays(1))))
            repo.save(Entry("now", "Сегодняшняя запись", "", date(today)))
            repo.save(Entry("draft", "Черновая запись", "", date(last), draft = true))
        }
        waitText("2 записи за этот день в прошлые годы")
        ui.onNodeWithContentDescription("Тема дневника").performClick()
        ui.onNodeWithText("Ночные").performClick()
        ui.onNodeWithText("Лунные вершины").performScrollTo().performClick()
        screenshot("memories-home")
        ui.onNodeWithContentDescription("Свернуть воспоминания").performClick()
        ui.onNodeWithText("В этот день · 2 записи").performClick()
        waitText("Поезд отправляется")
        ui.onNodeWithText("Утро у моря").assertIsDisplayed()
        listOf("Сегодняшняя запись", "Черновая запись", "Соседняя дата").forEach { ui.onNodeWithText(it).assertDoesNotExist() }
        screenshot("memories-list")
        ui.onNodeWithText("Поезд отправляется").performClick()
        waitText("Страница дневника")
        ui.onNodeWithContentDescription("Назад").performClick()
        waitText("В этот день")
        ui.onNodeWithContentDescription("Назад").performClick()
        waitText("Мои страницы")
    }
}
