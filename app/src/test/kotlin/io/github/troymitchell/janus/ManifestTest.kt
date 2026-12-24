// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element

/** The manifests as they go into the packages, with everything that a library has added. */
class ManifestTest {
    private val variants = listOf("debug", "release")

    private fun manifest(variant: String): Element {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val file = File(requireNotNull(System.getProperty("manifest.$variant")))
        return factory.newDocumentBuilder().parse(file).documentElement
    }

    private fun Element.all(tag: String): List<Element> =
        getElementsByTagName(tag).let { list -> List(list.length) { list.item(it) as Element } }

    private fun Element.android(name: String) = getAttributeNS("http://schemas.android.com/apk/res/android", name)

    @Test
    fun `these are all permissions, and none is for the network`() {
        val expected = setOf(
            "android.permission.BLUETOOTH_CONNECT",
            "android.permission.BLUETOOTH_SCAN",
            "android.permission.FOREGROUND_SERVICE",
            "android.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE",
            "android.permission.POST_NOTIFICATIONS",
            "android.permission.RECEIVE_BOOT_COMPLETED",
            "android.permission.VIBRATE",
            // Of androidx.core, for receivers that no other app may call. Only this app has it
            "io.github.troymitchell.janus.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
        )
        for (variant in variants) {
            val manifest = manifest(variant)
            val asked = listOf("uses-permission", "uses-permission-sdk-23").flatMap { manifest.all(it) }
            assertEquals(variant, expected, asked.map { it.android("name") }.toSet())
        }
    }

    @Test
    fun `to look for a watch says nothing about a place`() {
        for (variant in variants) {
            val scan = manifest(variant).all("uses-permission").single { it.android("name").endsWith("BLUETOOTH_SCAN") }
            assertEquals("neverForLocation", scan.android("usesPermissionFlags"))
        }
    }

    @Test
    fun `other apps can start the activity and nothing else`() {
        val kinds = listOf("activity", "service", "receiver", "provider")
        val exported = manifest("release").let { manifest -> kinds.flatMap { manifest.all(it) } }
            .filter { it.android("exported") == "true" && it.android("permission").isEmpty() }
        assertEquals(listOf("io.github.troymitchell.janus.MainActivity"), exported.map { it.android("name") })
    }

    @Test
    fun `nothing leaves with a backup`() {
        for (variant in variants) {
            val application = manifest(variant).all("application").single()
            assertEquals("false", application.android("allowBackup"))
            assertEquals("@xml/data_extraction", application.android("dataExtractionRules"))
        }
    }

    @Test
    fun `the way for scripts is only in a debug build, and only for adb`() {
        fun door(variant: String) = manifest(variant).all("provider")
            .filter { it.android("authorities") == "io.github.troymitchell.janus.debug" }
            .map { it.android("permission") }
        assertEquals(listOf("android.permission.DUMP"), door("debug"))
        assertEquals(emptyList<String>(), door("release"))
    }
}
