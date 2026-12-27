package at.mtr.sewfar.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import at.mtr.sewfar.R
import at.mtr.sewfar.ui.common.contentWidth
import at.mtr.sewfar.ui.common.SectionHeader
import at.mtr.sewfar.ui.common.currencyOf
import at.mtr.sewfar.ui.common.currentLocale
import androidx.compose.ui.platform.LocalResources
import at.mtr.sewfar.ui.common.LocalUnits
import at.mtr.sewfar.ui.common.formatLength
import at.mtr.sewfar.ui.common.formatMoney

/**
 * The Sewing room overview (SPEC 2): the record types in groups, each a row with one line below its name; a tap opens
 * its list. No "+" and no search here.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SewingRoomScreen(viewModel: LibraryViewModel, onBack: () -> Unit, onOpenList: (LibraryTab) -> Unit) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    val purchases by viewModel.purchases.collectAsStateWithLifecycle()
    val fabrics by viewModel.fabrics.collectAsStateWithLifecycle()
    val currencyCode by viewModel.currency.collectAsStateWithLifecycle()
    val none = stringResource(R.string.room_none_yet)
    val year = viewModel.today().year

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.library_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back)) }
                },
            )
        },
    ) { padding ->
        // Nothing until the data is there, so no "None yet" flashes up.
        val lists = items ?: return@Scaffold
        val expenses = purchases ?: return@Scaffold
        val (stash, notions) = (fabrics ?: return@Scaffold).partition { it.fabric.fabric.notionKind == null }
        val machines = lists.getValue(LibraryTab.MACHINES)
        val settings = machines.sumOf { it.settingCount }
        val yearSum = expenses.filter { it.boughtOn.year == year }.sumOf { it.priceCents }
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).contentWidth().padding(bottom = 16.dp)) {
            SectionHeader(stringResource(R.string.room_material))
            RoomRow(LibraryTab.PATTERNS, lists.getValue(LibraryTab.PATTERNS).size.takeIf { it > 0 }
                ?.let { pluralStringResource(R.plurals.pattern_count, it, it) } ?: none, onOpenList)
            // The fabrics not used up and the metres or yards left of them; no length while none has an amount (SPEC 2).
            val onShelf = stash.filterNot { it.fabric.usedUp }
            val leftCm = onShelf.mapNotNull { it.fabric.remainingCm }.takeIf { it.isNotEmpty() }?.sum()
            val fabricLine = if (stash.isEmpty()) none else pluralStringResource(R.plurals.fabric_count, onShelf.size, onShelf.size) +
                (leftCm?.let { " · " + formatLength(LocalResources.current, it, LocalUnits.current) } ?: "")
            RoomRow(LibraryTab.FABRICS, fabricLine, onOpenList)
            val unused = notions.count { !it.fabric.usedUp }
            RoomRow(LibraryTab.NOTIONS, if (notions.isEmpty()) none else pluralStringResource(R.plurals.notion_count, unused, unused), onOpenList)
            SectionHeader(stringResource(R.string.room_people_machines))
            RoomRow(LibraryTab.PEOPLE, lists.getValue(LibraryTab.PEOPLE).size.takeIf { it > 0 }
                ?.let { pluralStringResource(R.plurals.person_count, it, it) } ?: none, onOpenList)
            val count = machines.size
            val machineLine = if (count == 0) none else pluralStringResource(R.plurals.machine_count, count, count) +
                (if (settings > 0) " · " + pluralStringResource(R.plurals.machine_setup_count, settings, settings) else "")
            RoomRow(LibraryTab.MACHINES, machineLine, onOpenList)
            SectionHeader(stringResource(R.string.room_costs))
            val expenseLine = if (expenses.isEmpty()) none
                else stringResource(R.string.room_year_sum, year, formatMoney(yearSum, currencyOf(currencyCode), currentLocale))
            RoomRow(LibraryTab.PURCHASES, expenseLine, onOpenList)
        }
    }
}

@Composable
private fun RoomRow(tab: LibraryTab, line: String, onOpen: (LibraryTab) -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(tab.title)) },
        supportingContent = { Text(line) },
        leadingContent = {
            Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                Icon(tab.icon, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        },
        modifier = Modifier.clickable { onOpen(tab) }.testTag("room-$tab"),
    )
}
