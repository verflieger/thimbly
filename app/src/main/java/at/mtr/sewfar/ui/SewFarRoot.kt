package at.mtr.sewfar.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import at.mtr.sewfar.AppContainer
import at.mtr.sewfar.R
import at.mtr.sewfar.data.db.TimeEntryEntity
import at.mtr.sewfar.domain.PhotoOwner
import at.mtr.sewfar.ui.common.LocalMessages
import at.mtr.sewfar.ui.common.Messages
import at.mtr.sewfar.ui.common.TextDialog
import at.mtr.sewfar.ui.common.formatDuration
import at.mtr.sewfar.ui.common.shareFile
import at.mtr.sewfar.ui.library.LibraryScreen
import at.mtr.sewfar.ui.library.LibraryTab
import at.mtr.sewfar.ui.library.LibraryViewModel
import at.mtr.sewfar.ui.library.SewingRoomScreen
import at.mtr.sewfar.ui.library.FabricScreen
import at.mtr.sewfar.ui.library.FabricViewModel
import at.mtr.sewfar.ui.library.MachineScreen
import at.mtr.sewfar.ui.library.MachineViewModel
import at.mtr.sewfar.ui.library.PatternScreen
import at.mtr.sewfar.ui.library.PatternViewModel
import at.mtr.sewfar.ui.library.PersonScreen
import at.mtr.sewfar.ui.library.PersonViewModel
import at.mtr.sewfar.ui.library.PurchaseScreen
import at.mtr.sewfar.ui.library.PurchaseViewModel
import at.mtr.sewfar.ui.library.SetupScreen
import at.mtr.sewfar.ui.library.SetupViewModel
import at.mtr.sewfar.ui.photos.PhotoEditDialog
import at.mtr.sewfar.ui.photos.PhotoViewerScreen
import at.mtr.sewfar.ui.photos.photoDay
import at.mtr.sewfar.ui.projects.ProjectDetailScreen
import at.mtr.sewfar.ui.projects.ProjectDetailViewModel
import at.mtr.sewfar.ui.projects.ProjectListViewModel
import at.mtr.sewfar.ui.projects.ProjectsScreen
import at.mtr.sewfar.ui.projects.TimeDialog
import at.mtr.sewfar.ui.settings.SettingsScreen
import at.mtr.sewfar.ui.tools.ToolsScreen
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.io.IOException
import java.time.Instant
import java.time.ZoneId

@Serializable object ProjectsRoute
@Serializable object SettingsRoute
@Serializable object ToolsRoute
/** The Sewing room overview (SPEC 2). */
@Serializable object SewingRoomRoute
/** One Sewing room list; [tab] is a [LibraryTab] name. */
@Serializable data class LibraryRoute(val tab: String)
@Serializable data class ProjectRoute(val id: String)
@Serializable data class PatternRoute(val id: String)
@Serializable data class FabricRoute(val id: String)
@Serializable data class PersonRoute(val id: String)
@Serializable data class MachineRoute(val id: String)
@Serializable data class PurchaseRoute(val id: String)
@Serializable data class SetupRoute(val id: String)
/** All photos of one owner, opened at [photoId] (SPEC 3.5). [ownerType] is a [PhotoOwner] name. */
@Serializable data class PhotoViewerRoute(val ownerType: String, val ownerId: String, val photoId: String? = null)

/** Read-only viewer of the photos of the projects using a pattern, opened at [photoId] (SPEC 4.1). */
@Serializable data class PatternGalleryRoute(val patternId: String, val photoId: String)

/** Short slides instead of the default 700 ms fades, which made screen changes feel sluggish. */
private const val TransitionMillis = 250

/**
 * Pops [entry] only while it is the resumed top destination, so a double tap (or tap + back) on a screen that is
 * already leaving can't pop the screen below it too.
 */
private fun NavHostController.popFrom(entry: NavBackStackEntry) {
    if (entry.lifecycle.currentState == Lifecycle.State.RESUMED) popBackStack()
}

/**
 * SPEC 2: goes back to [route] if it is already on the way back, else opens it, so going back and forth between
 * linked records never piles up.
 */
private fun NavHostController.open(route: Any, options: NavOptionsBuilder.() -> Unit = {}) {
    if (!popBackStack(route, inclusive = false)) navigate(route, options)
}

/** SPEC 2: a project opens with only home below it, so one back returns to the project list. */
private fun NavHostController.openProject(id: String) = open(ProjectRoute(id)) { popUpTo<ProjectsRoute>() }

private class ShellViewModel(container: AppContainer) : ViewModel() {
    val snackbarHost = SnackbarHostState()

    /**
     * SPEC 3.3: a timer that ran 4 h or more may have been forgotten; the question (entry, project name) is asked on
     * whatever screen it was stopped. Always the first stored one, and it stays stored until answered, so
     * closing Thimbly doesn't drop it. Entries deleted meanwhile, or
     * running again after a restore, are skipped.
     */
    val longStop: StateFlow<Pair<TimeEntryEntity, String>?> = container.settings.pendingLongStops.distinctUntilChanged()
        .map { ids ->
            ids.firstNotNullOfOrNull { id -> container.projects.getTime(id)?.takeIf { it.endedAt != null } }
                ?.let { entry -> entry to container.projects.get(entry.projectId)?.name.orEmpty() }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        viewModelScope.launch {
            container.projects.longStops.receiveAsFlow().collect { entry ->
                container.appScope.launch { container.settings.addPendingLongStops(listOf(entry.id)) }
            }
        }
    }
}

/** App shell (SPEC 2): the project list is home; everything else opens on top of it. No bottom bar. */
@Composable
fun SewFarRoot(container: AppContainer) {
    val nav = rememberNavController()
    // Held by the activity's ViewModel, so an Undo bar survives rotation, dark mode and language changes.
    val shell = viewModel { ShellViewModel(container) }
    val snackbarHost = shell.snackbarHost
    val scope = shell.viewModelScope
    val undoLabel = stringResource(R.string.action_undo)
    val a11y = LocalAccessibilityManager.current
    val undoMillis = a11y?.calculateRecommendedTimeoutMillis(Messages.UndoMillis, containsText = true, containsControls = true)
        ?: Messages.UndoMillis
    val messages = remember(snackbarHost, scope, undoLabel, undoMillis) {
        Messages(snackbarHost, scope, undoLabel, container::undo, undoMillis)
    }
    val openProject = { id: String -> nav.openProject(id) }
    val context = LocalContext.current
    val shareFailed = stringResource(R.string.photo_share_failed)
    // SPEC 3.5: a copy goes to the share sheet; a missing file shows a message instead of crashing.
    val sharePhoto = { id: String ->
        scope.launch {
            try {
                shareFile(context, "thimbly-${id.take(8)}.jpg", "image/jpeg") { out -> container.photoFiles.file(id).inputStream().use { it.copyTo(out) } }
            } catch (_: IOException) {
                messages.show(shareFailed)
            }
        }
        Unit
    }
    // null until DataStore answers: no time controls flash up for people who switched them off.
    val trackTime = container.settings.trackTime.collectAsStateWithLifecycle(initialValue = null).value == true

    val longStop by shell.longStop.collectAsStateWithLifecycle()
    val restoring by container.backup.restoring.collectAsStateWithLifecycle()

    CompositionLocalProvider(LocalMessages provides messages) {
        longStop?.let { (entry, name) -> key(entry.id) {
            val minutes = ((entry.endedAt!! - entry.startedAt) / 60_000L).toInt()
            TimeDialog(
                stringResource(R.string.time_check_title, name.ifBlank { stringResource(R.string.project_untitled) }, formatDuration(minutes * 60_000L)),
                initialMinutes = minutes, focusDuration = false,
                initialDate = Instant.ofEpochMilli(entry.startedAt).atZone(ZoneId.systemDefault()).toLocalDate(),
                onSave = { date, m ->
                    container.appScope.launch {
                        container.projects.editTime(entry.id, date, m)
                        container.settings.removePendingLongStops(listOf(entry.id))
                    }
                },
                onDismiss = { container.appScope.launch { container.settings.removePendingLongStops(listOf(entry.id)) } },
            )
        } }
        // SPEC 8.2: nothing can be edited while a restore replaces the data; no buttons, back does nothing.
        if (restoring) {
            AlertDialog(
                onDismissRequest = {},
                confirmButton = {},
                title = { Text(stringResource(R.string.backup_restoring)) },
                text = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.backup_restoring_hint))
                        CircularProgressIndicator(Modifier.padding(top = 24.dp))
                    }
                },
                properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
                modifier = Modifier.testTag("restoring"),
            )
        }
        // Insets are 0 on purpose: each screen has its own Scaffold that handles them.
        @Suppress("UnusedMaterial3ScaffoldPaddingParameter")
        Scaffold(contentWindowInsets = WindowInsets(0), snackbarHost = { SnackbarHost(snackbarHost) }) { _ ->
            NavHost(
                nav,
                startDestination = ProjectsRoute,
                enterTransition = { slideInHorizontally(tween(TransitionMillis)) { it / 4 } + fadeIn(tween(TransitionMillis)) },
                exitTransition = { fadeOut(tween(TransitionMillis)) },
                popEnterTransition = { fadeIn(tween(TransitionMillis)) },
                popExitTransition = { slideOutHorizontally(tween(TransitionMillis)) { it } + fadeOut(tween(TransitionMillis)) },
                // The back gesture has its own defaults (scale to 70 % plus a slow fade); use the same slide.
                predictivePopEnterTransition = { fadeIn(tween(TransitionMillis)) },
                predictivePopExitTransition = { slideOutHorizontally(tween(TransitionMillis)) { it } },
            ) {
                composable<ProjectsRoute> {
                    ProjectsScreen(
                        viewModel = viewModel { ProjectListViewModel(container) },
                        trackTime = trackTime,
                        onOpenProject = openProject,
                        onOpenLibrary = { nav.navigate(SewingRoomRoute) { launchSingleTop = true } },
                        onOpenTools = { nav.navigate(ToolsRoute) { launchSingleTop = true } },
                        onOpenSettings = { nav.navigate(SettingsRoute) { launchSingleTop = true } },
                    )
                }
                composable<ProjectRoute> { entry ->
                    val route = entry.toRoute<ProjectRoute>()
                    ProjectDetailScreen(
                        viewModel = viewModel { ProjectDetailViewModel(container, route.id) },
                        trackTime = trackTime,
                        onBack = { nav.popFrom(entry) },
                        onOpenPhoto = { photoId -> nav.navigate(PhotoViewerRoute(PhotoOwner.PROJECT.name, route.id, photoId)) },
                        onOpenPattern = { nav.open(PatternRoute(it)) },
                        onOpenPerson = { nav.open(PersonRoute(it)) },
                        onOpenSetup = { nav.open(SetupRoute(it)) },
                        onOpenFabric = { nav.open(FabricRoute(it)) },
                    )
                }
                composable<SewingRoomRoute> { entry ->
                    SewingRoomScreen(
                        viewModel = viewModel { LibraryViewModel(container) },
                        onBack = { nav.popFrom(entry) },
                        onOpenList = { tab -> nav.navigate(LibraryRoute(tab.name)) { launchSingleTop = true } },
                    )
                }
                composable<LibraryRoute> { entry ->
                    val tab = LibraryTab.valueOf(entry.toRoute<LibraryRoute>().tab)
                    LibraryScreen(
                        viewModel = viewModel { LibraryViewModel(container) },
                        tab = tab,
                        onBack = { nav.popFrom(entry) },
                        onOpen = { t, id ->
                            nav.open(
                                when (t) {
                                    LibraryTab.PATTERNS -> PatternRoute(id)
                                    LibraryTab.FABRICS -> FabricRoute(id)
                                    LibraryTab.MACHINES -> MachineRoute(id)
                                    LibraryTab.PEOPLE -> PersonRoute(id)
                                    LibraryTab.PURCHASES -> PurchaseRoute(id)
                                },
                            )
                        },
                    )
                }
                composable<PatternRoute> { entry ->
                    val route = entry.toRoute<PatternRoute>()
                    PatternScreen(
                        viewModel = viewModel { PatternViewModel(container, route.id) },
                        onBack = { nav.popFrom(entry) }, onOpenProject = openProject,
                        onOpenPhoto = { photoId -> nav.navigate(PhotoViewerRoute(PhotoOwner.PATTERN.name, route.id, photoId)) },
                        onOpenProjectPhoto = { photoId -> nav.navigate(PatternGalleryRoute(route.id, photoId)) },
                    )
                }
                composable<FabricRoute> { entry ->
                    val route = entry.toRoute<FabricRoute>()
                    FabricScreen(
                        viewModel = viewModel { FabricViewModel(container, route.id) },
                        onBack = { nav.popFrom(entry) }, onOpenProject = openProject,
                        onOpenPhoto = { photoId -> nav.navigate(PhotoViewerRoute(PhotoOwner.FABRIC.name, route.id, photoId)) },
                    )
                }
                composable<PersonRoute> { entry ->
                    val route = entry.toRoute<PersonRoute>()
                    PersonScreen(
                        viewModel = viewModel { PersonViewModel(container, route.id) },
                        onBack = { nav.popFrom(entry) }, onOpenProject = openProject,
                    )
                }
                composable<MachineRoute> { entry ->
                    val route = entry.toRoute<MachineRoute>()
                    MachineScreen(
                        viewModel = viewModel { MachineViewModel(container, route.id) },
                        onBack = { nav.popFrom(entry) },
                        onOpenSetup = { nav.open(SetupRoute(it)) },
                    )
                }
                composable<PurchaseRoute> { entry ->
                    val route = entry.toRoute<PurchaseRoute>()
                    PurchaseScreen(
                        viewModel = viewModel { PurchaseViewModel(container, route.id) }, onBack = { nav.popFrom(entry) },
                        onOpenFabric = { nav.open(FabricRoute(it)) },
                    )
                }
                composable<SetupRoute> { entry ->
                    val route = entry.toRoute<SetupRoute>()
                    SetupScreen(
                        viewModel = viewModel { SetupViewModel(container, route.id) },
                        onBack = { nav.popFrom(entry) }, onOpenProject = openProject,
                        onOpenMachine = { nav.open(MachineRoute(it)) },
                    )
                }
                composable<PatternGalleryRoute> { entry ->
                    val route = entry.toRoute<PatternGalleryRoute>()
                    val photos by container.patterns.observeProjectPhotos(route.patternId).collectAsState(initial = null)
                    val untitled = stringResource(R.string.project_untitled)
                    photos?.let { list ->
                        val byId = list.associateBy { it.photoId }
                        PhotoViewerScreen(
                            list.map { it.photoId }, route.photoId, onClose = { nav.popFrom(entry) },
                            captionOf = { id -> byId[id]?.projectName?.ifBlank { untitled }.orEmpty() },
                            onCaption = { id -> byId[id]?.let { openProject(it.projectId) } },
                            onShare = sharePhoto,
                        )
                    }
                }
                composable<ToolsRoute> { entry -> ToolsScreen(onBack = { nav.popFrom(entry) }) }
                composable<SettingsRoute> { entry ->
                    SettingsScreen(container, onBack = { nav.popFrom(entry) })
                }
                composable<PhotoViewerRoute> { entry ->
                    val route = entry.toRoute<PhotoViewerRoute>()
                    val owner = PhotoOwner.valueOf(route.ownerType)
                    val photos by container.photos.observe(owner, route.ownerId).collectAsState(initial = null)
                    val pinnedId by remember(route.ownerId) {
                        when (owner) {
                            PhotoOwner.PROJECT -> container.projects.observe(route.ownerId).map { it?.coverPhotoId }
                            PhotoOwner.PATTERN -> container.patterns.observe(route.ownerId).map { it?.coverPhotoId }
                            PhotoOwner.FABRIC -> container.fabrics.observe(route.ownerId).map { it?.fabric?.coverPhotoId }
                        }
                    }.collectAsState(initial = null)
                    val messages = LocalMessages.current
                    val deletedText = stringResource(R.string.photo_deleted)
                    val scope = rememberCoroutineScope()
                    var editingCaption by rememberSaveable { mutableStateOf<String?>(null) }
                    var editingPhoto by rememberSaveable { mutableStateOf<String?>(null) }
                    val editedText = stringResource(R.string.photo_edited)
                    val editFailedText = stringResource(R.string.photo_edit_failed)
                    photos?.let { list ->
                        val byId = list.associateBy { it.id }
                        val days = list.associate { it.id to photoDay(it.createdAt) }
                        PhotoViewerScreen(
                            list.map { it.id }, route.photoId, onClose = { nav.popFrom(entry) },
                            captionOf = { id -> byId[id]?.caption.orEmpty() },
                            dayOf = { id -> days[id].orEmpty() },
                            captionHint = stringResource(R.string.photo_add_caption),
                            onCaption = { id -> editingCaption = id },
                            onDelete = { id ->
                                scope.launch { container.runInApp { container.photos.delete(id) }?.let { messages.showUndo(deletedText, it) } }
                            },
                            pinnedId = pinnedId,
                            onSetCover = { id -> container.appScope.launch { container.photos.setCover(owner, route.ownerId, id) } },
                            onShare = sharePhoto,
                            onEdit = { id -> editingPhoto = id },
                        )
                        editingPhoto?.let { id ->
                            PhotoEditDialog(
                                id,
                                onDone = { edit ->
                                    editingPhoto = null
                                    // appScope: closing the viewer mid-save must not turn a saved edit into "could not be edited".
                                    container.appScope.launch {
                                        val edited = runCatching { container.photos.edit(id, edit) }
                                            .onFailure { android.util.Log.w("SewFar", "Photo edit failed", it) }.getOrNull()
                                        if (edited != null) messages.showUndo(editedText) { container.undo(edited) } else messages.show(editFailedText)
                                    }
                                },
                                onDismiss = { editingPhoto = null },
                            )
                        }
                        editingCaption?.let { id ->
                            TextDialog(
                                stringResource(R.string.photo_caption), stringResource(R.string.photo_caption),
                                initial = byId[id]?.caption.orEmpty(), required = false,
                                onSave = { text -> container.appScope.launch { container.photos.setCaption(id, text) }; editingCaption = null },
                                onDismiss = { editingCaption = null },
                            )
                        }
                    }
                }
            }
        }
    }
}
