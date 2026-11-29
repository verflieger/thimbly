package at.mtr.sewfar.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.ui.graphics.Color
import at.mtr.sewfar.domain.SearchText
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import at.mtr.sewfar.AppContainer
import at.mtr.sewfar.R
import androidx.compose.foundation.layout.Box
import at.mtr.sewfar.ui.common.label
import at.mtr.sewfar.ui.common.GroupHeader
import at.mtr.sewfar.domain.GarmentType
import at.mtr.sewfar.domain.MachineType
import at.mtr.sewfar.domain.PhotoOwner
import at.mtr.sewfar.data.patternCovers
import at.mtr.sewfar.ui.photos.CoverThumbnail
import at.mtr.sewfar.ui.common.EmptyState
import at.mtr.sewfar.ui.common.TextDialog
import at.mtr.sewfar.ui.common.currencyOf
import at.mtr.sewfar.domain.PurchaseCategory
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Library sections (SPEC 2). */
/** In the order of the tabs. */
enum class LibraryTab { PATTERNS, PEOPLE, MACHINES, PURCHASES }

/** A library row: title, an optional second line and, for patterns, the cover photo (SPEC 3.5) and type (SPEC 4.1). */
data class LibraryItem(
    val id: String, val title: String, val subtitle: String, val coverPhotoId: String? = null, val garmentType: GarmentType? = null,
)

class LibraryViewModel(private val container: AppContainer, initialTab: LibraryTab) : ViewModel() {
    val tab = MutableStateFlow(initialTab)
    /** Library search (SPEC 2): filters the open tab, kept when switching tabs. */
    val query = MutableStateFlow("")

    val items = combine(
        container.patterns.observeAll(), container.machines.observeAll(), container.machines.observeSetups(), container.persons.observeAll(),
        container.photos.observeAllOfType(PhotoOwner.PATTERN),
    ) { patterns, machines, setups, persons, photos ->
        val setupCount = setups.groupingBy { it.machineId }.eachCount()
        val covers = patternCovers(patterns, photos)
        mapOf(
            LibraryTab.PATTERNS to patterns.map { LibraryItem(it.id, it.name, it.designer, covers[it.id], it.garmentType) },
            LibraryTab.MACHINES to machines.map { LibraryItem(it.id, it.name, (setupCount[it.id] ?: 0).toString()) },
            LibraryTab.PEOPLE to persons.map { LibraryItem(it.id, it.name, "") },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Purchases (SPEC 4.3), newest first, and the chosen currency code (null = the phone's). */
    val purchases = container.purchases.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val currency = container.settings.currency.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun today(): LocalDate = container.time.today()

    suspend fun createPurchase(name: String, category: PurchaseCategory, priceCents: Long, boughtOn: LocalDate): String =
        container.runInApp {
            // Store the default on first use, so a later region change doesn't relabel the amounts (SPEC 4.3).
            if (container.settings.currency.first() == null) container.settings.setCurrency(currencyOf(null).currencyCode)
            container.purchases.create(name, category, priceCents, boughtOn)
        }

    suspend fun createPattern(name: String, type: GarmentType?): String = container.runInApp { container.patterns.create(name, type) }

    /** A machine always gets its type picked (SPEC 5.1), so it has no default here. */
    suspend fun createMachine(name: String, type: MachineType): String = container.runInApp { container.machines.create(name, type) }

    suspend fun createPerson(name: String): String = container.runInApp { container.persons.create(name) }
}

/** Patterns, machines (with their settings) and people (SPEC 2, 4, 5). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(viewModel: LibraryViewModel, onBack: () -> Unit, onOpen: (LibraryTab, String) -> Unit) {
    val tab by viewModel.tab.collectAsState()
    val query by viewModel.query.collectAsState()
    var searching by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    fun closeSearch() { searching = false; viewModel.query.value = "" }
    BackHandler(enabled = searching) { closeSearch() }
    val typeLabels = GarmentType.entries.associateWith { stringResource(it.label) }
    val items by viewModel.items.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var creatingPerson by rememberSaveable { mutableStateOf(false) }
    var creatingMachine by rememberSaveable { mutableStateOf(false) }
    var creatingPattern by rememberSaveable { mutableStateOf(false) }
    val purchases by viewModel.purchases.collectAsStateWithLifecycle()
    val currencyCode by viewModel.currency.collectAsStateWithLifecycle()
    val currency = currencyOf(currencyCode)
    var creatingPurchase by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        if (searching) {
                            TextField(
                                query, { viewModel.query.value = it },
                                placeholder = { Text(stringResource(R.string.action_search)) },
                                singleLine = true,
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                                ),
                                modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("search"),
                            )
                            // Typing starts at once; not again when coming back to a search already typed.
                            LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
                        } else {
                            Text(stringResource(R.string.library_title))
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { if (searching) closeSearch() else onBack() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back))
                        }
                    },
                    actions = {
                        if (!searching) {
                            IconButton(onClick = { searching = true }, modifier = Modifier.testTag("librarySearch")) {
                                Icon(Icons.Outlined.Search, stringResource(R.string.action_search))
                            }
                        }
                    },
                )
                // Scrollable: four fixed tabs cut "Schnittmuster" in two on a phone.
                PrimaryScrollableTabRow(selectedTabIndex = tab.ordinal, edgePadding = 0.dp) {
                    LibraryTab.entries.forEach { t ->
                        Tab(selected = tab == t, onClick = { viewModel.tab.value = t }, text = { Text(stringResource(t.title)) },
                            modifier = Modifier.testTag("tab-$t"))
                    }
                }
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    when (tab) {
                        LibraryTab.PURCHASES -> creatingPurchase = true
                        LibraryTab.MACHINES -> creatingMachine = true
                        LibraryTab.PATTERNS -> creatingPattern = true
                        LibraryTab.PEOPLE -> creatingPerson = true
                    }
                },
                modifier = Modifier.testTag("add"),
            ) { Icon(Icons.Outlined.Add, stringResource(tab.addLabel)) }
        },
    ) { padding ->
        if (tab == LibraryTab.PURCHASES) {
            purchases?.let { PurchaseList(it, currency, padding, query, onOpen = { p -> onOpen(LibraryTab.PURCHASES, p.id) }) }
            return@Scaffold
        }
        val all = items?.get(tab) ?: return@Scaffold
        if (all.isEmpty()) {
            EmptyState(stringResource(tab.empty), padding)
            return@Scaffold
        }
        // Machines' subtitle is the setting count, not searchable text.
        val list = all.filter { item ->
            SearchText.matches(query, when (tab) {
                LibraryTab.PATTERNS -> listOfNotNull(item.title, item.subtitle, item.garmentType?.let(typeLabels::getValue))
                else -> listOf(item.title)
            })
        }
        if (list.isEmpty()) {
            EmptyState(stringResource(R.string.search_nothing_found), padding)
            return@Scaffold
        }
        // Patterns are grouped by type like the home list by status, once any has a type (SPEC 4.1); untyped ones last.
        val groups = if (tab == LibraryTab.PATTERNS && list.any { it.garmentType != null }) {
            list.groupBy { it.garmentType }.entries.sortedBy { it.key?.ordinal ?: Int.MAX_VALUE }
                .map { (type, rows) -> (type?.label ?: R.string.no_type) to rows }
        } else listOf(null to list)
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 88.dp)) {
            groups.forEach { (label, rows) ->
                if (label != null) item(key = "header-$label") { Box(Modifier.padding(horizontal = 16.dp)) { GroupHeader(stringResource(label), rows.size) } }
                items(rows, key = { it.id }) { item ->
                    ListItem(
                        headlineContent = { Text(item.title.ifBlank { stringResource(R.string.untitled) }) },
                        supportingContent = when {
                            tab == LibraryTab.MACHINES -> ({ val n = item.subtitle.toInt(); Text(pluralStringResource(R.plurals.machine_setup_count, n, n)) })
                            item.subtitle.isNotBlank() -> ({ Text(item.subtitle) })
                            else -> null
                        },
                        leadingContent = if (tab == LibraryTab.PATTERNS) ({ CoverThumbnail(item.coverPhotoId, Icons.Outlined.ContentCut, 48.dp) }) else null,
                        modifier = Modifier.clickable { onOpen(tab, item.id) },
                    )
                }
            }
        }
    }
    if (creatingPerson) {
        TextDialog(
            stringResource(R.string.person_new), stringResource(R.string.person_name), backSaves = false,
            onSave = { name ->
                creatingPerson = false
                scope.launch { val id = viewModel.createPerson(name); withContext(Dispatchers.Main) { onOpen(LibraryTab.PEOPLE, id) } }
            },
            onDismiss = { creatingPerson = false },
        )
    }
    if (creatingPurchase) {
        NewPurchaseDialog(
            currency = currency, today = viewModel.today(),
            onSave = { name, category, cents, date ->
                creatingPurchase = false
                scope.launch {
                    val id = viewModel.createPurchase(name, category, cents, date)
                    withContext(Dispatchers.Main) { onOpen(LibraryTab.PURCHASES, id) } // its page, for the notes (SPEC 2)
                }
            },
            onDismiss = { creatingPurchase = false },
        )
    }
    if (creatingPattern) {
        NewPatternDialog(
            onSave = { name, type ->
                creatingPattern = false
                scope.launch { val id = viewModel.createPattern(name, type); withContext(Dispatchers.Main) { onOpen(LibraryTab.PATTERNS, id) } }
            },
            onDismiss = { creatingPattern = false },
        )
    }
    if (creatingMachine) {
        NewMachineDialog(
            onSave = { name, type ->
                creatingMachine = false
                scope.launch { val id = viewModel.createMachine(name, type); withContext(Dispatchers.Main) { onOpen(LibraryTab.MACHINES, id) } }
            },
            onDismiss = { creatingMachine = false },
        )
    }
}

private val LibraryTab.title: Int
    get() = when (this) {
        LibraryTab.PATTERNS -> R.string.library_patterns
        LibraryTab.MACHINES -> R.string.library_machines
        LibraryTab.PEOPLE -> R.string.library_people
        LibraryTab.PURCHASES -> R.string.library_purchases
    }

private val LibraryTab.addLabel: Int
    get() = when (this) {
        LibraryTab.PATTERNS -> R.string.pattern_new
        LibraryTab.MACHINES -> R.string.machine_new
        LibraryTab.PEOPLE -> R.string.person_new
        LibraryTab.PURCHASES -> R.string.purchase_new
    }

private val LibraryTab.empty: Int
    get() = when (this) {
        LibraryTab.PATTERNS -> R.string.patterns_empty
        LibraryTab.MACHINES -> R.string.machines_empty
        LibraryTab.PEOPLE -> R.string.people_empty
        LibraryTab.PURCHASES -> R.string.purchases_empty
    }
