package at.mtr.sewfar.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performTextReplacement
import at.mtr.sewfar.domain.GarmentType
import at.mtr.sewfar.data.NewPattern
import at.mtr.sewfar.data.NewFabric
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import at.mtr.sewfar.MainActivity
import at.mtr.sewfar.SewFarApp
import at.mtr.sewfar.domain.FabricColour
import at.mtr.sewfar.domain.FabricMaterial
import at.mtr.sewfar.domain.FabricPattern
import at.mtr.sewfar.domain.FabricType
import at.mtr.sewfar.domain.NotionKind
import at.mtr.sewfar.ui.library.FabricViewModel
import at.mtr.sewfar.domain.ProjectStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SPEC 3.2, 4.4: fabrics from the stash on a project, the amount used and what is left; the stash list. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class FabricFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val c get() = (compose.activity.application as SewFarApp).container

    private fun waitFor(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun aFabricCreatedOnAProjectShowsWhatIsLeftOnceTheProjectIsDone() {
        compose.onNodeWithTag("newProject").performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Dress")
        compose.onNodeWithTag("dialogSave").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("status-DONE").fetchSemanticsNodes().isNotEmpty() }

        compose.onNodeWithTag("addFabric").performScrollTo().performClick()
        compose.onNodeWithTag("pickerSearch").performTextInput("Linen")
        compose.onNodeWithText("Create “Linen”").performClick()
        compose.onNodeWithTag("dialogText").assertTextEquals("Linen") // New fabric dialog with the name filled in
        compose.onNodeWithTag("field-amount").performTextInput("3")
        compose.onNodeWithTag("field-width").performTextInput("140")
        // "+ Price" opens the "Bought" form on top of this one; its Save returns here (SPEC 4.4).
        compose.onNodeWithTag("add-price").performScrollTo().performClick()
        compose.onNodeWithTag("purchasePrice").performTextInput("12,5")
        compose.onNodeWithTag("field-shop").performTextInput("Market")
        compose.activityRule.scenario.recreate() // rotating keeps "Bought" on top of the form, with what was typed
        waitFor("Market")
        // Back from the date the cursor must not jump to the price (SPEC 2).
        compose.onNodeWithTag("boughtDate").performScrollTo().performClick()
        compose.assertNoDayAfterToday()
        compose.onNodeWithText("OK").performClick()
        compose.onNodeWithTag("purchasePrice").assertIsNotFocused()
        compose.onTopDialog("dialogSave").performClick()
        compose.onNodeWithText("Market", substring = true).performScrollTo().assertExists()
        compose.onNodeWithTag("dialogText").assertTextEquals("Linen") // the form kept what was typed
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("Add amount") // linked, the project stays open
        compose.onNodeWithTag("field-used").assertDoesNotExist() // one just created doesn't ask for the amount

        compose.onNodeWithText("Add amount").performScrollTo().performClick()
        compose.onNodeWithText("Leaves 3 m").assertExists() // the hint follows the typing
        compose.onNodeWithTag("field-used").performTextInput("4")
        compose.onNodeWithText("1 m too little").assertExists()
        compose.activityRule.scenario.recreate() // rotating keeps the amount dialog and what was typed (SPEC 2)
        waitFor("1 m too little")
        compose.onNodeWithTag("field-used").performTextClearance()
        compose.onNodeWithTag("field-used").performTextInput("1,2")
        compose.onNodeWithText("Leaves 1.8 m").assertExists()
        compose.onNodeWithContentDescription("Planned").assertExists() // the field's label
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("1.2 m planned")
        compose.onNodeWithText("m left", substring = true).assertDoesNotExist()

        compose.onNodeWithTag("status-DONE").performScrollTo().performClick()
        waitFor("1.2 m used · 1.8 m left")
        compose.onNodeWithText("1.2 m used · 1.8 m left").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Used").assertExists()
        compose.onNodeWithTag("openFabric").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("amount")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("1.8 m left").assertExists()
        compose.onNodeWithText("of 3 m", substring = true).assertDoesNotExist()
        compose.onNodeWithText("140 cm").assertExists() // the width is a detail of its own
        waitFor("Done · 1.2 m") // loaded apart from the fabric
        compose.onNodeWithText("Done · 1.2 m").performScrollTo().assertExists() // Used in, with the amount
        val purchase = runBlocking { c.purchases.observeAll().first().single() }
        assertEquals(listOf("Linen", 1250L, "Market"), listOf(purchase.name, purchase.priceCents, purchase.shop))
    }

    private fun usedOf(project: String) = runBlocking { c.projects.observeFabrics(project).first().map { it.usedCm } }

    private fun waitForDialog() = compose.waitUntil(5_000) { compose.onAllNodesWithTag("field-used").fetchSemanticsNodes().isNotEmpty() }

    /** SPEC 3.2: a pick links and then asks for the amount, also on a Done project; no way of closing removes the link. */
    @Test
    fun pickingAFabricAsksForTheAmountUsed() {
        val (project, linen, dino) = runBlocking {
            Triple(c.projects.create("Shirt"), c.fabrics.create(NewFabric("Linen", amountCm = 300)), c.fabrics.create(NewFabric("Dino")))
        }
        waitFor("Shirt")
        compose.onNodeWithText("Shirt").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("addFabric").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("status-DONE").performClick()
        fun pick(id: String) {
            compose.onNodeWithTag("addFabric").performScrollTo().performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("pick-$id").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("pick-$id").performClick()
            waitForDialog()
        }

        // Linked at the pick; Skip drops what was typed, also after rotating.
        pick(linen)
        assertEquals(listOf(null), usedOf(project))
        compose.onNodeWithTag("field-used").assertIsFocused()
        compose.onNodeWithText("Cancel").assertDoesNotExist()
        compose.onNodeWithTag("openFabric").assertDoesNotExist()
        compose.onNodeWithTag("field-used").performTextInput("1,2")
        compose.activityRule.scenario.recreate()
        waitFor("Leaves 1.8 m")
        compose.onNodeWithTag("field-used").assertTextContains("1,2")
        compose.onNodeWithText("Skip").performClick()
        compose.onNodeWithTag("field-used").assertDoesNotExist()
        compose.onNodeWithText("Add amount").assertExists()
        assertEquals(listOf(null), usedOf(project))

        // A later tap opens the same dialog with Cancel and "Open fabric".
        compose.onNodeWithText("Add amount").performScrollTo().performClick()
        compose.onNodeWithText("Open fabric").assertExists()
        compose.onNodeWithText("Skip").assertDoesNotExist()
        compose.onNodeWithText("Cancel").performClick()

        // Without a stock amount there is no hint; Back does nothing while the amount is invalid, only closes
        // when empty, and saves a valid one.
        pick(dino)
        compose.onNodeWithText("Leaves", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("field-used").performTextInput("1.234")
        compose.waitForIdle()
        Espresso.pressBack()
        compose.onNodeWithTag("field-used").assertTextContains("1.234")
        compose.onNodeWithTag("field-used").performTextClearance()
        compose.waitForIdle()
        Espresso.pressBack()
        compose.onNodeWithTag("field-used").assertDoesNotExist()
        assertEquals(listOf(null, null), usedOf(project))
        runBlocking { c.projects.removeFabric(c.projects.observeFabrics(project).first().single { it.fabricId == dino }.linkId) }
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Dino")).fetchSemanticsNodes().isEmpty() }
        pick(dino)
        compose.onNodeWithTag("field-used").performTextInput("0.5")
        compose.waitForIdle() // Espresso doesn't wait for the typed text to reach the dialog
        Espresso.pressBack()
        waitFor("0.5 m used")

        // Re-added within the Undo window, it comes back with its old amount, which Skip keeps.
        runBlocking { c.projects.removeFabric(c.projects.observeFabrics(project).first().single { it.fabricId == dino }.linkId) }
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Dino")).fetchSemanticsNodes().isEmpty() }
        pick(dino)
        compose.onNodeWithTag("field-used").assertTextContains("0.5")
        compose.onNodeWithText("Skip").performClick()
        waitFor("0.5 m used")
        assertEquals(listOf(null, 50), usedOf(project))
    }

    /** SPEC 4.4: a tap on the amount asks one question, what is left now; width and plans show on their own. */
    @Test
    fun aTapOnTheAmountAsksWhatIsLeft() {
        val id = runBlocking {
            val id = c.fabrics.create(NewFabric("Linen", amountCm = 300))
            for ((cm, status) in listOf(120 to ProjectStatus.DONE, 100 to ProjectStatus.PLANNED)) {
                val project = c.projects.create("Dress")
                c.projects.addFabric(project, id)
                c.projects.setFabricUsed(c.projects.observeFabrics(project).first().single().linkId, cm)
                c.projects.setStatus(project, status)
            }
            id
        }
        fun stored() = runBlocking { c.fabrics.observe(id).first()!!.let { it.remainingCm to it.fabric.widthCm } }
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("FABRICS")
        waitFor("1.8 m left")
        compose.onNodeWithText("Linen").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("amount").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("1 m planned").assertExists()
        compose.onNodeWithTag("amount").performClick()
        compose.onNodeWithText("How much is left now?").assertExists()
        compose.onNodeWithTag("field-width").assertDoesNotExist()
        compose.onNodeWithTag("field-amount").assertIsFocused()
        compose.onNodeWithTag("field-amount").assertTextContains("1.8")
        compose.onNodeWithTag("field-amount").performTextReplacement("3,55")
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("3.55 m left")
        compose.onNodeWithTag("add-width").performScrollTo().performClick()
        compose.onNodeWithTag("field-width").performTextInput("150")
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("150 cm")
        assertEquals(355 to 150, stored())
        // ✎ asks it too. Emptied: not known, and "+ Amount" asks the same question.
        compose.onNodeWithTag("edit-amount").assertContentDescriptionEquals("Edit")
        compose.onNodeWithTag("edit-amount").performScrollTo().performClick()
        compose.onNodeWithTag("field-amount").performTextClearance()
        compose.onNodeWithTag("dialogSave").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("add-amount").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("add-amount").performScrollTo().performClick()
        compose.onNodeWithText("How much is left now?").assertExists()
        compose.onNodeWithTag("field-amount").performTextInput("2")
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("2 m left")
        assertEquals(200 to 150, stored())
    }

    /** SPEC 2: the delete question says that used fabric stays used; not while it is only planned. */
    @Test
    fun theDeleteQuestionSaysThatUsedFabricStaysUsed() {
        val note = "Fabric and notions it used stay used."
        val fabric = runBlocking {
            val project = c.projects.create("Dress")
            c.fabrics.create(NewFabric("Linen", amountCm = 300)).also {
                c.projects.addFabric(project, it)
                c.projects.setFabricUsed(c.projects.observeFabrics(project).first().single().linkId, 120)
            }
        }
        waitFor("Dress")
        compose.onNodeWithText("Dress").performClick()
        waitFor("1.2 m planned")
        compose.onNodeWithTag("delete").performClick()
        compose.onNodeWithText("Delete “Dress”?").assertExists()
        compose.onNodeWithText(note).assertDoesNotExist()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithTag("status-IN_PROGRESS").performClick()
        waitFor("1.2 m used")
        compose.onNodeWithTag("delete").performClick()
        compose.onNodeWithText(note).assertExists()
        compose.onNodeWithTag("confirmDelete").performClick()
        compose.waitUntil(5_000) { runBlocking { c.projects.observeAll().first().isEmpty() } }
        assertEquals(180, runBlocking { c.fabrics.observe(fabric).first()!!.remainingCm })
    }

    /** SPEC 4.3, 4.4: price, where bought and date on the fabric's expense; the expense links back; "Remove price" with Undo. */
    @Test
    fun aPriceIsTheFabricsExpenseAndCanBeRemoved() {
        runBlocking { c.fabrics.create(NewFabric("Jersey", amountCm = 200)) }
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("FABRICS")
        waitFor("Jersey")
        compose.onNodeWithText("Jersey").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("add-price")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("add-price").performScrollTo().performClick()
        compose.onNodeWithTag("dialogSave").performClick() // the price is required
        compose.onNodeWithText("Needed to save").assertExists()
        Espresso.pressBack() // unchanged, so back closes it (SPEC 2)
        compose.onNodeWithTag("dialogSave").assertDoesNotExist()
        compose.onNodeWithTag("add-price").performScrollTo().performClick()
        compose.onNodeWithTag("purchasePrice").assertIsFocused()
        compose.onNodeWithTag("purchasePrice").performTextInput("18,50")
        compose.onNodeWithTag("field-shop").performTextInput("Stoffkiste")
        compose.onNodeWithTag("removePrice").assertDoesNotExist()
        compose.onNodeWithTag("dialogSave").performClick()
        waitFor("18.50 · Stoffkiste")
        val purchase = runBlocking { c.purchases.observeAll().first().single() }
        assertEquals(listOf("Jersey", 1850L, "Stoffkiste"), listOf(purchase.name, purchase.priceCents, purchase.shop))

        compose.onNodeWithTag("edit-bought").performScrollTo().performClick()
        compose.onNodeWithTag("removePrice").performScrollTo().performClick()
        waitFor("Price removed")
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("add-price")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Undo").performClick()
        waitFor("18.50 · Stoffkiste")
    }

    /** SPEC 2: a picker finds a record by the same words as its list, also those its row doesn't show. */
    @Test
    fun pickersFindARecordByItsWordsButNotByWhatIsLeft() {
        runBlocking {
            c.fabrics.create(NewFabric("Dino", FabricType.JERSEY, composition = "95 % cotton", amountCm = 150))
            c.fabrics.create(NewFabric("Stars", FabricType.WOVEN, FabricMaterial.LINEN))
            c.patterns.create(NewPattern("Raglan", GarmentType.T_SHIRT, designer = "Ottobre"))
            c.machines.createSetup(c.machines.create("Juki"), "Hem")
            c.projects.create("Shirt")
        }
        waitFor("Shirt")
        compose.onNodeWithText("Shirt").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("addFabric").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("addFabric").performScrollTo().performClick()
        waitFor("1.5 m left")
        compose.onNodeWithTag("pickerSearch").performTextInput("le") // e.g. for "Leinen"
        compose.onNodeWithText("Dino").assertDoesNotExist()
        compose.onNodeWithTag("pickerSearch").performTextReplacement("jersey")
        compose.onNodeWithText("Dino").assertExists()
        compose.onNodeWithText("Stars").assertDoesNotExist()
        compose.onNodeWithTag("pickerSearch").performTextReplacement("cotton")
        compose.onNodeWithText("Dino").assertExists()
        compose.onNodeWithTag("pickerSearch").performTextReplacement("linen") // the material
        compose.onNodeWithText("Stars").assertExists()
        compose.onNodeWithText("Dino").assertDoesNotExist()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithTag("addPattern").performScrollTo().performClick()
        compose.onNodeWithTag("pickerSearch").performTextInput("t-shirt")
        compose.onNodeWithText("Raglan").assertExists()
        compose.onNodeWithTag("pickerSearch").performTextReplacement("ottobre")
        compose.onNodeWithText("Raglan").assertExists()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithTag("addSetup").performScrollTo().performClick()
        compose.onNodeWithTag("pickerSearch").performTextInput("juki")
        compose.onNodeWithText("Hem").assertExists()
    }

    @Test
    fun aFabricsExpenseOpensTheFabric() {
        runBlocking {
            val id = c.fabrics.create(NewFabric("Linen", amountCm = 150))
            c.fabrics.setBought(id, "Linen", 990, "Market", c.time.today())
        }
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("PURCHASES")
        waitFor("Linen")
        compose.onNodeWithText("Linen").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("purchaseFabric")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Market").performScrollTo().assertExists() // Where bought
        compose.onNodeWithTag("purchaseFabric").performScrollTo().performClick()
        waitFor("1.5 m left")
    }

    @Test
    fun theStashListsNewestFirstWithUsedUpFabricsFolded() {
        runBlocking {
            val rest = c.fabrics.create(NewFabric("Old rest", amountCm = 100))
            c.fabrics.edit(rest) { it.copy(type = FabricType.JERSEY) }
            val project = c.projects.create("Shirt")
            c.projects.addFabric(project, rest)
            c.projects.setFabricUsed(c.projects.observeFabrics(project).first().single().linkId, 100)
            c.projects.setStatus(project, ProjectStatus.DONE)
            c.fabrics.edit(c.fabrics.create(NewFabric("Blue linen"))) { it.copy(type = FabricType.WOVEN) }
        }
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("FABRICS")
        waitFor("Blue linen")
        compose.onNodeWithText("Old rest").assertDoesNotExist() // used up: folded away
        compose.onNodeWithText("Used up (1)").performClick()
        waitFor("Old rest")
        compose.onNodeWithText("0 m left · Jersey").assertExists()
        compose.onNodeWithTag("filter-type").performClick()
        compose.onNodeWithTag("filterItem-WOVEN").performClick()
        compose.onNodeWithText("Old rest").assertDoesNotExist()
        compose.onNodeWithText("Blue linen").assertExists()

        // "+" creates a fabric and opens its page; without a name it is shown by its type (SPEC 4.4).
        compose.onNodeWithTag("add").performClick()
        compose.onNodeWithTag("dialogSave").performClick()
        compose.onNodeWithText("Needed to save: a photo, a type, a material or a name").assertExists() // nothing to recognise it by yet
        compose.onNodeWithTag("fabricTypeField").performClick()
        compose.onNodeWithTag("fabricTypeItem-FLEECE").performScrollTo().performClick()
        // Colours and pattern by tap in the form; a second colour is added, a second tap on a pattern clears (SPEC 4.4).
        compose.onNodeWithTag("colour-RED").performScrollTo().performClick()
        compose.onNodeWithTag("colour-BLUE").performScrollTo().performClick()
        compose.onNodeWithTag("pattern-DOTS").performScrollTo().performClick()
        compose.onNodeWithTag("pattern-DOTS").performClick()
        compose.onNodeWithTag("pattern-STRIPES").performScrollTo().performClick()
        compose.onNodeWithTag("dialogSave").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("add-amount")).fetchSemanticsNodes().isNotEmpty() }
        waitFor("Fleece · Red/Blue · Stripes") // the page title (its label)
        assertEquals(3, runBlocking { c.fabrics.observeAll().first().size })
    }

    /** SPEC 4.4: an unnamed fabric is shown as type · material · colour · pattern (plain left out); colour and pattern filter. */
    @Test
    fun unnamedFabricsShowTheirLabelAndFilterByColour() {
        runBlocking {
            c.fabrics.edit(c.fabrics.create(NewFabric(type = FabricType.JERSEY))) { it.copy(colour = FabricColour.BLUE.name, print = FabricPattern.STRIPES.name) }
            c.fabrics.edit(c.fabrics.create(NewFabric(material = FabricMaterial.LINEN))) { it.copy(colour = FabricColour.RED.name, print = FabricPattern.PLAIN.name) }
        }
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("FABRICS")
        waitFor("Jersey · Blue · Stripes")
        compose.onNodeWithText("Linen · Red").assertExists()
        compose.onNodeWithTag("filter-colour").performClick()
        compose.onNodeWithTag("filterItem-RED").performClick()
        compose.onNodeWithText("Jersey · Blue · Stripes").assertDoesNotExist()
        compose.onNodeWithTag("filter-colour").performClick()
        compose.onNodeWithTag("filterItem-all").performClick()
        waitFor("Jersey · Blue · Stripes")
    }

    /** SPEC 2, 4.4: any number of colours in "New fabric", in the order tapped, also after rotating; the expense gets the label. */
    @Test
    fun aNewFabricTakesSeveralColours() {
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("FABRICS")
        compose.onNodeWithTag("add").performClick()
        compose.onNodeWithTag("fabricTypeField").performClick()
        compose.onNodeWithTag("fabricTypeItem-JERSEY").performScrollTo().performClick()
        for (c in listOf("RED", "BLUE", "GREEN", "WHITE", "GREEN")) compose.onNodeWithTag("colour-$c").performScrollTo().performClick()
        compose.activityRule.scenario.recreate()
        waitFor("Jersey · Red/Blue/White") // the label, as the name's placeholder
        // TalkBack says of each swatch whether it is ticked.
        for (c in FabricColour.entries) compose.onNodeWithTag("colour-$c").run {
            if (c in setOf(FabricColour.RED, FabricColour.BLUE, FabricColour.WHITE)) assertIsOn() else assertIsOff()
        }
        compose.onNodeWithTag("colour-RED").performScrollTo().performClick()
        compose.onNodeWithTag("colour-RED").performClick() // now it comes last
        compose.onNodeWithTag("add-price").performScrollTo().performClick()
        compose.onNodeWithTag("purchasePrice").performTextInput("10")
        compose.onTopDialog("dialogSave").performClick()
        compose.onNodeWithTag("dialogSave").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("add-amount").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("BLUE,WHITE,RED", runBlocking { c.fabrics.observeAll().first().single().fabric.colour })
        assertEquals("Jersey · Blue/White/Red", runBlocking { c.purchases.observeAll().first().single().name })
    }

    /** SPEC 2, 4.4: on the page each tap is saved and the dialog stays open until Done; the last colour can go too. */
    @Test
    fun coloursOnThePageAreSavedTapByTap() {
        val id = runBlocking { c.fabrics.create(NewFabric("Dino", colour = "BLUE")) }
        fun stored() = runBlocking { c.fabrics.observe(id).first()!!.fabric.colour }
        fun tap(colour: String, expected: String) {
            compose.onNodeWithTag("colour-$colour").performClick()
            compose.waitUntil(5_000) { stored() == expected }
        }
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("FABRICS")
        waitFor("Dino")
        compose.onNodeWithText("Dino").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("edit-colour").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("edit-colour").performScrollTo().performClick()
        compose.onNodeWithText("Which colours?").assertExists()
        tap("WHITE", "BLUE,WHITE")
        tap("RED", "BLUE,WHITE,RED")
        waitFor("Blue/White/Red")
        compose.onNodeWithTag("colour-WHITE").assertIsOn()
        tap("BLUE", "WHITE,RED")
        tap("WHITE", "RED")
        tap("RED", "")
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("add-colour").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("colour-RED").assertIsOff()
        tap("GREEN", "GREEN")
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithTag("colour-GREEN").assertDoesNotExist()
        // Undo of a deletion brings the colours back as they were.
        runBlocking {
            c.fabrics.edit(id) { it.copy(colour = "GREEN,WHITE") }
            c.undo(c.fabrics.delete(id)!!)
        }
        assertEquals("GREEN,WHITE", stored())
    }

    /** SPEC 2: quick taps are stored one after the other, in the order tapped. */
    @Test
    fun quickTapsKeepTheirOrder() {
        val taps = FabricColour.entries.shuffled(java.util.Random(1))
        val ids = runBlocking { List(20) { c.fabrics.create(NewFabric("$it")) } }
        val pages = ids.map { FabricViewModel(c, it) }
        compose.runOnUiThread { pages.forEach { page -> taps.forEach(page::tapColour) } }
        val wanted = taps.joinToString(",") { it.name }
        fun stored() = runBlocking { c.fabrics.observeAll().first().map { it.fabric.colour } }
        runCatching { compose.waitUntil(5_000) { stored().all { it.length == wanted.length } } }
        assertEquals(List(20) { wanted }, stored())
    }

    /** SPEC 4.4: on the page, type from its menu, colour from the swatches and pattern build the label; colour can be removed. */
    @Test
    fun typeColourAndPatternOnThePageMakeTheLabel() {
        runBlocking { c.fabrics.create(NewFabric(amountCm = 200)) }
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("FABRICS")
        waitFor("2 m left")
        compose.onNodeWithText("2 m left").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("add-fabricType")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("add-fabricType").performScrollTo().performClick()
        compose.onNodeWithTag("fabricTypeItem-SWEAT").performScrollTo().performClick()
        waitFor("Sweat") // each saved value moves the chips, so a tap before that can miss
        compose.onNodeWithTag("add-colour").performScrollTo().performClick()
        compose.onNodeWithTag("colour-GREEN").performClick()
        waitFor("Sweat · Green")
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithTag("add-pattern").performScrollTo().performClick()
        compose.onNodeWithTag("type-DOTS").performClick()
        waitFor("Sweat · Green · Dots") // the page title
        compose.onNodeWithTag("edit-colour").performScrollTo().performClick()
        compose.onNodeWithTag("colour-GREEN").performClick() // a tap on the chosen colour clears it (SPEC 2)
        waitFor("Sweat · Dots")
        compose.onNodeWithText("Done").performClick()
        // A typed value opens with the cursor in its field (SPEC 2).
        compose.onNodeWithTag("add-weight").performScrollTo().performClick()
        compose.onNodeWithTag("field-weight").assertIsFocused()
        compose.onNodeWithTag("field-weight").performTextInput("180")
        compose.onNodeWithTag("field-weight").performImeAction() // Done saves (SPEC 2)
        waitFor("180 g/m²")
    }

    /** SPEC 2, 4.4: type and material in "New fabric": each alone is enough to save, a second tap clears, rotating keeps them. */
    @Test
    fun aNewFabricTakesTypeAndMaterial() {
        fun pick(field: String, item: String) {
            compose.onNodeWithTag(field).performScrollTo().performClick()
            compose.onNodeWithTag(item).performScrollTo().performClick()
        }
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("FABRICS")
        compose.onNodeWithTag("add").performClick()
        // TalkBack: both fields only say "Choose", so each has its label.
        compose.onNodeWithTag("fabricTypeField").assertContentDescriptionEquals("Fabric type")
        compose.onNodeWithTag("materialField").assertContentDescriptionEquals("Material")
        compose.onNodeWithTag("dialogSave").performClick()
        val needed = "Needed to save: a photo, a type, a material or a name"
        compose.onNodeWithText(needed).assertExists()
        pick("materialField", "materialItem-LINEN")
        compose.onNodeWithText(needed).assertDoesNotExist()
        compose.onNodeWithTag("materialField").performClick()
        compose.onNodeWithTag("materialItem-LINEN").assertIsSelected()
        compose.onNodeWithTag("materialItem-COTTON").assertIsNotSelected()
        compose.onNodeWithTag("materialItem-LINEN").performClick()
        compose.onNodeWithText(needed).assertExists() // cleared again
        pick("fabricTypeField", "fabricTypeItem-WOVEN")
        pick("fabricTypeField", "fabricTypeItem-WOVEN")
        compose.onNodeWithText(needed).assertExists()

        pick("fabricTypeField", "fabricTypeItem-JERSEY")
        pick("materialField", "materialItem-COTTON")
        compose.activityRule.scenario.recreate()
        waitFor("Jersey · Cotton") // the label, as the name's placeholder
        compose.onNodeWithTag("fabricTypeField").assertTextContains("Jersey")
        compose.onNodeWithTag("materialField").assertTextContains("Cotton")
        compose.onNodeWithTag("add-price").performScrollTo().performClick()
        compose.onNodeWithTag("purchasePrice").performTextInput("10")
        compose.onTopDialog("dialogSave").performClick()
        compose.onNodeWithTag("dialogSave").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("add-amount").fetchSemanticsNodes().isNotEmpty() }
        val fabric = runBlocking { c.fabrics.observeAll().first().single().fabric }
        assertEquals(FabricType.JERSEY to FabricMaterial.COTTON, fabric.type to fabric.material)
        assertEquals("Jersey · Cotton", runBlocking { c.purchases.observeAll().first().single().name })
    }

    /** SPEC 4.4: on the page each is a row once set and an "Add details" chip while empty; a tap on the ticked one clears it. */
    @Test
    fun typeAndMaterialOnThePage() {
        val id = runBlocking { c.fabrics.create(NewFabric("Dino", material = FabricMaterial.VISCOSE)) }
        fun stored() = runBlocking { c.fabrics.observe(id).first()!!.fabric.let { it.type to it.material } }
        fun waitForTag(tag: String) = compose.waitUntil(5_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("FABRICS")
        waitFor("Dino")
        compose.onNodeWithText("Dino").performClick()
        waitForTag("add-fabricType")
        compose.onNodeWithText("Viscose").assertExists()
        compose.onNodeWithTag("add-material").assertDoesNotExist()
        compose.onNodeWithTag("add-fabricType").performScrollTo().performClick()
        compose.onNodeWithTag("fabricTypeItem-JERSEY").performClick()
        waitForTag("edit-fabricType")
        assertEquals(FabricType.JERSEY to FabricMaterial.VISCOSE, stored())
        compose.onNodeWithTag("edit-material").performScrollTo().performClick()
        compose.onNodeWithTag("materialItem-VISCOSE").performClick()
        waitForTag("add-material")
        compose.onNodeWithTag("edit-fabricType").performScrollTo().performClick()
        compose.onNodeWithTag("fabricTypeItem-JERSEY").performClick()
        waitForTag("add-fabricType")
        assertEquals(null to null, stored())
        compose.onNodeWithTag("add-material").performScrollTo().performClick()
        compose.onNodeWithTag("materialItem-WOOL").performClick()
        waitForTag("edit-material")
        assertEquals(null to FabricMaterial.WOOL, stored())
    }

    /** SPEC 3.1, 3.2: a project's row names type and material, and the search on home finds it by the material. */
    @Test
    fun aProjectShowsAndIsFoundByTheMaterial() {
        runBlocking {
            c.projects.addFabric(c.projects.create("Shirt"), c.fabrics.create(NewFabric("Dino", FabricType.JERSEY, FabricMaterial.COTTON)))
            c.projects.create("Dress")
        }
        waitFor("Dress")
        compose.onNodeWithContentDescription("Search").performClick()
        compose.onNodeWithTag("search").performTextInput("cotton")
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Dress")).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Shirt").performClick()
        waitFor("Dino · Jersey · Cotton")
    }

    /** SPEC 3.2: the picker lists used-up fabrics last, else newest first. */
    @Test
    fun thePickerListsUsedUpFabricsLast() {
        runBlocking {
            c.projects.create("Shirt")
            listOf("Old" to 100, "Unknown" to null, "Gone" to 0).forEachIndexed { i, (name, amount) ->
                c.fabrics.edit(c.fabrics.create(NewFabric(name, amountCm = amount))) { it.copy(createdAt = i.toLong()) }
            }
        }
        waitFor("Shirt")
        compose.onNodeWithText("Shirt").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("addFabric").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("addFabric").performScrollTo().performClick()
        waitFor("Gone")
        val shown = listOf("Old", "Unknown", "Gone").sortedBy { compose.onNodeWithText(it).fetchSemanticsNode().boundsInRoot.top }
        assertEquals(listOf("Unknown", "Old", "Gone"), shown)
    }

    /** SPEC 2: "Bought" says that a price is needed once Save or back ask for it, not before; back stays in the form. */
    @Test
    fun boughtSaysThatThePriceIsNeeded() {
        val hint = "Needed to save"
        runBlocking { c.fabrics.create(NewFabric("Dino")) }
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("FABRICS")
        waitFor("Dino")
        compose.onNodeWithText("Dino").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("add-price").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("add-price").performScrollTo().performClick()
        compose.onNodeWithText(hint).assertDoesNotExist()
        compose.onNodeWithTag("field-shop").performTextInput("Market")
        compose.onNodeWithText(hint).assertDoesNotExist()
        Espresso.pressBack()
        compose.onNodeWithText(hint).assertExists()
        compose.onNodeWithTag("purchasePrice").assertIsFocused()
        compose.onNodeWithTag("purchasePrice").performTextInput("x") // red, but no longer empty
        compose.onNodeWithText(hint).assertDoesNotExist()
        compose.onNodeWithTag("purchasePrice").performTextReplacement("10")
        compose.onNodeWithText(hint).assertDoesNotExist()
        compose.onNodeWithTag("dialogSave").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("edit-bought").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("edit-bought").performScrollTo().performClick()
        compose.onNodeWithText(hint).assertDoesNotExist()
        compose.onNodeWithTag("purchasePrice").performTextClearance()
        compose.onNodeWithText(hint).assertDoesNotExist()
        compose.onNodeWithTag("dialogSave").performClick()
        compose.onNodeWithText(hint).assertExists()
    }

    /** SPEC 2, 3.1, 3.2, 4.5: a project, its row and both pickers know every colour. */
    @Test
    fun projectsAndPickersFindEveryColour() {
        runBlocking {
            val shirt = c.projects.create("Shirt")
            c.projects.addFabric(shirt, c.fabrics.create(NewFabric(type = FabricType.JERSEY, colour = "BLUE,WHITE")))
            c.fabrics.create(NewFabric("Dino", colour = "RED,WHITE"))
            c.fabrics.create(NewFabric("Shell", notionKind = NotionKind.BUTTONS, colour = "RED,WHITE"))
            c.projects.create("Dress")
        }
        waitFor("Dress")
        compose.onNodeWithContentDescription("Search").performClick()
        compose.onNodeWithTag("search").performTextInput("white")
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Dress")).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Shirt").performClick()
        waitFor("Jersey · Blue/White")
        for ((add, name) in listOf("addFabric" to "Dino", "addNotion" to "Shell")) {
            compose.onNodeWithTag(add).performScrollTo().performClick()
            compose.onNodeWithTag("pickerSearch").performTextInput("white")
            waitFor(name)
            compose.onNodeWithTag("pickerSearch").performTextReplacement("green")
            compose.onNodeWithText(name).assertDoesNotExist()
            compose.onNodeWithText("Cancel").performClick()
        }
    }

    /** SPEC 4.4: the chip under "Used in" asks for the name and opens the project; double taps create one, Cancel none. */
    @Test
    fun aFabricStartsANewProject() {
        fun waitForTag(tag: String) = compose.waitUntil(5_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        fun doubleTap(tag: String) {
            val tap = compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
            compose.runOnUiThread { repeat(2) { tap() } }
        }
        fun projects() = runBlocking { c.projects.observeAll().first() }
        runBlocking { c.fabrics.create(NewFabric("Linen", amountCm = 300)); c.fabrics.create(NewFabric("Zip", notionKind = NotionKind.ZIPPER)) }
        compose.onNodeWithTag("library").performClick()
        compose.openRoomList("NOTIONS")
        waitFor("Zip")
        compose.onNodeWithText("Zip").performClick()
        waitForTag("delete")
        compose.onNodeWithTag("addProject").assertDoesNotExist()
        compose.onNodeWithText("Used in").assertDoesNotExist()
        repeat(2) { Espresso.pressBack(); compose.waitForIdle() }

        compose.openRoomList("FABRICS")
        waitFor("Linen")
        compose.onNodeWithText("Linen").performClick()
        waitForTag("addProject")
        compose.onNodeWithText("Used in").assertExists() // the heading, also without projects
        compose.onNodeWithTag("addProject").performScrollTo().performClick()
        compose.onNodeWithTag("dialogText").performTextInput("Coat")
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithTag("dialogText").assertDoesNotExist()
        assertEquals(0, projects().size)

        doubleTap("addProject")
        compose.onNodeWithTag("dialogText").performTextInput("Dress")
        doubleTap("dialogSave")
        waitForTag("status-PLANNED")
        waitFor("Add amount")
        compose.onNodeWithText("Linen").assertExists()
        assertEquals(listOf("Dress"), projects().map { it.name })
        assertEquals(listOf<Int?>(null), usedOf(projects().single().id))
        Espresso.pressBack()
        waitForTag("newProject") // one back is home
    }
}
