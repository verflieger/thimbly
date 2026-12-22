package at.mtr.sewfar.data

import androidx.test.core.app.ApplicationProvider
import at.mtr.sewfar.SewFarApp
import at.mtr.sewfar.domain.PurchaseCategory
import at.mtr.sewfar.ui.common.currencyOf
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** SPEC 4.3: every way to save an expense keeps its currency when the phone's region changes later. */
@RunWith(RobolectricTestRunner::class)
class CurrencyPinTest {
    @Test
    fun everySavedExpenseKeepsItsCurrencyAfterARegionChange() = runBlocking {
        val c = ApplicationProvider.getApplicationContext<SewFarApp>().container
        val day = LocalDate.of(2026, 3, 1)
        val project = c.projects.create("Skirt")
        val fabric = c.fabrics.create(NewFabric("Jersey"))
        val expense = c.purchases.create("Thread", PurchaseCategory.OTHER, 300, day)
        val saves = mapOf<String, suspend () -> Unit>(
            "new expense" to { c.purchases.create("Scissors", PurchaseCategory.TOOLS, 2490, day) },
            "edited expense" to { c.purchases.edit(expense) { it.copy(priceCents = 350) } },
            "price on a fabric" to { c.fabrics.setBought(fabric, "Jersey", 1850, "", day) },
            "new fabric from a project" to { c.createFabric(NewFabric("Linen", priceCents = 990), null, projectId = project) },
        )
        for ((name, save) in saves) {
            RuntimeEnvironment.setQualifiers("de-rAT")
            c.settings.clearCurrency()
            save()
            RuntimeEnvironment.setQualifiers("en-rUS")
            assertEquals("the region change must take effect", "USD", currencyOf(null).currencyCode)
            assertEquals(name, "EUR", currencyOf(c.settings.currency.first()).currencyCode)
        }
    }
}
