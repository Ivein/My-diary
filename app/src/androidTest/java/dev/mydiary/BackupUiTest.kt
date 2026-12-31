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
        compose.onNodeWithText(tr("Сейчас", "Now")).assertExists()
        compose.onNodeWithText(tr("В копии", "Backup")).assertExists()
        compose.onNodeWithText(tr("Сейчас записей больше на 3.", "You currently have 3 more entries.")).assertExists()
        compose.onNodeWithText(tr("Сначала сохранить текущий дневник", "Save current diary first")).performScrollTo().performClick()
        compose.runOnIdle { check(result == "save") }
    }

    @Test fun transferDirections() {
        var result = ""
        compose.setContent {
            PhoneTransfer(true, true, {}, { result = "send" }, { result = "receive" })
        }
        compose.onNodeWithText(tr("Сохранить копию", "Save backup")).performClick()
        compose.runOnIdle { check(result == "send") }
        compose.onNodeWithText(tr("Это новый телефон", "This is the new phone")).performScrollTo().performClick()
        compose.onNodeWithText(tr("Восстановление заменит все текущие дневники.", "Restoring replaces all current diaries.")).assertExists()
        compose.onNodeWithText(tr("Выбрать копию", "Choose backup")).performClick()
        compose.runOnIdle { check(result == "receive") }
    }
}
