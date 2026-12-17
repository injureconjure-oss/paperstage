package app.paper.navigation

import androidx.compose.ui.draw.blur
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.paper.LaunchRequest
import app.paper.PaperApp
import app.paper.core.theme.ThemeSettings
import app.paper.draw.DrawingScreen
import app.paper.editor.EditorScreen
import app.paper.editor.EditorViewModel
import app.paper.notes.HomeViewModel
import app.paper.security.LocalRequireUnlock
import app.paper.security.SecurityStore
import app.paper.security.UnlockDialog
import app.paper.ui.calendar.CalendarScreen
import app.paper.ui.more.MoreScreen
import app.paper.ui.thoughts.ThoughtsScreen
import kotlinx.coroutines.launch
import app.paper.ui.common.rememberBg
import app.paper.ui.common.BgImage
import app.paper.ui.common.PanelFill
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.Color
import app.paper.ui.dashboard.DashboardScreen
import app.paper.ui.home.HomeScreen
import app.paper.ui.media.MediaGalleryScreen
import app.paper.templates.Templates
import app.paper.score.ScoreTemplate

private enum class Tab(val label: String) { DASH("Лента"), NOTES("Заметки"), THOUGHTS("Мысли"), CAL("Календарь"), MEDIA("Медиа"), MORE("Ещё") }

@Composable
fun PaperNav(vm: HomeViewModel, settings: ThemeSettings, onSettings: (ThemeSettings) -> Unit) {
    val app = LocalContext.current.applicationContext as PaperApp
    // Restores the last opened note after the process was killed or the phone restarted.
    // A note that was protected when the app closed is not reopened automatically.
    var editing by rememberSaveable { mutableStateOf(app.prefs.getString("lastNote", null)?.takeIf { !app.prefs.getBoolean("lastLocked", false) }) }
    val scope = rememberCoroutineScope()
    var unlockAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val requireUnlock: (() -> Unit) -> Unit = { a -> if (!SecurityStore.hasPin(app) || SecurityStore.recentlyUnlocked()) a() else unlockAction = a }
    var drawTarget by rememberSaveable { mutableStateOf<String?>(null) } // "" = new drawing, otherwise attachment id
    var startAction by rememberSaveable { mutableStateOf<String?>(null) }
    var openGen by rememberSaveable { mutableIntStateOf(0) } // a fresh editor per opening, so widget changes are never overwritten
    var tabSaved by rememberSaveable { mutableStateOf(if (app.ui.startPage == "notes") Tab.NOTES else Tab.DASH) }
    var startHandled by rememberSaveable { mutableStateOf(false) }
    val thoughtsOn by app.thoughtsOn.collectAsState()
    val tab = if (tabSaved == Tab.THOUGHTS && !thoughtsOn) Tab.DASH else tabSaved

    fun reallyOpen(id: String, locked: Boolean) { app.prefs.edit().putString("lastNote", id).putBoolean("lastLocked", locked).apply(); openGen++; drawTarget = null; editing = id }
    fun openNote(id: String) {
        scope.launch {
            val locked = app.db.notes().get(id)?.locked == true
            if (locked) requireUnlock { reallyOpen(id, true) } else reallyOpen(id, false)
        }
    }
    fun closeNote() { app.prefs.edit().remove("lastNote").apply(); editing = null; drawTarget = null; startAction = null }

    // Requests coming from widgets (new note, audio, photo, checklist, open a note) and from the feed.
    val req by app.launch.collectAsState()
    LaunchedEffect(req) {
        val r: LaunchRequest = req ?: return@LaunchedEffect
        app.launch.value = null
        when (r.action) {
            "OPEN" -> r.noteId?.let { openNote(it) }
            "NEW", "AUDIO", "REC", "PHOTO", "CHECKLIST" -> { val id = app.notes.create(); startAction = r.action; openNote(id) }
            else -> { closeNote(); tabSaved = Tab.DASH }
        }
    }

    // стартовый экран «Новая заметка»: только при холодном запуске, не поверх восстановленной заметки и не при запросе от виджета
    LaunchedEffect(Unit) {
        if (!startHandled) {
            startHandled = true
            if (app.ui.startPage == "new" && editing == null && app.launch.value == null) { val id = app.notes.create(); openNote(id) }
        }
    }

    val evm: EditorViewModel? = editing?.let { id ->
        viewModel<EditorViewModel>(key = "editor-$id-$openGen", factory = viewModelFactory { initializer { EditorViewModel(app.notes, id, app.prefs) } })
    }
    SideEffect { app.paper.media.Transcriber.openNoteId = editing } // расшифровка: кому вставлять готовый текст
    val route = when { editing == null -> "home"; drawTarget != null -> "draw"; else -> "edit" }

    CompositionLocalProvider(LocalRequireUnlock provides requireUnlock) {
    Crossfade(targetState = route, label = "route") { r ->
        when (r) {
            "edit" -> evm?.let { EditorScreen(it, startAction, { startAction = null }, onBack = { closeNote() }, onDraw = { att -> drawTarget = att }) }
            "draw" -> evm?.let { e ->
                val bgId = e.state.collectAsState().value.backgroundId
                DrawingScreen(
                    noteId = e.noteId, attachmentId = drawTarget?.ifEmpty { null }, background = rememberBg(e.noteId, bgId),
                    onClose = { drawTarget = null },
                    onSaved = { att, isNew -> if (isNew) e.insertDrawing(att) else e.touch(); drawTarget = null }
                )
            }
            else -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
              // Общий фон приложения: картинка из «Оформления» на всех вкладках
              val globalBg = rememberBg("home", settings.homeBg)
              if (globalBg != null) {
                  val glass = app.ui.bgMode == "glass" || app.ui.bgMode == "darkglass"
                  BgImage(globalBg, if (glass) Modifier.fillMaxSize().blur(24.dp) else Modifier.fillMaxSize())
                  Box(Modifier.fillMaxSize().background((if (app.ui.bgMode == "darkglass") Color.Black else MaterialTheme.colorScheme.background).copy(alpha = app.ui.bgDim)))
              }
              Scaffold(
                containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground,
                bottomBar = {
                    Box {
                    PanelFill(Modifier.matchParentSize())
                    NavigationBar(containerColor = Color.Transparent, tonalElevation = 0.dp) {
                        Tab.values().filter { it != Tab.THOUGHTS || thoughtsOn }.forEach { t ->
                            NavigationBarItem(selected = tab == t, onClick = { tabSaved = t },
                                icon = { Icon(when (t) { Tab.DASH -> Icons.Outlined.Dashboard; Tab.NOTES -> Icons.Outlined.StickyNote2; Tab.THOUGHTS -> Icons.Outlined.Lightbulb; Tab.CAL -> Icons.Outlined.CalendarMonth; Tab.MEDIA -> Icons.Outlined.PermMedia; Tab.MORE -> Icons.Outlined.MoreHoriz }, t.label) },
                                label = { Text(t.label) })
                        }
                    }
                    }
                }
            ) { pad ->
                Box(Modifier.padding(pad)) {
                    when (tab) {
                        Tab.DASH -> DashboardScreen(onOpen = { openNote(it) }, onAction = { app.launch.value = LaunchRequest(it, null) })
                        Tab.NOTES -> HomeScreen(vm, onOpen = { openNote(it) }, onTemplate = { t -> scope.launch { val nid = Templates.create(app, t); startAction = t.start; openNote(nid) } },
                            onScore = { scope.launch { val nid = ScoreTemplate.create(app); openNote(nid) } })
                        Tab.THOUGHTS -> ThoughtsScreen(onOpenNote = { openNote(it) })
                        Tab.CAL -> CalendarScreen(onOpen = { openNote(it) })
                        Tab.MEDIA -> MediaGalleryScreen(onOpen = { openNote(it) })
                        Tab.MORE -> MoreScreen(settings, onSettings, onOpen = { openNote(it) })
                    }
                }
              }
            }
        }
    }
    }
    unlockAction?.let { act -> UnlockDialog(onSuccess = { unlockAction = null; act() }, onCancel = { unlockAction = null }) }
}
