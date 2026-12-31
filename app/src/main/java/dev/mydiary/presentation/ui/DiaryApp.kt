package dev.mydiary.presentation.ui

import dev.mydiary.tr

import android.net.Uri
import dev.mydiary.presentation.ui.components.LocalThumbnails
import dev.mydiary.presentation.ui.components.Thumbnails
import dev.mydiary.data.remote.Destination
import dev.mydiary.presentation.ui.components.CopiesDialog
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.graphics.luminance
import androidx.core.view.WindowCompat
import dev.mydiary.presentation.ui.theme.LocalPaper
import dev.mydiary.presentation.ui.theme.Paper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import dev.mydiary.data.export.ExportFormat
import dev.mydiary.data.export.BackupHeader
import dev.mydiary.presentation.ui.components.RestoreReview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import dev.mydiary.presentation.ui.components.NavigationMotion
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import dev.mydiary.presentation.ui.components.LocalWeekend
import dev.mydiary.presentation.ui.components.rememberWeekend
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import dev.mydiary.presentation.ui.components.RestoreDialog
import dev.mydiary.presentation.ui.screens.*
import dev.mydiary.presentation.viewmodel.*
import java.util.UUID

@Composable fun DiaryApp(vm: AppViewModel, chooseFile: () -> Unit, driveAction: (String) -> Unit, biometric: (Boolean) -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val unlocked by vm.unlocked.collectAsStateWithLifecycle()
    val entriesModel: EntriesViewModel = hiltViewModel()
    val nav = key(state.restoreId) { rememberNavController() }
    val current by nav.currentBackStackEntryAsState()
    val route = current?.destination?.route.orEmpty()
    val page = unlocked && (route.startsWith("view/") || route.startsWith("edit/"))
    val light = when (if (page) LocalPaper.current.paper else Paper.PLAIN) {
        Paper.DARK -> false
        Paper.BOOK -> true
        else -> MaterialTheme.colorScheme.surface.luminance() > .5f
    }
    val window = LocalActivity.current?.window
    SideEffect {
        if (window != null) WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }
    var remote by remember { mutableStateOf<Destination?>(null) }
    var folderTarget by rememberSaveable { mutableStateOf(Destination.LOCAL) }
    var pickedFolder by rememberSaveable { mutableStateOf<String?>(null) }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { pickedFolder = it?.toString() }
    LaunchedEffect(pickedFolder, unlocked, state.busy) {
        val uri = pickedFolder
        if (uri != null && unlocked && !state.busy) {
            pickedFolder = null
            vm.chooseFolder(Uri.parse(uri), folderTarget)
        }
    }
    var showRestore by rememberSaveable { mutableStateOf(false) }
    var format by rememberSaveable { mutableStateOf(ExportFormat.BACKUP) }
    var destination by rememberSaveable { mutableStateOf<String?>(null) }
    var source by rememberSaveable { mutableStateOf<String?>(null) }
    var transferGuide by rememberSaveable { mutableStateOf(false) }
    var transferSave by rememberSaveable { mutableStateOf(false) }
    var outgoing by rememberSaveable { mutableStateOf(false) }
    var verifiedCount by remember { mutableStateOf<Int?>(null) }
    var backupSecret by remember(source, unlocked) { mutableStateOf("") }
    var backupPin by remember { mutableStateOf("") }
    // The picker can stop the activity and remove NavHost while the diary is locked.
    var photoOwner by rememberSaveable { mutableStateOf<String?>(null) }
    var photoOffset by rememberSaveable { mutableStateOf<Int?>(null) }
    var photoAfter by rememberSaveable { mutableStateOf<String?>(null) }
    var photoUri by rememberSaveable { mutableStateOf<String?>(null) }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) {
        photoUri = it?.toString()
        if (it == null) photoOwner = null
    }
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val createDocument = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) {
        destination = it?.toString()
        if (it == null) transferSave = false
    }
    // Separate contracts keep the correct MIME type even when launched before recomposition.
    val createPdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { destination = it?.toString() }
    val createMarkdown = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { destination = it?.toString() }
    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        vm.message(null)
        outgoing = false
        verifiedCount = null
        source = it?.toString()
    }
    fun saveBackup(prefix: String, transfer: Boolean = false) {
        transferSave = transfer
        format = ExportFormat.BACKUP
        val extension = if (state.protectedBackups) "mydiary" else "db"
        createDocument.launch("$prefix-${java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))}.$extension")
    }
    val localRestore = { openDocument.launch(arrayOf("*/*")) }
    LaunchedEffect(destination, unlocked, state.busy) {
        val uri = destination
        if (uri != null && unlocked && !state.busy) {
            destination = null
            val moving = transferSave && format == ExportFormat.BACKUP
            transferSave = false
            vm.exportFile(Uri.parse(uri), format) {
                if (moving) {
                    verifiedCount = null
                    outgoing = true
                    source = uri
                }
            }
        }
    }
    val snackbar = remember { SnackbarHostState() }
    var handledRestore by rememberSaveable { mutableStateOf(0L) }
    LaunchedEffect(state.restoreId) {
        if (state.restoreId != handledRestore) {
            handledRestore = state.restoreId
            showRestore = false
            source = null
            remote = null
            backupPin = ""
            backupSecret = ""
            entriesModel.resetFilters()
        }
    }
    LaunchedEffect(state.message) {
        state.message?.let { message ->
            if (unlocked && !showRestore && remote == null && source == null) snackbar.showSnackbar(message)
        }
    }
    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            if (!unlocked) {
                // Subscribe while unlocking so Room can read in parallel with navigation.
                // The repository emits no data until the session publishes an authenticated DB.
                if (state.busy) LaunchedEffect(entriesModel) {
                    entriesModel.feed.collect { }
                }
                PinScreen(transferPhone = { transferGuide = true }, pendingImport = state.transfer != null, pattern = state.pattern, delaySeconds = state.delaySeconds, attempts = state.attempts,
                    patternLogin = vm::patternLogin, dav = { vm.message(null); remote = Destination.DAV }, setup = vm.setup, biometric = state.biometric, busy = state.busy, error = state.message ?: if (source != null && vm.setup)
                        tr("Сначала откройте текущий дневник, чтобы продолжить восстановление.",
                            "Unlock your current diary to continue restoring.") else null,
                    unlock = vm::unlock, bio = { biometric(false) }, localRestore = localRestore, restore = { showRestore = true; driveAction("restore") })
            } else {
                CompositionLocalProvider(LocalWeekend provides rememberWeekend(), LocalThumbnails provides remember { Thumbnails() }) {
                    LaunchedEffect(state.transfer != null, unlocked, route) {
                        if (state.transfer != null && route.isNotEmpty() && route != "import") {
                            nav.navigate("import") { launchSingleTop = true }
                        }
                    }
                    NavHost(navController = nav, startDestination = "list",
                        enterTransition = { NavigationMotion.enter(targetState.destination.route) },
                        exitTransition = { NavigationMotion.exit(targetState.destination.route) },
                        popEnterTransition = { NavigationMotion.reveal(initialState.destination.route) },
                        popExitTransition = { NavigationMotion.dismiss(initialState.destination.route) }) {
                        composable("books") {
                            BooksScreen(entriesModel) { nav.popBackStack() }
                        }
                        composable("capsules") {
                            CapsulesScreen(entriesModel, { nav.popBackStack() }) { nav.navigate("view/$it") }
                        }
                        composable("year") {
                            YearScreen(entriesModel, { nav.popBackStack() }) { nav.navigate("view/$it") }
                        }
                        composable("library") {
                            MediaLibrary(entriesModel, { nav.popBackStack() }) { entry ->
                                nav.navigate(if (entry.draft) "edit/${entry.id}" else "view/${entry.id}")
                            }
                        }
                        composable("list") {
                            ListScreen(entriesModel, section = { if (it == "import") vm.resetImport(); nav.navigate(it) }, library = { nav.navigate("library") }, create = { time -> nav.navigate("edit/${UUID.randomUUID()}?time=$time") },
                                open = { entry -> nav.navigate(if (entry.draft) "edit/${entry.id}" else "view/${entry.id}") },
                                edit = { entry -> nav.navigate("edit/${entry.id}") }, settings = { nav.navigate("settings") },
                                onThisDay = { nav.navigate("memories") })
                        }
                        composable("memories") {
                            MemoriesScreen(entriesModel, back = { nav.popBackStack() },
                                open = { nav.navigate("view/${it.id}") })
                        }
                        composable("edit/{id}?time={time}", arguments = listOf(
                            navArgument("id") { type = NavType.StringType },
                            navArgument("time") { type = NavType.LongType; defaultValue = 0L }
                        )) {
                            val model: EditorViewModel = hiltViewModel()
                            val page by model.entry.collectAsStateWithLifecycle()
                            LaunchedEffect(page?.id, photoUri) {
                                val uri = photoUri
                                if (uri != null && page != null && page?.id == photoOwner) {
                                    model.attach(context, Uri.parse(uri), photoAfter, photoOffset) { photoUri = null; photoOwner = null }
                                }
                            }
                            EditorScreen(model, choosePhoto = { after, offset ->
                                photoOffset = offset
                                photoOwner = page?.id
                                photoAfter = after
                                pickPhoto.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }, back = { nav.popBackStack() }, saved = { id ->
                                // A returning reader reloads on start; a new page opens its reader.
                                val previous = nav.previousBackStackEntry?.destination?.route
                                if (previous == "view/{id}") nav.popBackStack()
                                else nav.navigate("view/$id") {
                                    popUpTo("edit/{id}?time={time}") { inclusive = true }
                                }
                            })
                        }
                        composable("view/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) {
                            val model: EntryViewModel = hiltViewModel()
                            // Feed rows already carry the full text. Never put diary data in navigation arguments.
                            val initial = remember(model) {
                                val id = it.arguments?.getString("id")
                                entriesModel.feed.value.firstOrNull { row -> row.id == id }
                                    ?: entriesModel.entries.value.firstOrNull { row -> row.id == id }
                                    ?: entriesModel.allEntries.value.firstOrNull { row -> row.id == id }
                            }
                            EntryScreen(model, initial, openRelated = { nav.navigate("view/$it") }, back = { nav.popBackStack() }, edit = { nav.navigate("edit/$it") },
                                onTagClick = { tag -> entriesModel.searchTag(tag); nav.popBackStack("list", false) })
                        }
                        composable("settings") {
                            val timing by vm.pinTiming.collectAsStateWithLifecycle()
                            SettingsScreen(state, vm, { folderTarget = it; folder.launch(null) }, { vm.message(null); remote = it }, timing, entries = entriesModel, back = { nav.popBackStack() }, biometric = { if (it) biometric(true) else vm.disableBiometric() },
                                automatic = { if (it) driveAction("automatic") else vm.automatic(false) }, signIn = { driveAction("connect") }, backup = { driveAction("backup") },
                                restore = { showRestore = true; driveAction("restore") }, import = { vm.resetImport(); nav.navigate("import") },
                                transferPhone = { transferGuide = true }, localRestore = localRestore, export = { selected ->
                                    format = selected
                                    val picker = when (selected) {
                                        ExportFormat.BACKUP -> createDocument
                                        ExportFormat.PDF -> createPdf
                                        ExportFormat.MARKDOWN -> createMarkdown
                                    }
                                    picker.launch("MyDiary-${java.time.LocalDate.now()}.${if (selected == ExportFormat.BACKUP && state.protectedBackups) "mydiary" else selected.extension}")
                                },
                                logout = { entriesModel.resetFilters(); nav.popBackStack("list", false); vm.lock() })
                        }
                        composable("import") { ImportScreen(state, back = { vm.resetImport(); nav.popBackStack() }, choose = chooseFile, import = vm::importEntries, changeMood = vm::setImportMood, changeTime = vm::setImportTime) }
                    }
                }
                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp))
            }
            LaunchedEffect(unlocked) { if (!unlocked) backupPin = "" }
            if (!vm.setup || unlocked) remote?.let { d -> CopiesDialog(vm, state, d) { remote = null; vm.message(null) } }
            if (transferGuide && (unlocked || !vm.setup)) {
                dev.mydiary.presentation.ui.components.PhoneTransfer(unlocked, !state.lostKey,
                    dismiss = { transferGuide = false },
                    send = { transferGuide = false; saveBackup("MyDiary-transfer", true) },
                    receive = { transferGuide = false; localRestore() })
            }
            val selectedSource = source
            if (selectedSource != null && (!vm.setup || unlocked)) {
                val info by produceState<Result<BackupHeader>?>(null, selectedSource) {
                    value = withContext(Dispatchers.IO) {
                        runCatching { BackupHeader.read(context.contentResolver, Uri.parse(selectedSource)) }
                    }
                }
                val header = info?.getOrNull()
                val ready = !state.busy && header != null && backupPin.length in 4..6 &&
                    (!header.enhanced || backupSecret.isNotEmpty())
                AlertDialog(onDismissRequest = { if (!state.busy) { source = null; backupPin = "" } },
                    title = { Text(when {
                        outgoing && verifiedCount != null -> tr("3 из 3 · Передача", "3 of 3 · Transfer")
                        outgoing -> tr("2 из 3 · Проверка файла", "2 of 3 · Verify file")
                        else -> tr("Проверка и восстановление", "Verify and restore")
                    }) }, text = {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            if (header == null) {
                                if (info == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                                else Text((info?.exceptionOrNull() as? IllegalArgumentException)?.message
                                    ?: tr("Не удалось прочитать файл. Проверьте доступ и выберите копию заново.",
                                        "Cannot read file. Check access and choose the backup again."),
                                    color = MaterialTheme.colorScheme.error)
                                return@Column
                            }
                            Text(header.name, style = MaterialTheme.typography.titleMedium, maxLines = 3)
                            Text((if (header.enhanced) tr("PIN и пароль", "PIN and password") else tr("Только PIN", "PIN only")) +
                                (header.bytes?.let { " · %.2f ".format(it / 1048576.0) + tr("МиБ", "MiB") } ?: ""),
                                style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(12.dp))
                            if (!outgoing || verifiedCount == null) {
                                Text(tr("Введите PIN, который действовал при создании копии.", "Enter the PIN used when the backup was created."))
                                if (vm.setup && !outgoing) Text(tr("Текущие записи будут заменены. Автокопирование отключится.", "This replaces current entries and turns off automatic backups."))
                                OutlinedTextField(backupPin, { if (it.length <= 6 && it.all { c -> c in '0'..'9' }) backupPin = it },
                                    label = { Text(tr("PIN резервной копии", "Backup PIN")) }, singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                    visualTransformation = PasswordVisualTransformation())
                                if (header.enhanced) dev.mydiary.presentation.ui.components.BackupPasswordField(backupSecret, { backupSecret = it }, tr("Пароль копии", "Backup password"))
                                TextButton(enabled = ready, onClick = {
                                    vm.checkFile(Uri.parse(selectedSource), backupPin, backupSecret) { count ->
                                        if (outgoing && source == selectedSource) verifiedCount = count
                                    }; backupSecret = ""; backupPin = ""
                                }) { Text(tr("Проверить без замены", "Verify only")) }
                            }
                            if (outgoing && verifiedCount != null) {
                                Text(tr("Проверено записей — $verifiedCount. Передайте этот файл на новый телефон и откройте «Восстановить из копии». Сверьте записи и фото до удаления старого дневника.",
                                    "Verified entries: $verifiedCount. Send this file to the new phone and choose Restore from backup. Check entries and photos before deleting the old diary."))
                                Button(enabled = !state.busy, onClick = {
                                    val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                        type = "application/octet-stream"
                                        putExtra(android.content.Intent.EXTRA_STREAM, Uri.parse(selectedSource))
                                        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    try {
                                        context.startActivity(android.content.Intent.createChooser(share, null)
                                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                                    } catch (_: RuntimeException) {
                                        vm.message(tr("Передайте сохранённый файл через приложение «Файлы».", "Send the saved file using Files."))
                                    }
                                }) { Text(tr("Передать файл", "Send file")) }
                            }
                            state.message?.let { Text(it) }
                        }
                    }, confirmButton = {
                        if (!outgoing) TextButton(enabled = ready, onClick = {
                            vm.restoreFile(Uri.parse(selectedSource), backupPin, backupSecret); backupSecret = ""; backupPin = ""
                        }) { Text(tr("К восстановлению", "Review and restore")) }
                    }, dismissButton = { TextButton(enabled = !state.busy, onClick = { source = null; backupPin = "" }) { Text(if (outgoing && verifiedCount != null) tr("Готово", "Done") else tr("Отмена", "Cancel")) } })
            }
            if (showRestore && (!vm.setup || unlocked)) RestoreDialog(state, detect = vm::enhanced, legacy = { driveAction("legacy") }, checkCopy = vm::checkDrive, dismiss = { showRestore = false }, reload = { driveAction("restore") }, restore = vm::restore)
            val review = state.review
            if (review != null && (unlocked || !vm.setup)) RestoreReview(review, vm::decideRestore,
                if (!unlocked || state.lostKey) null else ({
                    // Release the restore gate first. The export effect waits for idle and a live session.
                    vm.decideRestore(false)
                    source = null
                    remote = null
                    showRestore = false
                    backupPin = ""
                    backupSecret = ""
                    saveBackup("MyDiary-before-restore")
                }))
            else if (((state.busy || state.export != null || state.transfer != null) && unlocked && !showRestore) || (state.step != null && (unlocked || !vm.setup))) Dialog(onDismissRequest = {}) {
                val export = state.export
                val transfer = state.transfer
                val keepAwake = (export != null && state.step == null) || transfer != null
                val view = androidx.compose.ui.platform.LocalView.current
                DisposableEffect(view, keepAwake) {
                    val original = view.keepScreenOn
                    if (keepAwake) view.keepScreenOn = true
                    onDispose { view.keepScreenOn = original }
                }
                Surface(shape = MaterialTheme.shapes.large) {
                    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val step = state.step
                        if (step != null) {
                            Text(step.stage, style = MaterialTheme.typography.titleMedium)
                            fun size(bytes: Long) = "%.1f".format(bytes / 1048576.0)
                            if (step.total > 0) {
                                val fraction = (step.done.toDouble() / step.total).coerceIn(0.0, 1.0)
                                LinearProgressIndicator(progress = { fraction.toFloat() }, modifier = Modifier.fillMaxWidth())
                                Text("${size(step.done)} / ${size(step.total)} " + tr("МиБ", "MiB") + " · ${(fraction * 100).toInt()}%")
                            } else {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                                if (step.done > 0) Text(size(step.done) + tr(" МиБ", " MiB"))
                            }
                            if (step.cancellable) TextButton(vm::cancelBackup) { Text(tr("Отмена", "Cancel")) }
                        } else if (transfer != null) {
                            Text(tr("Импорт из My Diary", "Import from My Diary"), style = MaterialTheme.typography.titleMedium)
                            Text(transfer.stage)
                            val total = transfer.total
                            if (total == null || total == 0) {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                                if (transfer.done > 0) Text(transfer.done.toString())
                            } else {
                                LinearProgressIndicator(progress = { transfer.done.toFloat() / total },
                                    modifier = Modifier.fillMaxWidth())
                                Text(tr("${transfer.done} из $total · ${transfer.done * 100L / total}%", "${transfer.done} of $total · ${transfer.done * 100L / total}%"))
                            }
                        } else if (export == null) {
                            Text(tr("Подождите немного…", "Please wait…"))
                            LinearProgressIndicator()
                        } else {
                            Text(tr("Экспорт · ${export.format.label}", "Export · ${export.format.label}"), style = MaterialTheme.typography.titleMedium)
                            val total = export.total
                            if (total == null || export.done == total) {
                                LinearProgressIndicator()
                                Text(if (total == null) tr("Подготовка файла…", "Preparing file…") else tr("Завершаем запись файла…", "Finishing file…"))
                            } else {
                                LinearProgressIndicator(progress = { export.done.toFloat() / total })
                                Text(tr("Записей обработано: ${export.done} из $total", "Entries processed: ${export.done} of $total"))
                            }
                        }
                    }
                }
            }
        }
    }
}
