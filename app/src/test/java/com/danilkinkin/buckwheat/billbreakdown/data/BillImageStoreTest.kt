package com.danilkinkin.buckwheat.billbreakdown.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

// BK-01: receipt paths can come from a restored backup, so resolve/delete must stay
// inside filesDir no matter what the stored string says.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BillImageStoreTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val store = BillImageStore(context)

    @Test
    fun resolveKeepsPathsInsideFilesDir() {
        val bills = File(context.filesDir, "bills").apply { mkdirs() }
        val receipt = File(bills, "receipt.jpg").apply { writeText("img") }

        assertEquals(receipt.canonicalFile, store.resolve("bills/receipt.jpg")?.canonicalFile)
        assertTrue(store.exists("bills/receipt.jpg"))
    }

    @Test
    fun resolveRejectsTraversalAndAbsolutePaths() {
        val secret = File(context.filesDir.parentFile, "outside-secret.txt").apply {
            writeText("secret")
        }
        try {
            assertNull(store.resolve("../../outside-secret.txt"))
            assertNull(store.resolve("../outside-secret.txt"))
            assertNull(store.resolve(secret.absolutePath))
            assertFalse(store.exists("../outside-secret.txt"))
        } finally {
            secret.delete()
        }
    }

    @Test
    fun deleteNeverTouchesFilesOutsideFilesDir() {
        val secret = File(context.filesDir.parentFile, "outside-delete.txt").apply {
            writeText("secret")
        }
        try {
            store.delete("../outside-delete.txt")
            assertTrue(secret.exists())
        } finally {
            secret.delete()
        }
    }

    @Test
    fun resolveRejectsDirectories() {
        File(context.filesDir, "bills").mkdirs()
        assertNull(store.resolve("bills"))
        assertNotNull(File(context.filesDir, "bills"))
    }
}
