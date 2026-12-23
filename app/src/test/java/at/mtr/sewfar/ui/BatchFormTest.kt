package at.mtr.sewfar.ui

import android.net.Uri
import android.system.ErrnoException
import android.system.OsConstants
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import at.mtr.sewfar.data.NewFabric
import at.mtr.sewfar.data.photos.PickedPhoto
import at.mtr.sewfar.domain.FabricType
import at.mtr.sewfar.domain.NotionKind
import at.mtr.sewfar.ui.library.NewFabricDialog
import at.mtr.sewfar.ui.library.Stash
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.Currency
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** SPEC 4.4, 4.5: several gallery photos in "New fabric" and "New notion", each its own record; the form alone, with a fake gallery. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class BatchFormTest {
    /** v2, which resumes coroutines on the main thread as in the app; the old rule did it where the thumbnail was decoded, and redrew the form there. */
    @get:Rule val compose = createComposeRule()
    @get:Rule val folder = TemporaryFolder()

    /** What the gallery returns next, by number; [stage] writes that number into the prepared file. */
    private var gallery = listOf<Int>()
    private var multiple: Boolean? = null
    private val unreadable = mutableSetOf<Int>()

    /** The storage is full when this photo is prepared. */
    private var noSpaceFor = 0

    /** The photo of this number waits until completed. */
    private var gate: Pair<Int, CompletableDeferred<Unit>>? = null
    private var saved: List<Pair<NewFabric, String>>? = null
    private var single: Pair<NewFabric, String?>? = null
    private var open by mutableStateOf(true)
    private val restoration by lazy { StateRestorationTester(compose) }

    private val registry = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                multiple = contract is ActivityResultContracts.PickMultipleVisualMedia
                val uris = gallery.map { n -> uri(n) }
                dispatchResult(requestCode, if (multiple == true) uris else uris.first())
            }
        }
    }

    private fun uri(n: Int): Uri = Uri.parse("content://gallery/$n").also {
        shadowOf(ApplicationProvider.getApplicationContext<android.content.Context>().contentResolver)
            .registerInputStreamSupplier(it) { byteArrayOf(n.toByte()).inputStream() }
    }

    private suspend fun stage(photo: PickedPhoto): String {
        val resolver = ApplicationProvider.getApplicationContext<android.content.Context>().contentResolver
        val n = resolver.openInputStream(Uri.parse(photo.uri))!!.use { it.read() }
        gate?.let { (at, done) -> if (at == n) done.await() }
        check(n !in unreadable) { "Not a photo" }
        if (n == noSpaceFor) throw IOException(ErrnoException("write", OsConstants.ENOSPC))
        return File(folder.root, "$n.jpg").apply { writeText("$n") }.path
    }

    private fun show(stash: Stash = Stash.FABRICS, inPicker: Boolean = false) = restoration.setContent {
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides registry) {
            if (open) NewFabricDialog(
                stash, currency = Currency.getInstance("EUR"), today = LocalDate.of(2026, 12, 23), prepare = ::stage,
                onSave = { fabric, photo -> single = fabric to photo }, onDismiss = { open = false },
                onSaveSeveral = if (inPicker) null else ({ saved = it }),
            )
        }
    }

    private fun pick(photos: Iterable<Int>) {
        gallery = photos.toList()
        compose.onNodeWithTag("addPhoto").performScrollTo().performClick()
        compose.onNodeWithText("From gallery").performClick()
        compose.waitForIdle()
    }

    private fun choose(field: String, item: String) {
        compose.onNodeWithTag(field).performScrollTo().performClick()
        compose.onNodeWithTag(item).performScrollTo().performClick()
    }

    private fun type(tag: String, text: String) = compose.onNodeWithTag(tag).performScrollTo().performTextInput(text)

    private fun files() = folder.root.list().orEmpty().toSet()

    private val fabricHint = "Several gallery photos: each becomes its own fabric."

    @Test
    fun severalPhotosTakeOneTypeAndAnAmountEach() {
        show()
        compose.onNodeWithText(fabricHint).assertExists()
        choose("fabricTypeField", "fabricTypeItem-JERSEY")
        pick(1..3)
        compose.onNodeWithText("Add 3 fabrics").assertExists()
        compose.onNodeWithTag("fabricTypeField").assertContentDescriptionEquals("Fabric type for all 3 (optional)")
        compose.onNodeWithTag("fabricTypeField").assertTextContains("Jersey") // chosen before, stays
        compose.onNodeWithTag("addPhoto").assertDoesNotExist()
        compose.onNodeWithTag("batchNotes").assertDoesNotExist() // nothing else was typed
        // The keyboard's Next goes from amount to amount.
        type("batchAmount-0", "1,5")
        compose.onNodeWithTag("batchAmount-0").performImeAction()
        compose.onNodeWithTag("batchAmount-1").assertIsFocused()
        compose.onNodeWithTag("batchAmount-1").performImeAction()
        compose.onNodeWithTag("batchAmount-2").assertIsFocused()
        type("batchAmount-2", "x")
        compose.onNodeWithTag("dialogSave").performClick()
        assertNull(saved)
        compose.onNodeWithText("A number with at most two decimals").assertExists()
        compose.onNodeWithTag("batchRemove-2").performScrollTo().performClick()
        compose.onNodeWithText("Add 2 fabrics").assertExists()
        assertEquals(setOf("1.jpg", "2.jpg"), files())
        compose.onNodeWithTag("dialogSave").performClick()
        assertEquals(listOf(NewFabric(type = FabricType.JERSEY, amountCm = 150), NewFabric(type = FabricType.JERSEY)), saved!!.map { it.first })
        assertEquals(listOf("1.jpg", "2.jpg"), saved!!.map { File(it.second).name })
    }

    @Test
    fun onePhotoKeepsTheNormalForm() {
        show()
        pick(listOf(1))
        compose.onNodeWithText("New fabric").assertExists()
        compose.onNodeWithTag("stagedPhoto").assertExists()
        compose.onNodeWithText(fabricHint).assertDoesNotExist()
        compose.onNodeWithTag("dialogSave").performClick()
        assertEquals(File(folder.root, "1.jpg").path, single!!.second)
    }

    /** Other entries wait, even an invalid one, and come back with the last photo, which brings its amount. */
    @Test
    fun otherEntriesAreHiddenUntilOnePhotoIsLeft() {
        show()
        type("dialogText", "Dino")
        type("field-width", "x")
        type("field-amount", "7")
        compose.onNodeWithTag("colour-RED").performScrollTo().performClick()
        pick(1..2)
        compose.onNodeWithTag("batchNotes").assertTextEquals("Your other entries are not used for several photos.")
        compose.onNodeWithTag("dialogText").assertDoesNotExist()
        compose.onNodeWithTag("dialogSave").performClick()
        assertEquals(listOf(NewFabric(), NewFabric()), saved!!.map { it.first })
        type("batchAmount-1", "2")
        compose.onNodeWithTag("batchRemove-0").performClick()
        compose.onNodeWithText("New fabric").assertExists()
        compose.onNodeWithTag("stagedPhoto").assertExists()
        compose.onNodeWithTag("dialogText").assertTextEquals("Dino")
        compose.onNodeWithTag("field-amount").assertTextContains("2")
        compose.onNodeWithText("Whole numbers only").assertExists() // the width counts again
        assertEquals(setOf("2.jpg"), files())
    }

    @Test
    fun theLastPhotoWithoutAnAmountLeavesTheFormsOwn() {
        show()
        type("field-amount", "7")
        pick(1..2)
        compose.onNodeWithTag("batchRemove-1").performClick()
        compose.onNodeWithTag("field-amount").assertTextContains("7")
    }

    @Test
    fun aNotionBatchNeedsAKindAndItsUnitClearsTheAmounts() {
        show(Stash.NOTIONS)
        compose.onNodeWithText("Several gallery photos: each becomes its own notion.").assertExists()
        pick(1..2)
        compose.onNodeWithText("Add 2 notions").assertExists()
        compose.onNodeWithTag("notionKindField").assertContentDescriptionEquals("Kind for all 2")
        compose.onNodeWithTag("batchAmount-0").assertDoesNotExist()
        compose.onNodeWithTag("dialogSave").performClick()
        assertNull(saved)
        compose.onNodeWithText("Needed to save").assertExists()
        choose("notionKindField", "notionKindItem-BUTTONS")
        compose.onNodeWithText("Needed to save").assertDoesNotExist()
        type("batchAmount-0", "8")
        choose("notionKindField", "notionKindItem-ZIPPER") // the same unit
        compose.onNodeWithTag("batchAmount-0").assertTextContains("8")
        choose("notionKindField", "notionKindItem-ELASTIC")
        type("batchAmount-0", "1,5") // would be "81,5" had the 8 stayed
        compose.onNodeWithTag("dialogSave").performClick()
        assertEquals(listOf(NewFabric(notionKind = NotionKind.ELASTIC, amountCm = 150), NewFabric(notionKind = NotionKind.ELASTIC)), saved!!.map { it.first })
    }

    @Test
    fun closingABatchAsksFirst() {
        show()
        pick(1..3)
        compose.onNodeWithTag("dialogCancel").performClick()
        compose.onNodeWithText("Discard 3 fabrics?").assertExists()
        compose.onNodeWithText("Nothing has been saved yet.").assertExists()
        compose.onNodeWithText("Keep editing").performClick()
        compose.onNodeWithText("Discard 3 fabrics?").assertDoesNotExist()
        compose.onAllNodesWithTag("stagedPhoto").assertCountEquals(3)
        Espresso.pressBack()
        compose.onNodeWithTag("discardBatch").performClick()
        compose.waitForIdle()
        assertTrue(!open && saved == null)
        assertEquals(emptySet<String>(), files())
    }

    @Test
    fun discardingStopsThePreparing() {
        gate = 2 to CompletableDeferred()
        show()
        pick(1..3)
        compose.onNodeWithTag("batchNotes").assertTextEquals("Preparing photo 2 of 3")
        compose.onNodeWithTag("dialogSave").assertIsNotEnabled()
        compose.onNodeWithTag("dialogCancel").performClick()
        compose.onNodeWithTag("discardBatch").performClick()
        gate!!.second.complete(Unit)
        compose.waitForIdle()
        assertEquals(emptySet<String>(), files())
    }

    /** SPEC 2: rotating keeps photos, amounts and progress; the photo it interrupted is prepared again. */
    @Test
    fun rotatingWhilePreparingKeepsEverything() {
        gate = 3 to CompletableDeferred()
        show()
        pick(1..4)
        type("batchAmount-1", "2,5")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("batchNotes").assertTextEquals("Preparing photo 3 of 4")
        compose.onNodeWithTag("batchAmount-1").assertTextContains("2,5")
        gate!!.second.complete(Unit)
        compose.waitForIdle()
        compose.onNodeWithTag("batchNotes").assertDoesNotExist()
        compose.onNodeWithTag("dialogSave").performClick()
        assertEquals(listOf("1.jpg", "2.jpg", "3.jpg", "4.jpg"), saved!!.map { File(it.second).name })
        assertEquals(listOf(null, 250, null, null), saved!!.map { it.first.amountCm })
    }

    /** Like after the app was killed: one prepared photo is gone from the cache, one still waiting can't be read any more. */
    @Test
    fun photosLostWithTheProcessCountAsFailed() {
        gate = 4 to CompletableDeferred()
        show()
        pick(1..4)
        File(folder.root, "1.jpg").delete()
        unreadable += 4
        gate = null
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        compose.onNodeWithTag("batchNotes").assertTextEquals("2 photos could not be added")
        compose.onNodeWithText("Add 2 fabrics").assertExists()
    }

    @Test
    fun unreadablePhotosAreSkipped() {
        unreadable += listOf(2)
        show()
        pick(1..3)
        compose.onNodeWithTag("batchNotes").assertTextEquals("1 photo could not be added")
        compose.onNodeWithText("Add 2 fabrics").assertExists()
        compose.onNodeWithTag("dialogSave").assertIsEnabled()
    }

    @Test
    fun aFullStorageWhilePreparingIsNamed() {
        noSpaceFor = 3
        show()
        pick(1..3)
        compose.onNodeWithTag("batchNotes").assertTextEquals("1 photo could not be added\nNot enough storage space. Free some up and try again.")
    }

    /** With one readable photo, or none, the normal form says what happened. */
    @Test
    fun aBatchThatFailsFallsBackToTheNormalForm() {
        unreadable += listOf(1, 2, 3)
        show()
        pick(1..3)
        compose.onNodeWithText("New fabric").assertExists()
        compose.onNodeWithTag("batchNotes").assertTextEquals("3 photos could not be added")
        compose.onNodeWithText(fabricHint).assertExists()
        pick(3..4)
        compose.onNodeWithTag("batchNotes").assertTextEquals("1 photo could not be added")
        compose.onNodeWithTag("stagedPhoto").assertExists()
        compose.onNodeWithTag("dialogSave").performClick()
        assertEquals(File(folder.root, "4.jpg").path, single!!.second)
        // One good photo picked next: the message was about the ones before.
        compose.onNodeWithTag("removeStagedPhoto").performClick()
        compose.onNodeWithTag("batchNotes").assertExists()
        pick(listOf(5))
        compose.onNodeWithTag("stagedPhoto").assertExists()
        compose.onNodeWithTag("batchNotes").assertDoesNotExist()
    }

    @Test
    fun removingTheMiddlePhotoKeepsTheOtherAmounts() {
        show()
        pick(1..3)
        for (i in 0..2) type("batchAmount-$i", "${i + 1}")
        compose.onNodeWithTag("batchRemove-1").performScrollTo().performClick()
        compose.onNodeWithTag("batchAmount-0").assertTextContains("1")
        compose.onNodeWithTag("batchAmount-1").assertTextContains("3")
        compose.onNodeWithTag("dialogSave").performClick()
        assertEquals(listOf("1.jpg" to 100, "3.jpg" to 300), saved!!.map { File(it.second).name to it.first.amountCm })
    }

    /** The old file chooser ignores the limit. */
    @Test
    fun onlyThirtyAreTaken() {
        show()
        pick(1..31)
        compose.onNodeWithText("Add 30 fabrics").assertExists()
        compose.onNodeWithTag("batchNotes").assertTextEquals("Only the first 30 were taken.")
        assertEquals(30, files().size)
        assertTrue("31.jpg" !in files())
    }

    @Test
    fun aProjectsPickerStaysSingle() {
        show(inPicker = true)
        compose.onNodeWithText(fabricHint).assertDoesNotExist()
        pick(1..2)
        assertEquals(false, multiple)
        compose.onNodeWithText("New fabric").assertExists()
        compose.onAllNodesWithTag("stagedPhoto").assertCountEquals(1)
    }

    @Test
    @Config(qualifiers = "de")
    fun germanTexts() {
        gate = 2 to CompletableDeferred()
        unreadable += 3
        show(Stash.NOTIONS)
        compose.onNodeWithText("Mehrere Fotos aus der Galerie: Jedes wird eine eigene Kurzware.").assertExists()
        compose.onNodeWithTag("colour-RED").performScrollTo().performClick()
        gallery = (1..4).toList()
        compose.onNodeWithTag("addPhoto").performScrollTo().performClick()
        compose.onNodeWithText("Aus Galerie").performClick()
        compose.onNodeWithTag("batchNotes").assertTextEquals("Foto 2 von 4 wird vorbereitet\nDeine anderen Angaben gelten nicht für mehrere Fotos.")
        gate!!.second.complete(Unit)
        compose.waitForIdle()
        compose.onNodeWithText("3 Kurzwaren hinzufügen").assertExists()
        compose.onNodeWithTag("notionKindField").assertContentDescriptionEquals("Art für alle 3")
        compose.onNodeWithTag("batchNotes").assertTextEquals("1 Foto konnte nicht hinzugefügt werden\nDeine anderen Angaben gelten nicht für mehrere Fotos.")
        compose.onNodeWithTag("dialogCancel").performClick()
        compose.onNodeWithText("3 Kurzwaren verwerfen?").assertExists()
    }
}
