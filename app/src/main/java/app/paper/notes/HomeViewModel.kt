package app.paper.notes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.paper.database.FolderEntity
import app.paper.database.NoteEntity
import app.paper.database.TagEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID

enum class Layout { LIST, GRID }
enum class Density { COMPACT, COMFORTABLE }
enum class Filter(val title: String) { ALL("Все"), SCORE("Личная партитура"), PINNED("Закреплённые"), FAVORITES("Избранные"), TODAY("Сегодня"), WEEK("Неделя"),
    PHOTOS("Фото"), VIDEO("Видео"), AUDIO("Аудио"), CHECKLISTS("Чек-листы"), UNFINISHED("Незавершённые") }

data class HomeState(
    val notes: List<NoteEntity> = emptyList(), val query: String = "", val filter: Filter = Filter.ALL,
    val layout: Layout = Layout.GRID, val density: Density = Density.COMFORTABLE, val decorations: Boolean = true,
    val folderId: String? = null, val tagId: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(private val repo: NoteRepository, db: app.paper.database.PaperDatabase) : ViewModel() {
    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow(Filter.ALL)
    private val folder = MutableStateFlow<String?>(null)
    private val tag = MutableStateFlow<String?>(null)
    private val ui = MutableStateFlow(Triple(Layout.GRID, Density.COMFORTABLE, true))

    val folders: StateFlow<List<FolderEntity>> = db.org().observeFolders().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val tags: StateFlow<List<TagEntity>> = db.org().observeTags().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val source = combine(query, folder, tag) { q, f, t -> Triple(q, f, t) }.flatMapLatest { (q, f, t) -> repo.observeFiltered(q, f, t) }

    val state: StateFlow<HomeState> = combine(source, query, filter, ui, combine(folder, tag) { f, t -> f to t }) { n, q, fl, u, ft ->
        val now = System.currentTimeMillis(); val day = 86_400_000L
        val filtered = n.filter {
            when (fl) {
                Filter.ALL -> true; Filter.SCORE -> it.kind == "score"; Filter.PINNED -> it.pinned; Filter.FAVORITES -> it.favorite
                Filter.TODAY -> now - it.updatedAt < day; Filter.WEEK -> now - it.updatedAt < 7 * day
                Filter.PHOTOS -> it.hasImages; Filter.VIDEO -> it.hasVideo; Filter.AUDIO -> it.hasAudio
                Filter.CHECKLISTS -> it.hasChecklist; Filter.UNFINISHED -> it.openTasks > 0
            }
        }
        HomeState(filtered, q, fl, u.first, u.second, u.third, ft.first, ft.second)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeState())

    fun setQuery(q: String) { query.value = q }
    fun setFilter(f: Filter) { filter.value = f }
    fun setFolder(id: String?) { folder.value = id }
    fun setTag(id: String?) { tag.value = id }
    fun toggleLayout() = ui.update { it.copy(first = if (it.first == Layout.GRID) Layout.LIST else Layout.GRID) }
    fun toggleDensity() = ui.update { it.copy(second = if (it.second == Density.COMFORTABLE) Density.COMPACT else Density.COMFORTABLE) }
    fun toggleDecorations() = ui.update { it.copy(third = !it.third) }
    fun newNote(onCreated: (String) -> Unit) = viewModelScope.launch {
        val id = repo.create()
        folder.value?.let { repo.setFolder(id, it) } // a note created inside a folder lands in it
        onCreated(id)
    }
    fun togglePin(n: NoteEntity) = viewModelScope.launch { repo.setPinned(n.id, !n.pinned) }
    fun trash(n: NoteEntity) = viewModelScope.launch { repo.trash(n.id) }
    fun saveFolder(f: FolderEntity) = viewModelScope.launch { repo.saveFolder(f) }
    fun newFolder(name: String, parent: String?, isPrivate: Boolean) = saveFolder(FolderEntity(UUID.randomUUID().toString(), name, parent, null, isPrivate, System.currentTimeMillis()))
    fun setFolderHidden(f: FolderEntity, v: Boolean) = viewModelScope.launch { repo.setFolderHidden(f.id, v) }
    fun deleteFolder(f: FolderEntity) = viewModelScope.launch { if (folder.value == f.id) folder.value = null; repo.deleteFolder(f) }
}
