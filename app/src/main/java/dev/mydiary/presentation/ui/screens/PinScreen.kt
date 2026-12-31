package dev.mydiary.presentation.ui.screens

import dev.mydiary.tr

import dev.mydiary.BuildConfig

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.mydiary.presentation.ui.components.ErrorText
import dev.mydiary.presentation.ui.components.SceneLandscape

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PinScreen(pendingImport: Boolean, pattern: Boolean, delaySeconds: Int, attempts: Int, patternLogin: (String) -> Unit,
    setup: Boolean, biometric: Boolean, busy: Boolean, error: String?, unlock: (String, String?) -> Unit, bio: () -> Unit, restore: () -> Unit, localRestore: () -> Unit, transferPhone: () -> Unit, dav: () -> Unit) {
    // Never persist either PIN in saved instance state.
    var showPattern by remember(pattern, setup) { mutableStateOf(setup && pattern) }
    var tooShort by remember { mutableStateOf(false) }
    var pin by remember(setup) { mutableStateOf("") }
    var confirmation by remember(setup) { mutableStateOf("") }
    var restoring by remember { mutableStateOf(false) }
    var attempted by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val ready = pin.length in 4..6 && (setup || pin == confirmation)
    val mismatch = !setup && !ready && pin.length >= 4 &&
        (confirmation.length >= pin.length || attempted && confirmation.isNotEmpty())
    fun submit() {
        if (busy || delaySeconds > 0) return
        attempted = true
        if (!ready) return
        focus.clearFocus()
        unlock(pin, if (setup) null else confirmation)
        pin = ""
        confirmation = ""
        attempted = false
    }
    Column(Modifier.fillMaxSize().journalBackground().safeDrawingPadding().imePadding()
        .verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        SceneLandscape(Modifier.widthIn(max = 460.dp).fillMaxWidth().aspectRatio(5.37f)
            .clip(MaterialTheme.shapes.extraLarge), contentScale = ContentScale.Crop, banner = true)
        Spacer(Modifier.height(14.dp))
        Surface(Modifier.widthIn(max = 460.dp).fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) login@{
                Text("My diary", Modifier.semantics { heading() }, textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.headlineLarge)
                if (pendingImport) Text(tr("Разблокируйте дневник, чтобы продолжить импорт.", "Unlock your diary to continue importing."), textAlign = TextAlign.Center)
                if (!setup) OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = !busy, onClick = { focus.clearFocus(); restoring = true }) {
                    Icon(Icons.Rounded.Restore, null)
                    Spacer(Modifier.width(8.dp))
                    Text(tr("Восстановить из копии", "Restore from backup"), textAlign = TextAlign.Center)
                }
                if (delaySeconds > 0) {
                    Icon(Icons.Rounded.LockClock, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(tr("Вход временно заблокирован", "Temporarily locked"), style = MaterialTheme.typography.titleMedium)
                    Text("%02d:%02d".format(delaySeconds / 60, delaySeconds % 60),
                        style = MaterialTheme.typography.displaySmall)
                    Text(tr("Слишком много попыток. Дождитесь окончания таймера.", "Too many attempts. Wait for the timer to finish."), textAlign = TextAlign.Center)
                    return@login
                }
                if (setup && attempts > 0) Text(tr("Попыток до блокировки: ${(5 - attempts).coerceAtLeast(1)}", "Attempts before lockout: ${(5 - attempts).coerceAtLeast(1)}"),
                    style = MaterialTheme.typography.labelLarge)
                if (showPattern) {
                    Text(tr("Нарисуйте графический ключ", "Draw your pattern"))
                    PatternPad(!busy) { path ->
                        tooShort = path.length < 4
                        if (!tooShort) patternLogin(path)
                    }
                    if (busy) LinearProgressIndicator()
                    else if (tooShort) ErrorText(tr("Соедините не менее четырёх точек", "Connect at least four dots"))
                    else if (error != null) ErrorText(error)
                } else {
                Text(if (setup) tr("Введите PIN, чтобы открыть дневник", "Enter your PIN to open the diary") else tr("Придумайте PIN из 4–6 цифр", "Choose a 4–6 digit PIN"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium)
                val options = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, autoCorrectEnabled = false,
                    imeAction = ImeAction.Done)
                OutlinedTextField(value = pin, enabled = !busy, onValueChange = { value ->
                    if (value.length <= 6 && value.all { it in '0'..'9' }) { pin = value; attempted = false }
                }, label = { Text("PIN") }, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
                    visualTransformation = PasswordVisualTransformation(), singleLine = true,
                    isError = attempted && pin.length < 4,
                    keyboardOptions = if (setup) options else options.copy(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = {
                        if (pin.length >= 4) focus.moveFocus(FocusDirection.Next) else attempted = true
                    }, onDone = { submit() }))
                if (!setup) {
                    OutlinedTextField(value = confirmation, enabled = !busy, onValueChange = { value ->
                        if (value.length <= 6 && value.all { it in '0'..'9' }) { confirmation = value; attempted = false }
                    }, label = { Text(tr("Повторите PIN", "Repeat PIN")) }, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
                        visualTransformation = PasswordVisualTransformation(), singleLine = true,
                        isError = mismatch || attempted && confirmation.isEmpty(),
                        keyboardOptions = options, keyboardActions = KeyboardActions(onDone = { submit() }))
                }
                val hint = when {
                    attempted && pin.length < 4 -> tr("Введите от 4 до 6 цифр", "Enter 4 to 6 digits")
                    mismatch -> tr("Коды не совпадают. Проверьте оба поля.", "PINs differ. Check both fields.")
                    attempted && !setup && confirmation.isEmpty() -> tr("Повторите PIN во втором поле", "Repeat your PIN below")
                    else -> error
                }
                if (hint != null) ErrorText(hint)
                else if (!setup) Text(androidx.compose.ui.res.stringResource(dev.mydiary.R.string.pin_reminder),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                Button(enabled = !busy && ready, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    onClick = ::submit) {
                    if (busy) CircularProgressIndicator(Modifier.size(22.dp).semantics { contentDescription = tr("Открываем дневник", "Opening diary") },
                        color = MaterialTheme.colorScheme.onSurface, strokeWidth = 2.dp)
                    else Text(if (setup) tr("Открыть дневник", "Open diary") else tr("Создать дневник", "Create diary"), textAlign = TextAlign.Center)
                }
                }
                if (setup && pattern) TextButton(enabled = !busy, onClick = {
                    focus.clearFocus()
                    pin = ""
                    tooShort = false
                    showPattern = !showPattern
                }) { Text(if (showPattern) tr("Войти по PIN", "Use PIN") else tr("Войти по графическому ключу", "Use pattern")) }
                if (setup && biometric) TextButton(enabled = !busy, onClick = bio) {
                    Icon(Icons.Rounded.Fingerprint, null)
                    Spacer(Modifier.width(8.dp))
                    Text(tr("Войти по биометрии", "Use biometrics"))
                }
            }
        }
    }
    if (restoring && !setup) ModalBottomSheet(onDismissRequest = { restoring = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 20.dp)) {
            Text(tr("Где хранится копия?", "Where is your backup?"), Modifier.padding(12.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            buildList {
                add(Triple(tr("Файл или облачная папка", "File or cloud folder"), Icons.Rounded.FolderOpen, localRestore))
                add(Triple(tr("Перенос с другого телефона", "Move from another phone"), Icons.Rounded.PhoneAndroid, transferPhone))
                add(Triple("WebDAV", Icons.Rounded.Cloud, dav))
                if (BuildConfig.HAS_DRIVE) add(Triple(tr("Google Drive · закрытая папка", "Google Drive · private folder"), Icons.Rounded.CloudDownload, restore))
            }.forEach { (label, icon, action) ->
                TextButton({ restoring = false; action() }, Modifier.fillMaxWidth(), enabled = !busy) {
                    Icon(icon, null)
                    Text(label, Modifier.weight(1f).padding(12.dp))
                    Icon(Icons.Rounded.ChevronRight, null)
                }
            }
        }
    }
}
