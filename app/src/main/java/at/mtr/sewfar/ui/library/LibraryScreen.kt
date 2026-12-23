package at.mtr.sewfar.ui.library

import at.mtr.sewfar.data.NewFabric
import at.mtr.sewfar.data.NewPattern
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.ui.graphics.Color
import at.mtr.sewfar.domain.SearchText
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Tune
import at.mtr.sewfar.ui.photos.ImageSource
import at.mtr.sewfar.data.fabricCovers
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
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
import at.mtr.sewfar.FabricsAdded
import at.mtr.sewfar.ui.common.LocalMessages
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalResources
import at.mtr.sewfar.R
import androidx.compose.foundation.layout.Box
import at.mtr.sewfar.ui.common.contentWidth
import at.mtr.sewfar.ui.common.label
import at.mtr.sewfar.ui.common.GroupHeader
import at.mtr.sewfar.domain.FabricType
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

/** The Sewing room's lists (SPEC 2), each its own screen opened from the overview. */
enum class LibraryTab { PATTERNS, FABRICS, NOTIONS, PEOPLE, MACHINES, PURCHASES }

/** A row of a Sewing room list: title, an optional second line, for patterns the cover photo (SPEC 3.5) and type (SPEC 4.1), for machines the number of settings. */
data class LibraryItem(
    val id: String, val title: String, val subtitle: String, val coverPhotoId: String? = null, val garmentType: GarmentType? = null,
    val settingCount: Int = 0,
)

/** The Sewing room overview and its lists (SPEC 2); each screen has its own instance. */
class LibraryViewModel(private val container: AppContainer) : ViewModel() {
    /** A list's search (SPEC 2). */
    val query = MutableStateFlow("")

    val items = combine(
        container.patterns.observeAll(), container.machines.observeAll(), container.machines.observeSetups(), container.persons.observeAll(),
        container.photos.observeAllOfType(PhotoOwner.PATTERN),
    ) { patterns, machines, setups, persons, photos ->
        val setupCount = setups.groupingBy { it.machineId }.eachCount()
        val covers = patternCovers(patterns, photos)
        mapOf(
            LibraryTab.PATTERNS to patterns.map { LibraryItem(it.id, it.name, it.designer, covers[it.id], it.garmentType) },
            LibraryTab.MACHINES to machines.map { LibraryItem(it.id, it.name, "", settingCount = setupCount[it.id] ?: 0) },
            LibraryTab.PEOPLE to persons.map { LibraryItem(it.id, it.name, "") },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The stash of fabrics and notions (SPEC 4.4, 4.5), newest first, with covers and what is left. */
    val fabrics = combine(container.fabrics.observeAll(), container.photos.observeAllOfType(PhotoOwner.FABRIC)) { fabrics, photos ->
        val covers = fabricCovers(fabrics, photos)
        fabrics.map { FabricItem(it, covers[it.fabric.id]) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    suspend fun stagePhoto(source: ImageSource): String = container.stagePhoto(source)

    suspend fun createFabric(fabric: NewFabric, photoPath: String?): String = container.createFabric(fabric, photoPath)

    suspend fun stageBatchPhoto(source: ImageSource): String = container.stageBatchPhoto(source)

    suspend fun createFabrics(batch: List<Pair<NewFabric, String>>): FabricsAdded = container.createFabrics(batch)

    suspend fun deleteFabrics(ids: List<String>) = container.runInApp { container.fabrics.deleteAll(ids) }

    /** Purchases (SPEC 4.3), newest first, and the chosen currency code (null = the phone's). */
    val purchases = container.purchases.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val currency = container.settings.currency.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun today(): LocalDate = container.time.today()

    suspend fun createPurchase(name: String, category: PurchaseCategory, priceCents: Long, boughtOn: LocalDate, shop: String, notes: String): String =
        container.runInApp {
            container.purchases.create(name, category, priceCents, boughtOn, shop, notes)
        }

    suspend fun createPattern(pattern: NewPattern, photoPath: String?): String = container.createPattern(pattern, photoPath)

    /** A machine always gets its type picked (SPEC 5.1), so it has no default here. */
    suspend fun createMachine(name: String, type: MachineType, notes: String): String = container.runInApp { container.machines.create(name, type, notes) }

    suspend fun createPerson(name: String, notes: String, measurementsCm: Map<String, Double>, measuredOn: LocalDate): String =
        container.runInApp { container.persons.create(name, notes, measurementsCm, measuredOn) }
}

/** One Sewing room list: patterns, people, machines (with their settings) or expenses (SPEC 2, 4, 5). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(viewModel: LibraryViewModel, tab: LibraryTab, onBack: () -> Unit, onOpen: (LibraryTab, String) -> Unit) {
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
    val stash = if (tab == LibraryTab.NOTIONS) Stash.NOTIONS else Stash.FABRICS
    var creatingFabric by rememberSaveable { mutableStateOf(false) }
    var batchesAdded by rememberSaveable { mutableIntStateOf(0) }
    val messages = LocalMessages.current
    val res = LocalResources.current
    val fabrics by viewModel.fabrics.collectAsStateWithLifecycle()
    val purchases by viewModel.purchases.collectAsStateWithLifecycle()
    val currencyCode by viewModel.currency.collectAsStateWithLifecycle()
    val currency = currencyOf(currencyCode)
    var creatingPurchase by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        topBar = {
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
                        Text(stringResource(tab.title))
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
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    when (tab) {
                        LibraryTab.PURCHASES -> creatingPurchase = true
                        LibraryTab.MACHINES -> creatingMachine = true
                        LibraryTab.PATTERNS -> creatingPattern = true
                        LibraryTab.FABRICS, LibraryTab.NOTIONS -> creatingFabric = true
                        LibraryTab.PEOPLE -> creatingPerson = true
                    }
                },
                modifier = Modifier.testTag("add"),
            ) { Icon(Icons.Outlined.Add, stringResource(tab.addLabel)) }
        },
    ) { padding ->
        if (tab == LibraryTab.FABRICS || tab == LibraryTab.NOTIONS) {
            fabrics?.let { all ->
                // A batch starts the grid afresh, without filters and at the top (SPEC 4.4).
                key(batchesAdded) {
                    FabricGrid(stash, all.filter { Stash.of(it.fabric.fabric.notionKind) == stash }, padding, query, onOpen = { id -> onOpen(tab, id) })
                }
            }
            return@Scaffold
        }
        if (tab == LibraryTab.PURCHASES) {
            purchases?.let { PurchaseList(it, currency, padding, query, onOpen = { p -> onOpen(LibraryTab.PURCHASES, p.id) }) }
            return@Scaffold
        }
        val all = items?.get(tab) ?: return@Scaffold
        if (all.isEmpty()) {
            EmptyState(stringResource(tab.empty), padding, tab.icon)
            return@Scaffold
        }
        val list = all.filter { item ->
            SearchText.matches(query, when (tab) {
                LibraryTab.PATTERNS -> listOfNotNull(item.title, item.subtitle, item.garmentType?.let(typeLabels::getValue))
                else -> listOf(item.title)
            })
        }
        if (list.isEmpty()) {
            EmptyState(stringResource(R.string.search_nothing_found), padding, Icons.Outlined.SearchOff)
            return@Scaffold
        }
        // Patterns are grouped by type like the home list by status, once any has a type (SPEC 4.1); untyped ones last.
        val groups = if (tab == LibraryTab.PATTERNS && list.any { it.garmentType != null }) {
            list.groupBy { it.garmentType }.entries.sortedBy { it.key?.ordinal ?: Int.MAX_VALUE }
                .map { (type, rows) -> (type?.label ?: R.string.no_type) to rows }
        } else listOf(null to list)
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 88.dp)) {
            groups.forEach { (label, rows) ->
                if (label != null) item(key = "header-$label") { Box(Modifier.contentWidth().padding(horizontal = 16.dp)) { GroupHeader(stringResource(label), rows.size) } }
                items(rows, key = { it.id }) { item ->
                    ListItem(
                        headlineContent = { Text(item.title.ifBlank { stringResource(R.string.untitled) }) },
                        supportingContent = when {
                            tab == LibraryTab.MACHINES -> ({ Text(pluralStringResource(R.plurals.machine_setup_count, item.settingCount, item.settingCount)) })
                            item.subtitle.isNotBlank() -> ({ Text(item.subtitle) })
                            else -> null
                        },
                        leadingContent = if (tab == LibraryTab.PATTERNS) ({ CoverThumbnail(item.coverPhotoId, Icons.Outlined.ContentCut, 48.dp) }) else null,
                        modifier = Modifier.contentWidth().clickable { onOpen(tab, item.id) },
                    )
                }
            }
        }
    }
    if (creatingPerson) {
        NewPersonDialog(
            onSave = { name, notes, measurements, measuredOn ->
                creatingPerson = false
                scope.launch { val id = viewModel.createPerson(name, notes, measurements, measuredOn); withContext(Dispatchers.Main) { onOpen(LibraryTab.PEOPLE, id) } }
            },
            onDismiss = { creatingPerson = false },
        )
    }
    if (creatingPurchase) {
        NewPurchaseDialog(
            currency = currency, today = viewModel.today(),
            onSave = { name, category, cents, date, shop, notes ->
                creatingPurchase = false
                scope.launch {
                    val id = viewModel.createPurchase(name, category, cents, date, shop, notes)
                    withContext(Dispatchers.Main) { onOpen(LibraryTab.PURCHASES, id) }
                }
            },
            onDismiss = { creatingPurchase = false },
        )
    }
    if (creatingPattern) {
        NewPatternDialog(
            stage = viewModel::stagePhoto,
            onSave = { pattern, photo ->
                creatingPattern = false
                scope.launch { val id = viewModel.createPattern(pattern, photo); withContext(Dispatchers.Main) { onOpen(LibraryTab.PATTERNS, id) } }
            },
            onDismiss = { creatingPattern = false },
        )
    }
    if (creatingFabric) {
        NewFabricDialog(
            stash, currency = currency, today = viewModel.today(), stage = viewModel::stagePhoto,
            onSave = { fabric, photo ->
                creatingFabric = false
                scope.launch {
                    val id = viewModel.createFabric(fabric, photo)
                    withContext(Dispatchers.Main) { onOpen(tab, id) }
                }
            },
            onDismiss = { creatingFabric = false },
            batch = BatchAdd(viewModel::stageBatchPhoto) { batch ->
                if (creatingFabric) { // false for the second of two quick taps
                    creatingFabric = false
                    // Not the screen's scope: Undo and the failed photos must show after a rotation too.
                    viewModel.viewModelScope.launch {
                        val added = viewModel.createFabrics(batch)
                        val failed = listOfNotNull(
                            added.failed.takeIf { it > 0 }?.let { res.getQuantityString(R.plurals.photos_failed, it, it) },
                            res.getString(R.string.backup_error_storage_full).takeIf { added.storageFull },
                        )
                        if (added.ids.isEmpty()) {
                            messages.show(failed.joinToString("\n"))
                            return@launch
                        }
                        val text = res.getQuantityString(stash.batchAdded, added.ids.size, added.ids.size)
                        messages.showUndo((listOf(text) + failed).joinToString("\n")) { viewModel.deleteFabrics(added.ids) }
                        scope.launch {
                            // Only once the list has them: a grid already at the top would stay at its old first tile.
                            snapshotFlow { fabrics }.first { list -> list.orEmpty().any { it.fabric.fabric.id == added.ids.first() } }
                            closeSearch()
                            batchesAdded++
                        }
                    }
                }
            },
        )
    }
    if (creatingMachine) {
        NewMachineDialog(
            onSave = { name, type, notes ->
                creatingMachine = false
                scope.launch { val id = viewModel.createMachine(name, type, notes); withContext(Dispatchers.Main) { onOpen(LibraryTab.MACHINES, id) } }
            },
            onDismiss = { creatingMachine = false },
        )
    }
}

/** The list's icon, on the overview and in its empty state. */
internal val LibraryTab.icon: ImageVector
    get() = when (this) {
        LibraryTab.PATTERNS -> Icons.Outlined.ContentCut
        LibraryTab.FABRICS -> Stash.FABRICS.icon
        LibraryTab.NOTIONS -> Stash.NOTIONS.icon
        LibraryTab.PEOPLE -> Icons.Outlined.Group
        LibraryTab.MACHINES -> Icons.Outlined.Tune
        LibraryTab.PURCHASES -> Icons.AutoMirrored.Outlined.ReceiptLong
    }

internal val LibraryTab.title: Int
    get() = when (this) {
        LibraryTab.PATTERNS -> R.string.library_patterns
        LibraryTab.FABRICS -> R.string.library_fabrics
        LibraryTab.NOTIONS -> R.string.notions
        LibraryTab.MACHINES -> R.string.library_machines
        LibraryTab.PEOPLE -> R.string.library_people
        LibraryTab.PURCHASES -> R.string.library_purchases
    }

private val LibraryTab.addLabel: Int
    get() = when (this) {
        LibraryTab.PATTERNS -> R.string.pattern_new
        LibraryTab.FABRICS -> R.string.fabric_new
        LibraryTab.NOTIONS -> R.string.notion_new
        LibraryTab.MACHINES -> R.string.machine_new
        LibraryTab.PEOPLE -> R.string.person_new
        LibraryTab.PURCHASES -> R.string.purchase_new
    }

private val LibraryTab.empty: Int
    get() = when (this) {
        LibraryTab.PATTERNS -> R.string.patterns_empty
        LibraryTab.FABRICS -> R.string.fabrics_empty
        LibraryTab.NOTIONS -> R.string.notions_empty
        LibraryTab.MACHINES -> R.string.machines_empty
        LibraryTab.PEOPLE -> R.string.people_empty
        LibraryTab.PURCHASES -> R.string.purchases_empty
    }
