package com.yaz.launcher

import java.io.File
import java.util.Properties
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

// Requests.md point 8, read in the merged manifest the unit tests run on, named by the Android Gradle plugin in
// com/android/tools/test_config.properties (android_merged_manifest), as Store's ManifestTest reads it
// (https://github.com/213YaZ786/Store/blob/main/app/src/test/java/com/yaz/store/ManifestTest.kt), written as Dialer's ManifestTest of its
// point 5: Store's door as StoreLink's header asks for it (the permission and Store in the queries; in a debug build the debug Store and its
// own permission too), enforceIntentFilter on the application while every component the system and other apps reach keeps its filters,
// and no backup (android:allowBackup false, no rules left). Both builds: the debug build's merged manifest, the main manifest the release
// build merges alone, and the release build's merged manifest once built.
class ManifestTest {

    private val android = "http://schemas.android.com/apk/res/android"

    private fun props(): Properties {
        val props = Properties()
        val stream = javaClass.classLoader!!.getResourceAsStream("com/android/tools/test_config.properties")
        assertNotNull("test_config.properties missing", stream)
        stream!!.use { props.load(it) }
        return props
    }

    private fun parse(file: File): Element {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        return factory.newDocumentBuilder().parse(file).documentElement
    }

    private fun merged(): Element = parse(File(props().getProperty("android_merged_manifest")))

    // The module's folder: the merged manifest sits under its build/ folder.
    private fun module(): File {
        var dir: File? = File(props().getProperty("android_merged_manifest")).absoluteFile
        while (dir != null && dir.name != "build") dir = dir.parentFile
        return dir!!.parentFile
    }

    private fun Element.attr(name: String): String = getAttributeNS(android, name)

    private fun Element.all(tag: String): List<Element> {
        val nodes = getElementsByTagName(tag)
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }

    private fun Element.permissions(): Set<String> = all("uses-permission").map { it.attr("name") }.toSet()

    private fun Element.packagesSeen(): Set<String> = all("queries").flatMap { it.all("package") }.map { it.attr("name") }.toSet()

    private fun application(): Element = merged().all("application").single()

    private fun component(tag: String, name: String): Element = application().all(tag).single { it.attr("name") == name }

    private fun actions(component: Element): Set<String> = component.all("action").map { it.attr("name") }.toSet()

    private fun categories(component: Element): Set<String> = component.all("category").map { it.attr("name") }.toSet()

    // Backup off: allowBackup false and neither rule file named (https://developer.android.com/guide/topics/manifest/application-element).
    private fun assertNoBackup(application: Element) {
        assertEquals("false", application.attr("allowBackup"))
        assertFalse(application.hasAttributeNS(android, "dataExtractionRules"))
        assertFalse(application.hasAttributeNS(android, "fullBackupContent"))
    }

    @Test
    fun `the application enforces intent filters and keeps memtag sync`() {
        val application = application()
        assertEquals("enforceIntentFilter", application.attr("intentMatchingFlags"))
        assertEquals("sync", application.attr("memtagMode"))
    }

    // Predictive back off (the user, 2026-12-04), the opt-out of https://developer.android.com/guide/navigation/custom-back/predictive-back-gesture#opt-predictive
    @Test
    fun `the application turns predictive back off`() {
        assertEquals("false", application().attr("enableOnBackInvokedCallback"))
    }

    @Test
    fun `the application has no backup`() {
        assertNoBackup(application())
    }

    // The unit tests run on the debug build, whose manifest adds the debug Store and its door (src/debug/AndroidManifest.xml).
    @Test
    fun `the debug build asks for both doors and sees both Stores`() {
        val manifest = merged()
        assertTrue("com.yaz.store.permission.DOOR" in manifest.permissions())
        assertTrue("com.yaz.store.debug.permission.DOOR" in manifest.permissions())
        assertTrue("com.yaz.store" in manifest.packagesSeen())
        assertTrue("com.yaz.store.debug" in manifest.packagesSeen())
    }

    // The release build merges src/main alone: Store's door and Store, never the debug Store.
    @Test
    fun `the release build asks for Store's door and sees Store alone`() {
        val main = parse(File(module(), "src/main/AndroidManifest.xml"))
        assertTrue("com.yaz.store.permission.DOOR" in main.permissions())
        assertTrue("com.yaz.store" in main.packagesSeen())
        assertFalse(main.permissions().any { it.startsWith("com.yaz.store.debug") })
        assertFalse("com.yaz.store.debug" in main.packagesSeen())
        val application = main.all("application").single()
        assertEquals("enforceIntentFilter", application.attr("intentMatchingFlags"))
        assertNoBackup(application)
    }

    // The release build's merged manifest, read the same way when build.sh has built it, as Store's ManifestTest reads its own;
    // one older than the main manifest is a former build's, left unread.
    @Test
    fun `the release manifest when built carries the door, enforces intent filters and has no backup`() {
        val release = File(module(), "build/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml")
        if (!release.isFile || release.lastModified() < File(module(), "src/main/AndroidManifest.xml").lastModified()) return
        val manifest = parse(release)
        val application = manifest.all("application").single()
        assertEquals("enforceIntentFilter", application.attr("intentMatchingFlags"))
        assertNoBackup(application)
        assertTrue("com.yaz.store.permission.DOOR" in manifest.permissions())
        assertTrue("com.yaz.store" in manifest.packagesSeen())
        assertFalse(manifest.permissions().any { it.startsWith("com.yaz.store.debug") })
        assertFalse("com.yaz.store.debug" in manifest.packagesSeen())
    }

    // The home (HOME and DEFAULT, with the work profile's SHOW_WORK_APPS) and its launcher entry; the gear of Default apps is SettingsActivity's.
    @Test
    fun `MainActivity keeps every action and category the system and other apps send it`() {
        val main = component("activity", "com.yaz.launcher.MainActivity")
        assertEquals("true", main.attr("exported"))
        assertEquals(
            setOf(
                "android.intent.action.MAIN",
                "android.intent.action.SHOW_WORK_APPS",
                "android.intent.action.ALL_APPS"
            ),
            actions(main)
        )
        // QuickstepLauncher's categories, and INFO in place of LAUNCHER in the second filter (no launcher lists the home).
        assertEquals(
            setOf(
                "android.intent.category.HOME",
                "android.intent.category.DEFAULT",
                "android.intent.category.MONKEY",
                "android.intent.category.LAUNCHER_APP",
                "android.intent.category.INFO"
            ),
            categories(main)
        )
        assertFalse("android.intent.category.LAUNCHER" in categories(main))
        val filters = main.all("intent-filter")
        assertEquals(2, filters.size)
        assertEquals(setOf("android.intent.category.INFO"), categories(filters[1]))
        assertEquals(setOf("android.intent.action.MAIN"), actions(filters[1]))
    }

    // QuickstepLauncher's attributes, read in the merged manifest: the orientation is the activity's own to ask (RotationHelper), resizeable, kept in Recents.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Launcher3/lineage-23.0/quickstep/AndroidManifest-launcher.xml#QuickstepLauncher
    @Test
    fun `MainActivity leaves the orientation unspecified, is resizeable and stays in Recents`() {
        val main = component("activity", "com.yaz.launcher.MainActivity")
        assertEquals("unspecified", main.attr("screenOrientation"))
        assertEquals("true", main.attr("resizeableActivity"))
        assertFalse(main.hasAttributeNS(android, "excludeFromRecents"))
        assertEquals("singleTask", main.attr("launchMode"))
        assertEquals("true", main.attr("clearTaskOnLaunch"))
    }

    // Requests.md point 12: Settings is Trebuchet's settings activity with its APPLICATION_PREFERENCES filter
    // (https://github.com/LineageOS/android_packages_apps_Trebuchet/blob/lineage-22.2/AndroidManifest-common.xml), the only component that has
    // it; predictive back off on it; its theme opaque, read in themes.xml as the style its theme attribute names.
    @Test
    fun `SettingsActivity alone takes the gear of Default apps, with predictive back off, in an opaque window`() {
        val settings = component("activity", "com.yaz.launcher.SettingsActivity")
        assertEquals("true", settings.attr("exported"))
        assertEquals(setOf("android.intent.action.APPLICATION_PREFERENCES"), actions(settings))
        assertEquals(setOf("android.intent.category.DEFAULT"), categories(settings))
        assertEquals("false", settings.attr("enableOnBackInvokedCallback"))
        assertEquals(
            listOf("com.yaz.launcher.SettingsActivity"),
            application().all("activity").filter { "android.intent.action.APPLICATION_PREFERENCES" in actions(it) }.map { it.attr("name") }
        )
        val style = settings.attr("theme").removePrefix("@style/")
        val themes = parse(File(module(), "src/main/res/values/themes.xml"))
        val items = themes.all("style").single { it.getAttribute("name") == style }.all("item").associate { it.getAttribute("name") to it.textContent.trim() }
        assertEquals("false", items["android:windowIsTranslucent"])
        assertEquals("false", items["android:windowShowWallpaper"])
    }

    @Test
    fun `the system's components keep their filters behind the system's permissions`() {
        val dots = component("service", "com.yaz.launcher.data.notify.DotListener")
        assertEquals(setOf("android.service.notification.NotificationListenerService"), actions(dots))
        assertEquals("android.permission.BIND_NOTIFICATION_LISTENER_SERVICE", dots.attr("permission"))
        val updated = component("receiver", "com.yaz.launcher.core.update.UpdatedReceiver")
        assertEquals(setOf("android.intent.action.MY_PACKAGE_REPLACED"), actions(updated))
        assertEquals("false", updated.attr("exported"))
    }
}
