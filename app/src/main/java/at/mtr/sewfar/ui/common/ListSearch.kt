package at.mtr.sewfar.ui.common

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import at.mtr.sewfar.R
import kotlinx.coroutines.flow.MutableStateFlow

/*
 * Searching a list (SPEC 2), the same everywhere: the field in the top bar, the jump to the top and the empty pictures.
 * What matches, and the best match first, is SearchText.
 */

/** The search in a list's top bar: closed, or open with what is typed. Closing forgets the text. */
class ListSearch internal constructor(private val text: MutableStateFlow<String>, shown: State<String>, open: MutableState<Boolean>) {
    val query by shown
    var isOpen by open
        private set

    /** What the field shows: the text with its cursor. */
    internal var field by mutableStateOf(atEnd(text.value))
        private set

    fun open() { isOpen = true }

    fun close() { isOpen = false; searchFor("") }

    /** Puts [words] into the field, with the cursor at their end. */
    fun searchFor(words: String) = type(atEnd(words))

    internal fun type(value: TextFieldValue) { field = value; text.value = value.text }
}

private fun atEnd(words: String) = TextFieldValue(words, TextRange(words.length))

/** The search over [query], which the ViewModel holds; while it is open, Back closes it. */
@Composable
fun rememberListSearch(query: MutableStateFlow<String>): ListSearch {
    val shown = query.collectAsState()
    val open = rememberSaveable { mutableStateOf(false) }
    val search = remember(query, shown, open) { ListSearch(query, shown, open) }
    BackHandler(enabled = search.isOpen) { search.close() }
    return search
}

/**
 * A list's top bar: [title] and a search icon, or the search field and an arrow that closes it. [onBack] leaves the
 * list (null = no arrow, home); [actions] stay beside the open field too.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchTopBar(search: ListSearch, title: String, onBack: (() -> Unit)?, onOpenSearch: () -> Unit = {}, actions: @Composable RowScope.() -> Unit = {}) {
    val focus = remember { FocusRequester() }
    TopAppBar(
        title = {
            if (search.isOpen) {
                TextField(
                    search.field, search::type,
                    placeholder = { Text(stringResource(R.string.action_search)) },
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("search"),
                )
                // Typing starts at once; not again when coming back to a search already typed.
                LaunchedEffect(Unit) { if (search.query.isEmpty()) focus.requestFocus() }
            } else {
                Text(title)
            }
        },
        navigationIcon = {
            val back = if (search.isOpen) search::close else onBack
            if (back != null) IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back)) }
        },
        actions = {
            if (!search.isOpen) {
                IconButton(onClick = { search.open(); onOpenSearch() }, modifier = Modifier.testTag("openSearch")) {
                    Icon(Icons.Outlined.Search, stringResource(R.string.action_search))
                }
            }
            actions()
        },
    )
}

/** The room a list leaves below its last row, so "+" never covers it. */
val AddButtonRoom = 88.dp

/**
 * The page of a searchable list. Its [content] ends above the keyboard, which hides "+": the list needs no [AddButtonRoom]
 * then, in landscape that would be all there is to see. [content] applies the padding, as in any [Scaffold].
 */
@Composable
fun SearchScaffold(topBar: @Composable () -> Unit, floatingActionButton: @Composable () -> Unit, content: @Composable (PaddingValues) -> Unit) {
    Scaffold(topBar = topBar, floatingActionButton = floatingActionButton) { padding ->
        Box(Modifier.fillMaxSize().consumeWindowInsets(padding).consumeWindowInsets(PaddingValues(bottom = AddButtonRoom)).imePadding()) { content(padding) }
    }
}

/**
 * The scroll position of a list showing the hits for [query]: a new search starts at the top, as the row keys would keep
 * the old first row there and hide better hits above it. Without a new search it is kept like any list's. Where the hits
 * arrive later than the typed text (home), pass the query they belong to, not the typed one.
 */
@Composable
fun rememberSearchListState(query: String): LazyListState = rememberSaveable(query, saver = LazyListState.Saver) { LazyListState() }

/** [rememberSearchListState] for a grid. */
@Composable
fun rememberSearchGridState(query: String): LazyGridState = rememberSaveable(query, saver = LazyGridState.Saver) { LazyGridState() }

/** Centered hint shown while a list is empty, under the list's [icon] (SPEC 2). */
@Composable
fun EmptyState(text: String, padding: PaddingValues, icon: ImageVector) {
    Column(
        Modifier.fillMaxSize().padding(padding).contentWidth().padding(24.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 16.dp),
        )
    }
}

/** [EmptyState] for a search without a hit. */
@Composable
fun NothingFound(padding: PaddingValues = PaddingValues()) = EmptyState(stringResource(R.string.search_nothing_found), padding, Icons.Outlined.SearchOff)
