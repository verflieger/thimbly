package at.mtr.sewfar.ui.projects

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FabPosition
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import at.mtr.sewfar.domain.ProjectStatus
import at.mtr.sewfar.ui.common.currentLocale
import at.mtr.sewfar.ui.photos.PhotoImage
import java.time.format.DateTimeFormatter
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Card
import androidx.compose.material.icons.outlined.LocalLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import at.mtr.sewfar.R
import androidx.compose.material3.SuggestionChip
import at.mtr.sewfar.ui.common.SectionLabel
import at.mtr.sewfar.ui.common.EmptyState
import at.mtr.sewfar.ui.common.GroupHeader
import at.mtr.sewfar.ui.common.TextDialog
import at.mtr.sewfar.ui.common.formatDuration
import at.mtr.sewfar.ui.common.label
import at.mtr.sewfar.ui.common.rememberNow
import at.mtr.sewfar.ui.photos.CoverThumbnail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Above this font scale the two home buttons stack: on a 411 dp wide phone "Neues Projekt" fits side by side at
 * Android's "Large" (1.15) but not at 1.3 (AccessibilityTest).
 * shortcut: ignores the screen width, so on a 360 dp phone at "Large" the German label is cut off; measure the labels
 * against the width (TextMeasurer) if that shows up.
 */
private const val StackFontScale = 1.2f

/** Home screen (SPEC 2, 3.1): projects grouped by status, search, quick timer, "New project". */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProjectsScreen(
    viewModel: ProjectListViewModel,
    /** Off: no timer button or time on the cards, except to stop a running timer (SPEC 9). */
    trackTime: Boolean,
    onOpenProject: (id: String) -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    var searching by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    var naming by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val anyRunning = state.sections.values.any { list -> list.any { it.runningSince != null } }
    val now = rememberNow(anyRunning)
    val stacked = LocalDensity.current.fontScale > StackFontScale
    BackHandler(enabled = searching) { searching = false; viewModel.query.value = "" }

    Scaffold(
        floatingActionButtonPosition = FabPosition.Center,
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
                        Text(stringResource(R.string.app_name))
                    }
                },
                navigationIcon = {
                    if (searching) {
                        IconButton(onClick = { searching = false; viewModel.query.value = "" }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back))
                        }
                    }
                },
                actions = {
                    if (!searching) {
                        IconButton(onClick = { searching = true }) { Icon(Icons.Outlined.Search, stringResource(R.string.action_search)) }
                    }
                    IconButton(onClick = onOpenSettings, modifier = Modifier.testTag("settings")) {
                        Icon(Icons.Outlined.Settings, stringResource(R.string.settings_title))
                    }
                },
            )
        },
        floatingActionButton = {
            // Two equal buttons across the full width (FabPosition.Center, so the row starts at the left edge); at a
            // large font size they stack, so "Neues Projekt" isn't cut off (SPEC 10).
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
                maxItemsInEachRow = if (stacked) 1 else 2,
            ) {
                ExtendedFloatingActionButton(onClick = { naming = true }, modifier = Modifier.weight(1f).testTag("newProject")) {
                    Icon(Icons.Outlined.Add, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.project_new))
                }
                ExtendedFloatingActionButton(
                    onClick = onOpenLibrary,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.weight(1f).testTag("library"),
                ) {
                    Icon(Icons.Outlined.LocalLibrary, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.library_title))
                }
            }
        },
    ) { padding ->
        if (state.loaded && state.isEmpty) {
            EmptyState(stringResource(R.string.projects_empty), padding)
            return@Scaffold
        }
        if (query.isNotBlank() && state.sections.values.all { it.isEmpty() }) {
            EmptyState(stringResource(R.string.search_nothing_found), padding)
            return@Scaffold
        }
        // Room for the buttons below the last card: one row of 56 dp buttons, or two when stacked.
        // Done is a two-column gallery (SPEC 3.1); everything else spans the full width.
        val full: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = if (stacked) 168.dp else 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (searching && query.isBlank()) {
                item(key = "suggestions", span = full) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SearchSuggestions(stringResource(R.string.project_tags), state.suggestedTags) { viewModel.query.value = it }
                        SearchSuggestions(stringResource(R.string.library_people), state.suggestedPeople) { viewModel.query.value = it }
                    }
                }
            }
            SectionOrder.forEach { status ->
                val projects = state.sections[status].orEmpty()
                if (projects.isEmpty()) return@forEach
                val collapsed = status in state.collapsed
                item(key = "header-$status", span = full) {
                    GroupHeader(stringResource(status.label), projects.size, collapsed) { viewModel.setCollapsed(status, !collapsed) }
                }
                if (collapsed) return@forEach
                if (status == ProjectStatus.DONE) {
                    items(projects, key = { it.id }) { project -> DoneTile(project, onOpen = { onOpenProject(project.id) }) }
                } else {
                    items(projects, key = { it.id }, span = { GridItemSpan(maxLineSpan) }) { project ->
                        ProjectCard(
                            project, now, trackTime,
                            onOpen = { onOpenProject(project.id) },
                            onTimer = { if (project.runningSince != null) viewModel.stopTimer(project.id) else viewModel.startTimer(project.id) },
                        )
                    }
                }
            }
        }
    }
    if (naming) {
        NewProjectDialog(
            onCreate = { name ->
                naming = false
                scope.launch { val id = viewModel.create(name); withContext(Dispatchers.Main) { onOpenProject(id) } }
            },
            onDismiss = { naming = false },
        )
    }
}

/** A finished project in the gallery (SPEC 3.1): square cover, name, "person · finish month". */
@Composable
private fun DoneTile(project: ProjectSummary, onOpen: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            val px = with(LocalDensity.current) { maxWidth.roundToPx() }
            if (project.coverPhotoId != null) {
                PhotoImage(project.coverPhotoId, minEdgePx = px, modifier = Modifier.fillMaxSize(), contentDescription = null)
            } else {
                Icon(Icons.Outlined.Checkroom, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(
                project.name.ifBlank { stringResource(R.string.project_untitled) },
                style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val month = project.finishedOn?.format(DateTimeFormatter.ofPattern("LLL yyyy", currentLocale))
            // Always one line, even empty, so tiles in a row keep the same height.
            Text(
                listOfNotNull(project.personName, month).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A row of names under the empty search field (SPEC 3.1); a tap searches for one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchSuggestions(title: String, names: List<String>, onPick: (String) -> Unit) {
    if (names.isEmpty()) return
    SectionLabel(title)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        names.forEach { name -> SuggestionChip(onClick = { onPick(name) }, label = { Text(name) }, modifier = Modifier.testTag("suggest-$name")) }
    }
}

@Composable
private fun NewProjectDialog(onCreate: (String) -> Unit, onDismiss: () -> Unit) {
    TextDialog(stringResource(R.string.project_new), stringResource(R.string.project_name), onSave = onCreate, onDismiss = onDismiss)
}

@Composable
private fun ProjectCard(project: ProjectSummary, now: Long, trackTime: Boolean, onOpen: () -> Unit, onTimer: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            CoverThumbnail(project.coverPhotoId, Icons.Outlined.Checkroom, 56.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(
                    project.name.ifBlank { stringResource(R.string.project_untitled) },
                    style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                val details = listOfNotNull(project.patternNames.firstOrNull(), project.personName).joinToString(" · ")
                if (details.isNotEmpty()) {
                    Text(
                        details, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                val total = project.timeMillis + (project.runningSince?.let { (now - it).coerceAtLeast(0) } ?: 0)
                if ((trackTime && total > 0) || project.runningSince != null) {
                    Text(
                        formatDuration(total), style = MaterialTheme.typography.bodyMedium,
                        color = if (project.runningSince != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if ((trackTime && project.status != ProjectStatus.DONE) || project.runningSince != null) {
                IconButton(onClick = onTimer, modifier = Modifier.testTag("timer-${project.id}")) {
                    if (project.runningSince != null) Icon(Icons.Outlined.Stop, stringResource(R.string.timer_stop), tint = MaterialTheme.colorScheme.primary)
                    else Icon(Icons.Outlined.PlayArrow, stringResource(R.string.timer_start))
                }
            }
        }
    }
}
