package com.zeldanotes.offline

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UiSmokeTest {
    private fun resetLanguage(code: String) {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs(ctx).language = code
        I18n.init(ctx)
        Bus.stopped()
    }

    private fun allTexts(v: View): List<String> {
        val out = ArrayList<String>()
        if (v is TextView) out.add(v.text?.toString() ?: "")
        if (v is ViewGroup) for (i in 0 until v.childCount) out.addAll(allTexts(v.getChildAt(i)))
        return out
    }

    @Test
    fun languageDefaultsToEnglishAndCanSwitchToChinese() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        ctx.getSharedPreferences("zelda_offline_prefs", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        I18n.init(ctx)
        Bus.stopped()
        assertEquals("en", Prefs(ctx).language)
        assertEquals("en", I18n.lang)

        Bus.setNetwork("192.168.0.50", "wlan0", "Wi-Fi")
        var controller = Robolectric.buildActivity(MainActivity::class.java)
        controller.get().prefs.welcomeSeen = true
        controller.setup()
        var activity = controller.get()
        shadowOf(Looper.getMainLooper()).idle()
        var texts = allTexts(activity.window.decorView)
        assertTrue("English Home title should be visible", texts.contains("Service not started"))
        assertTrue("English More section should be visible", texts.contains("More"))
        assertTrue("English Settings nav should be visible", texts.contains("Settings"))
        assertFalse("No Chinese UI should appear in English default", texts.any { it.contains("服务未启动") || it.contains("更多功能") })

        // Switch language: persists and updates I18n immediately.
        activity.applyLanguage("zh")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("zh", Prefs(ctx).language)
        assertEquals("zh", I18n.lang)
        try { controller.pause().stop().destroy() } catch (_: Exception) {}

        // A freshly built screen is fully Chinese.
        controller = Robolectric.buildActivity(MainActivity::class.java)
        controller.get().prefs.welcomeSeen = true
        controller.setup()
        activity = controller.get()
        shadowOf(Looper.getMainLooper()).idle()
        texts = allTexts(activity.window.decorView)
        assertTrue("Chinese Home title should be visible", texts.contains("服务未启动"))
        assertTrue("Chinese More section should be visible", texts.contains("更多功能"))
        assertFalse("No English Home title should appear in Chinese UI", texts.contains("Service not started"))
        try { controller.pause().stop().destroy() } catch (_: Exception) {}
        resetLanguage("en")
    }

    @Test
    fun mainActivityRendersStoppedStartingRunningErrorAndTabs() {
        resetLanguage("en")
        Bus.stopped()
        Bus.setNetwork("192.168.0.50", "wlan0", "Wi-Fi")
        val controller = Robolectric.buildActivity(MainActivity::class.java)
        controller.get().prefs.welcomeSeen = true
        controller.setup()
        val activity = controller.get()
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(activity)
        activity.switchTab(1)
        activity.switchTab(2)
        activity.switchTab(3)
        activity.switchTab(0)
        shadowOf(Looper.getMainLooper()).idle()

        // Starting: progress + checklist render
        Bus.resetForStart()
        Bus.active(0, "Verifying su / Magisk…")
        Bus.done(0, "Root access OK")
        Bus.setRoot(true)
        Bus.setProgress(10)
        Bus.active(1, "Finding the LAN address and data folder…")
        shadowOf(Looper.getMainLooper()).idle()
        Bus.setProgress(25)
        Bus.done(1, "Data folder and built-in assets are ready")
        Bus.active(2, "Listening for gRPC (h2c) on :6677…")
        shadowOf(Looper.getMainLooper()).idle()

        // Failure state
        Bus.failed(2, "gRPC service failed to start: simulated error")
        Bus.fail("gRPC service failed to start: simulated error")
        shadowOf(Looper.getMainLooper()).idle()

        // Running state (also exercises panel load in Robolectric's WebView shadow)
        Bus.resetForStart()
        Bus.setRoot(true)
        Bus.setNetwork("192.168.0.50", "wlan0", "Wi-Fi")
        for (i in 0..5) { Bus.active(i, "step"); Bus.done(i, "ok") }
        Bus.ready()
        Bus.setStats(mapOf("logins" to 2L, "sessions" to 1L, "play_seconds" to 75.0, "trail" to 12L, "online" to true, "map_age_s" to 3L, "docs" to 2L, "events" to 5L))
        shadowOf(Looper.getMainLooper()).idle()
        activity.switchTab(1)
        shadowOf(Looper.getMainLooper()).idle()
        activity.switchTab(0)
        Bus.addLog("login", "the game logged in as test")
        Bus.addLog("map sync", "stage HyruleField zone HyruleField")
        Bus.addLog("error", "simulated error")
        shadowOf(Looper.getMainLooper()).idle()
        activity.switchTab(2)
        shadowOf(Looper.getMainLooper()).idle()
        activity.switchTab(3)
        shadowOf(Looper.getMainLooper()).idle()
        controller.pause().stop().destroy()
        Bus.stopped()
    }

    @Test
    fun guideActivityRenders() {
        resetLanguage("en")
        Bus.stopped()
        Bus.setNetwork("192.168.0.50", "wlan0", "Wi-Fi")
        val controller = Robolectric.buildActivity(GuideActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(controller.get())
        controller.pause().stop().destroy()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34], qualifiers = "w360dp-h780dp-xxhdpi")
    fun renderScreenshotsForVisualReview() {
        resetLanguage("en")
        val outDir = File("build/preview")
        outDir.mkdirs()
        val controller = Robolectric.buildActivity(MainActivity::class.java)
        controller.get().prefs.welcomeSeen = true
        controller.setup()
        val activity = controller.get()
        shadowOf(Looper.getMainLooper()).idle()
        Bus.setNetwork("192.168.0.105", "wlan0", "Wi-Fi")
        shadowOf(Looper.getMainLooper()).idle()
        saveShot(activity, File(outDir, "home_stopped.png"))

        Bus.resetForStart()
        Bus.setRoot(true)
        Bus.active(0, "Verifying su / Magisk…")
        Bus.done(0, "Root access OK (uid=0)")
        Bus.setProgress(10)
        Bus.active(1, "Finding the LAN address and data folder…")
        Bus.done(1, "Data folder and built-in assets are ready")
        Bus.setProgress(25)
        Bus.active(2, "Listening for gRPC (h2c) on :6677…")
        Bus.done(2, "gRPC is listening on :6677")
        Bus.setProgress(42)
        Bus.active(3, "Listening for the web panel on :6678…")
        shadowOf(Looper.getMainLooper()).idle()
        saveShot(activity, File(outDir, "home_starting.png"))

        Bus.done(3, "Web panel is listening on :6678")
        Bus.setProgress(58)
        Bus.active(4, "Starting strict 90DNS and setting up 53 / 80 port forwarding…")
        Bus.done(4, "90DNS and 53 / 80 port forwarding are ready")
        Bus.setProgress(80)
        Bus.active(5, "Checking gRPC, Web API and DNS responses…")
        Bus.done(5, "All self-tests passed")
        Bus.setProgress(100)
        Bus.ready()
        Bus.setNetwork("192.168.0.105", "wlan0", "Wi-Fi")
        Bus.setStats(mapOf("logins" to 2L, "sessions" to 1L, "play_seconds" to 75.0, "trail" to 12L, "online" to true,
            "map_age_s" to 3L, "docs" to 2L, "events" to 5L, "last_activity" to 1.7e9))
        Bus.addLog("root", "Root check passed (uid=0)")
        Bus.addLog("network", "Using Wi-Fi (wlan0) · local address 192.168.0.105")
        Bus.addLog("login", "the game logged in as tenants/t-12f3952d-lp1/users/0000000000000001")
        Bus.addLog("map sync", "stage HyruleField zone HyruleField, position [123.45, 67.8, -9.1]")
        Bus.addLog("save flags", "2 groups, set={gold_skulltula=5, heart_pieces=2}")
        shadowOf(Looper.getMainLooper()).idle()
        activity.switchTab(0)
        shadowOf(Looper.getMainLooper()).idle()
        saveShot(activity, File(outDir, "home_running.png"))
        activity.switchTab(2)
        shadowOf(Looper.getMainLooper()).idle()
        saveShot(activity, File(outDir, "logs.png"))
        activity.switchTab(3)
        shadowOf(Looper.getMainLooper()).idle()
        saveShot(activity, File(outDir, "settings.png"))
        controller.pause().stop().destroy()

        val guide = Robolectric.buildActivity(GuideActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        saveShot(guide, File(outDir, "guide.png"))

        // Chinese previews: default is English, so verify the other language too.
        resetLanguage("zh")
        Bus.setNetwork("192.168.0.105", "wlan0", "Wi-Fi")
        Bus.resetForStart()
        Bus.setRoot(true)
        for (i in 0..5) { Bus.active(i, "step"); Bus.done(i, "ok") }
        Bus.ready()
        Bus.setNetwork("192.168.0.105", "wlan0", "Wi-Fi")
        Bus.setStats(mapOf("logins" to 2L, "sessions" to 1L, "play_seconds" to 75.0, "trail" to 12L, "online" to true,
            "map_age_s" to 3L, "docs" to 2L, "events" to 5L, "last_activity" to 1.7e9))
        Bus.addLog("root", "Root 权限检查通过（uid=0）")
        Bus.addLog("login", "the game logged in as tenants/t-12f3952d-lp1/users/0000000000000001")
        val zh = Robolectric.buildActivity(MainActivity::class.java)
        zh.get().prefs.welcomeSeen = true
        zh.setup()
        shadowOf(Looper.getMainLooper()).idle()
        Bus.setNetwork("192.168.0.105", "wlan0", "Wi-Fi")
        shadowOf(Looper.getMainLooper()).idle()
        saveShot(zh.get(), File(outDir, "home_running_zh.png"))
        zh.get().switchTab(3)
        shadowOf(Looper.getMainLooper()).idle()
        saveShot(zh.get(), File(outDir, "settings_zh.png"))
        try { zh.pause().stop().destroy() } catch (_: Exception) {}
        Bus.stopped()
        resetLanguage("en")
    }

    private fun saveShot(activity: android.app.Activity, file: File) {
        val root = activity.window.decorView
        val w = 1080
        val h = 2340
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, w, h)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        root.draw(canvas)
        FileOutputStream(file).use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
    }
}
