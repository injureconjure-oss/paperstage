package app.paper.notes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.paper.database.NoteEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

enum class Layout { LIST, GRID }
enum class Density { COMPACT, COMFORTABLE }
enum class Filter(val title: String) { ALL("Все"), PINNED("Закреплённые"), TODAY("Сегодня"), WEEK("Неделя"),
    PHOTOS("Фото"), VIDEO("Видео"), AUDIO("Аудио"), TASKS("Задачи") }

data class HomeState(
    val notes: List<NoteEntity> = emptyList(), val query: String = "", val filter: Filter = Filter.ALL,
    val layout: Layout = Layout.GRID, val density: Density = Density.COMFORTABLE, val decorations: Boolean = true,
)

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(private val repo: NoteRepository) : ViewModel() {
    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow(Filter.ALL)
    private val ui = MutableStateFlow(Triple(Layout.GRID, Density.COMFORTABLE, true))

    val state: StateFlow<HomeState> = combine(query.flatMapLatest { repo.observe(it) }, query, filter, ui) { n, q, f, u ->
        val now = System.currentTimeMillis(); val day = 86_400_000L
        val filtered = n.filter {
            when (f) {
                Filter.ALL -> true; Filter.PINNED -> it.pinned
                Filter.TODAY -> now - it.updatedAt < day; Filter.WEEK -> now - it.updatedAt < 7 * day
                Filter.PHOTOS -> it.hasImages; Filter.VIDEO -> it.hasVideo; Filter.AUDIO -> it.hasAudio; Filter.TASKS -> it.hasChecklist
            }
        }
        HomeState(filtered, q, f, u.first, u.second, u.third)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeState())

    fun setQuery(q: String) { query.value = q }
    fun setFilter(f: Filter) { filter.value = f }
    fun toggleLayout() = ui.update { it.copy(first = if (it.first == Layout.GRID) Layout.LIST else Layout.GRID) }
    fun toggleDensity() = ui.update { it.copy(second = if (it.second == Density.COMFORTABLE) Density.COMPACT else Density.COMFORTABLE) }
    fun toggleDecorations() = ui.update { it.copy(third = !it.third) }
    fun newNote(onCreated: (String) -> Unit) = viewModelScope.launch { onCreated(repo.create()) }
    fun togglePin(n: NoteEntity) = viewModelScope.launch { repo.setPinned(n.id, !n.pinned) }
    fun trash(n: NoteEntity) = viewModelScope.launch { repo.trash(n.id) }
}
