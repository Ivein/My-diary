package dev.mydiary.presentation.ui.components

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import dev.mydiary.tr

@Composable
internal fun BackupPasswordField(value: String, change: (String) -> Unit, caption: String? = null) {
    OutlinedTextField(value, { if (it.length <= 256) change(it) },
        label = { Text(caption ?: tr("Пароль копии", "Backup password")) },
        singleLine = true, visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false))
    if (caption == null) Text(tr("Для .mydiary нужен пароль. Для .db оставьте поле пустым.",
        "Enter the password for .mydiary. Leave blank for .db."), style = MaterialTheme.typography.bodySmall)
}
