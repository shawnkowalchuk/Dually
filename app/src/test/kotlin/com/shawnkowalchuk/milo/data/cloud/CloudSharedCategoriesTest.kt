package com.shawnkowalchuk.milo.data.cloud

import com.shawnkowalchuk.milo.core.schedule.OwnCategory
import com.shawnkowalchuk.milo.core.schedule.TripCategory
import com.shawnkowalchuk.milo.data.settings.SettingsStore
import com.shawnkowalchuk.milo.data.settings.ownCategoriesJson
import com.shawnkowalchuk.milo.data.settings.setOwnCategories
import com.shawnkowalchuk.milo.platform.trip.FakeSettingsFile
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * One's own trip categories go through the backup's shared documents (2026-12-09): a phone
 * takes the list another phone uploaded, and keeps its own when it changed it too.
 */
class CloudSharedCategoriesTest {
    private class Cloud(val stored: Map<String, String>) : CloudStore {
        override suspend fun apply(
            account: String,
            documents: List<CloudDocument>,
            removals: List<String>,
        ) = Unit

        override suspend fun readCollections(account: String, collections: List<String>) =
            stored.filterKeys { it.substringBeforeLast('/') in collections }
    }

    private class Ledger(var known: Map<String, String> = emptyMap()) : CloudLedgerStore {
        override fun read(account: String) = known

        override fun write(account: String, documents: Map<String, String>) {
            known = documents
        }
    }

    private val medical = OwnCategory("Medical", TripCategory.PERSONAL)
    private val clients = OwnCategory("Clients", TripCategory.BUSINESS)

    private suspend fun sync(cloud: Cloud, settings: SettingsStore, ledger: Ledger) =
        syncShared(cloud, "account-1", settings, ledger) {}

    @Test
    fun `the list is a shared document, and another phone's comes into this one`() = runTest {
        val settings = SettingsStore(FakeSettingsFile())
        val theirs = ownCategoriesJson(listOf(medical, clients))
        val ledger = Ledger()

        sync(Cloud(mapOf(SHARED_CATEGORIES to theirs)), settings, ledger)

        assertEquals(listOf(medical, clients), settings.current().ownCategories)
        assertEquals(
            theirs,
            sharedDocuments(settings.current()).single { it.path == SHARED_CATEGORIES }.json,
        )
        assertEquals(
            CloudDocument(SHARED_CATEGORIES, theirs).fingerprint,
            ledger.known[SHARED_CATEGORIES],
        )
    }

    @Test
    fun `a list changed here and on another phone stays as it is here`() = runTest {
        val settings = SettingsStore(FakeSettingsFile())
        settings.setOwnCategories(listOf(clients))
        val sent = CloudDocument(SHARED_CATEGORIES, ownCategoriesJson(emptyList())).fingerprint
        val ledger = Ledger(mapOf(SHARED_CATEGORIES to sent))

        sync(
            Cloud(mapOf(SHARED_CATEGORIES to ownCategoriesJson(listOf(medical)))),
            settings,
            ledger,
        )

        assertEquals(listOf(clients), settings.current().ownCategories)
    }

    @Test
    fun `a list that cannot be read changes nothing`() = runTest {
        val settings = SettingsStore(FakeSettingsFile())
        settings.setOwnCategories(listOf(clients))

        sync(Cloud(mapOf(SHARED_CATEGORIES to "{ not a list")), settings, Ledger())

        assertEquals(listOf(clients), settings.current().ownCategories)
    }
}
