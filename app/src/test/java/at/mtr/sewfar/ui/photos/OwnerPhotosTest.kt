package at.mtr.sewfar.ui.photos

import androidx.test.core.app.ApplicationProvider
import at.mtr.sewfar.SewFarApp
import at.mtr.sewfar.data.TestDb
import at.mtr.sewfar.domain.PhotoOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** SPEC 3.5, 4.4: an owner's cover is the pinned photo, else the newest (project) or the oldest (pattern, fabric). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OwnerPhotosTest {
    private val c = ApplicationProvider.getApplicationContext<SewFarApp>().container

    private fun coverOf(owner: PhotoOwner, id: String, expected: String) = runBlocking {
        val scope = CoroutineScope(Dispatchers.Default)
        try {
            withTimeout(5_000) { OwnerPhotos(c, owner, id, scope).coverId.first { it == expected } }
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun coverFollowsEachOwnersRuleAndThePin() = runBlocking {
        val add = { owner: PhotoOwner, id: String -> suspend { c.photos.add(owner, id) { TestDb.jpeg(60, 40).inputStream() } } }
        for ((owner, id) in listOf(
            PhotoOwner.PROJECT to c.projects.create("Skirt"),
            PhotoOwner.PATTERN to c.patterns.create("Raglan"),
            PhotoOwner.FABRIC to c.fabrics.create(at.mtr.sewfar.data.NewFabric(name = "Jersey")),
        )) {
            val first = add(owner, id)()
            val second = add(owner, id)()
            coverOf(owner, id, if (owner == PhotoOwner.PROJECT) second else first)
            val other = if (owner == PhotoOwner.PROJECT) first else second
            c.photos.setCover(owner, id, other)
            coverOf(owner, id, other)
            assertEquals(other, c.photos.observePinned(owner, id).first())
        }
    }
}
