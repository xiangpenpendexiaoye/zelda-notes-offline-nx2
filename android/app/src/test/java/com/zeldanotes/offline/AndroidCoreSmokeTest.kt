package com.zeldanotes.offline

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.zeldanotes.core.DnsRules
import com.zeldanotes.core.EventRec
import com.zeldanotes.core.GrpcEndpoint
import com.zeldanotes.core.HttpEndpoint
import com.zeldanotes.core.StageRec
import com.zeldanotes.core.ZeldaCore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidCoreSmokeTest {
    @Test
    fun sqliteStoreAssetsAndHttpWorkOnAndroidRuntime() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val dir = File(ctx.filesDir, "android-core-test").apply { deleteRecursively(); mkdirs() }
        val store = AndroidStore(File(dir, "zelda_notes.db"))

        // KV upsert path (must work on old Android SQLite too: no UPSERT syntax)
        assertNull(store.kvGet("k1"))
        store.kvSet("k1", "one")
        store.kvSet("k1", "two")
        assertEquals("two", store.kvGet("k1"))

        store.insertEvent(1.0, "login", "hello")
        store.insertEvent(2.0, "map sync", "stage HyruleField")
        val ev = store.recentEvents(10)
        assertEquals(listOf("login", "map sync"), ev.map { it.kind })
        assertEquals("hello", ev[0].text)

        store.insertTrail(1.0, 1.0, 2.0, 3.0, "HyruleField", "z", false, false)
        store.insertTrail(2.0, 4.0, 5.0, 6.0, "HyruleField", "z", true, true)
        val tr = store.recentTrail(10)
        assertEquals(2, tr.size)
        assertEquals("HyruleField", tr[1]["stage"])

        store.upsertStage("HyruleField", 100.0, 110.0, 1)
        store.upsertStage("HyruleField", 999.0, 120.0, 2)
        val st = store.loadStages()["HyruleField"]!!
        assertEquals(100.0, st.first, 0.001)
        assertEquals(120.0, st.last, 0.001)
        assertEquals(2L, st.n)

        store.upsertCollectibleMap("soft_soil", 5, "bean-5", "p", "test", 0.9, 1.0)
        store.upsertCollectibleMap("soft_soil", 5, "bean-6", "p2", "test", 0.95, 2.0)
        val cm = store.collectibleMapRows()
        assertEquals(1, cm.size)
        assertEquals("bean-6", cm[0]["item_id"])

        store.insertFlagChange(1.0, "gold_skulltula", 7, 1, "HyruleField", "z", false, 1.0, 2.0, 3.0)
        store.insertFlagChange(1.0, "gold_skulltula", 7, 1, "HyruleField", "z", false, 1.0, 2.0, 3.0) // ignored
        assertEquals(1, store.recentFlagChanges(10).size)

        // Asset source + rules + core + HTTP endpoint
        val www = AndroidAssetSource(ctx, "www")
        assertNotNull(www.read("index.html"))
        assertNotNull(www.read("atlas.json"))
        assertNotNull(www.read("atlas/hyrule-full.webp"))
        assertNull(www.read("../secret"))
        val dnsAssets = AndroidAssetSource(ctx, "dns")
        val (blocked, tests) = DnsRules.load(dnsAssets)
        assertTrue(blocked.size > 40)
        assertTrue(tests.isNotEmpty())

        val core = ZeldaCore(store, www, dir, "127.0.0.1", 18678)
        core.initialize()
        assertTrue(core.docs.isNotEmpty())
        core.say("login", "test")
        val http = HttpEndpoint(core, 18678)
        http.start()
        val grpc = GrpcEndpoint(core, 18677)
        grpc.start()
        try {
            // Verify the OkHttp gRPC transport actually accepts an h2c connection on the Android runtime.
            Socket().use { s ->
                s.connect(InetSocketAddress("127.0.0.1", 18677), 2000)
                s.soTimeout = 2000
                s.getOutputStream().write("PRI * HTTP/2.0\r\n\r\nSM\r\n\r\n".toByteArray())
                s.getOutputStream().flush()
                val buf = ByteArray(9)
                val n = s.getInputStream().read(buf)
                assertTrue("gRPC server should send a SETTINGS frame", n > 0)
            }
            val state = URL("http://127.0.0.1:18678/api/state").readText()
            assertTrue(state.contains("\"started\""))
            val full = URL("http://127.0.0.1:18678/api/full").readText()
            assertTrue(full.contains("\"docs\""))
            val index = URL("http://127.0.0.1:18678/").readText()
            assertTrue(index.contains("ZELDA NOTES"))
        } finally {
            grpc.stop()
            http.stop()
            core.shutdown()
        }
    }
}
