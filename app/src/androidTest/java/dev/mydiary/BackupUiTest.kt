package dev.mydiary

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import dev.mydiary.domain.model.DiarySummary
import dev.mydiary.domain.model.RestorePreview
import dev.mydiary.presentation.ui.components.PhoneTransfer
import dev.mydiary.presentation.ui.components.RestoreReview
import org.junit.Rule
import org.junit.Test

class BackupUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun compareBeforeSaving() {
        val current = DiarySummary(12, 1, 2, 7, 100L, 200L)
        val copy = RestorePreview(9, 0, 1, 100L, 150L, true, 2, current)
        var result = ""
        compose.setContent {
            RestoreReview(copy, { result = "decision" }) { result = "save" }
        }
        compose.onNodeWithText("Сейчас").assertExists()
        compose.onNodeWithText("В копии").assertExists()
        compose.onNodeWithText("Сейчас записей больше на 3.").assertExists()
        compose.onNodeWithText("Сначала сохранить текущий дневник").performScrollTo().performClick()
        compose.runOnIdle { check(result == "save") }
    }

    @Test fun transferDirections() {
        var result = ""
        compose.setContent {
            PhoneTransfer(true, true, {}, { result = "send" }, { result = "receive" })
        }
        compose.onNodeWithText("Сохранить копию").performClick()
        compose.runOnIdle { check(result == "send") }
        compose.onNodeWithText("Это новый телефон").performScrollTo().performClick()
        compose.onNodeWithText("Восстановление заменит все текущие дневники.").assertExists()
        compose.onNodeWithText("Выбрать копию").performClick()
        compose.runOnIdle { check(result == "receive") }
    }
}
