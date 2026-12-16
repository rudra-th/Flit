package dev.flit.android

import dev.flit.android.ui.Design
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two files, on a plain JVM.
 *
 * The migration runs once per install, on a phone nobody is watching, and the
 * one thing it must never do is lose a trust or invent one. These tests are
 * the only chance to see that happen before a person does.
 */
class StoreJsonTest {
    @Test
    fun `a v1 policy becomes device records that keep their trust`() {
        val policy = PolicyJson.fromLegacy(
            autoAccept = true,
            trusted = setOf("aa11", "bb22"),
            names = mapOf("aa11" to "copper fox"),
        )

        assertTrue(policy.autoAccept)
        assertEquals(listOf("aa11", "bb22"), policy.trusted)
        assertEquals("copper fox", policy.names["aa11"])
        // A key with no remembered name is still trusted, just unnamed.
        assertEquals("", policy.devices.first { it.fingerprint == "bb22" }.alias)
    }

    @Test
    fun `a written policy reads back unchanged`() {
        val policy = Policy(
            autoAccept = false,
            devices = listOf(
                DeviceRecord("aa11", "copper fox", "192.168.1.24", pinned = true, trusted = true),
                DeviceRecord("bb22", "silk otter", "192.168.1.31", pinned = false, trusted = false),
            ),
        )

        val read = PolicyJson.read(PolicyJson.write(policy))

        assertEquals(policy, read)
    }

    @Test
    fun `text that is not a policy reads as nothing, not as an empty policy`() {
        // The difference matters: the store moves the text aside and starts
        // ask-first, rather than pretending a policy was read.
        assertNull(PolicyJson.read(null))
        assertNull(PolicyJson.read(""))
        assertNull(PolicyJson.read("{"))
        assertNull(PolicyJson.read("""{"autoAccept":true}"""))
    }

    @Test
    fun `a v1 blob is not mistaken for a v2 policy`() {
        // v1 kept `trusted` as a bare list. Reading it here would drop the
        // keys it names; the store must see null and migrate from preferences.
        assertNull(
            PolicyJson.read("""{"autoAccept":true,"trusted":["aa11","bb22"]}"""),
        )
    }

    @Test
    fun `a device with no key is dropped rather than stored unnamed`() {
        val read = PolicyJson.read(
            """{"version":2,"autoAccept":false,"devices":[
                {"fingerprint":"","trusted":true},
                {"fingerprint":"aa11","trusted":true}
            ]}""",
        )

        assertEquals(listOf("aa11"), read?.trusted)
    }

    @Test
    fun `only trusted records are named in the policy handed to the engine`() {
        val policy = Policy(
            devices = listOf(
                DeviceRecord("aa11", "copper fox", trusted = true),
                DeviceRecord("bb22", "silk otter", trusted = false),
            ),
        )

        assertEquals(listOf("aa11"), policy.trusted)
        assertEquals(setOf("aa11"), policy.names.keys)
    }

    @Test
    fun `settings default to Flit's own folders`() {
        assertEquals(Settings(), SettingsJson.read(null))
        assertEquals(Settings(), SettingsJson.read("not json"))
    }

    @Test
    fun `a chosen folder reads back with its name`() {
        val settings = Settings(
            receiveTree = "content://com.android.externalstorage.documents/tree/primary%3ADocuments",
            receiveTreeName = "Documents",
        )

        assertEquals(settings, SettingsJson.read(SettingsJson.write(settings)))
    }

    @Test
    fun `a name without a tree is not a destination`() {
        // A half-written settings file must not leave the screen claiming a
        // folder it cannot copy into.
        val read = SettingsJson.read("""{"version":1,"receiveTree":"","receiveTreeName":"Documents"}""")

        assertNull(read.receiveTree)
        assertNull(read.receiveTreeName)
        // Everything else is at its default, except the palette: a v1 file has
        // no design field, and that reads as Flit green so an upgrade is never
        // repainted to Material You.
        assertEquals(Settings(design = Design.DEFAULT), read)
    }

    @Test
    fun `having asked about notifications survives a folder that is forgotten`() {
        // The two live in one file, and forgetting a destination must not make
        // the permission card come back after the person already answered it.
        val settings = Settings(
            receiveTree = "content://tree/x",
            receiveTreeName = "Documents",
            noticesAsked = true,
        )

        assertEquals(settings, SettingsJson.read(SettingsJson.write(settings)))

        val noFolder = Settings(noticesAsked = true)
        assertEquals(noFolder, SettingsJson.read(SettingsJson.write(noFolder)))
    }

    @Test
    fun `a settings file written before the permission existed reads as unasked`() {
        val read = SettingsJson.read("""{"version":1,"receiveTree":"","receiveTreeName":""}""")

        assertFalse(read.noticesAsked)
    }

    @Test
    fun `the palette survives a round trip`() {
        val settings = Settings(design = Design.MATERIAL_YOU)

        assertEquals(settings, SettingsJson.read(SettingsJson.write(settings)))
    }

    @Test
    fun `a palette this build does not know falls back to Flit's own`() {
        val read = SettingsJson.read(
            """{"version":1,"receiveTree":"","receiveTreeName":"","design":"sepia"}""",
        )

        assertEquals(Design.DEFAULT, read.design)
    }

    @Test
    fun `a settings file written before the palette existed reads as the default`() {
        val read = SettingsJson.read("""{"version":1,"receiveTree":"","receiveTreeName":""}""")

        assertEquals(Design.DEFAULT, read.design)
    }

    @Test
    fun `a fresh settings object prefers the wallpaper`() {
        // New installs start on Material You; only the file written before the
        // palette existed is pinned to Flit green above.
        assertEquals(Design.MATERIAL_YOU, Settings().design)
    }

    @Test
    fun `an older settings version is not read as this one`() {
        val read = SettingsJson.read("""{"version":0,"receiveTree":"content://tree/x"}""")

        assertFalse(read.receiveTree != null)
    }

    @Test
    fun `a v1 settings file keeps what it had and gains the new defaults`() {
        val read = SettingsJson.read(
            """{"version":1,"receiveTree":"content://tree/x","receiveTreeName":"Documents","noticesAsked":true,"design":"material"}""",
        )

        assertEquals("content://tree/x", read.receiveTree)
        assertEquals("Documents", read.receiveTreeName)
        assertTrue(read.noticesAsked)
        assertEquals(Design.MATERIAL_YOU, read.design)
        assertEquals(ThemeMode.SYSTEM, read.theme)
        assertFalse(read.reduceMotion)
        assertTrue(read.haptics)
        assertFalse(read.confirmSend)
        assertFalse(read.rememberDevice)
        assertFalse(read.keepAwake)
        assertTrue(read.notifyTransfers)
        assertTrue(read.checkUpdates)
        assertNull(read.lastDevice)
    }

    @Test
    fun `a v2 settings file round-trips every preference`() {
        val settings = Settings(
            receiveTree = "content://tree/x",
            receiveTreeName = "Documents",
            noticesAsked = true,
            design = Design.MATERIAL_YOU,
            theme = ThemeMode.DARK,
            reduceMotion = true,
            haptics = false,
            confirmSend = true,
            rememberDevice = true,
            keepAwake = true,
            notifyTransfers = false,
            checkUpdates = false,
            lastDevice = "aa11",
        )

        assertEquals(settings, SettingsJson.read(SettingsJson.write(settings)))
    }

    @Test
    fun `a theme this build does not know falls back to the system`() {
        val read = SettingsJson.read("""{"version":2,"theme":"sepia"}""")

        assertEquals(ThemeMode.SYSTEM, read.theme)
    }

    @Test
    fun `a settings file from a newer build is not half-read`() {
        val read = SettingsJson.read(
            """{"version":9,"receiveTree":"content://tree/x","theme":"dark"}""",
        )

        assertEquals(Settings(), read)
    }

    @Test
    fun `a forgotten last device is null, not an empty fingerprint`() {
        val read = SettingsJson.read("""{"version":2,"lastDevice":"   "}""")

        assertNull(read.lastDevice)
        // Nothing else was written, so nothing else may be invented. The one
        // non-default is the palette, for the reason above: a file with no
        // design field keeps Flit green.
        assertEquals(Settings(design = Design.DEFAULT), read)
    }

    @Test
    fun `notices and update checks default on when the file predates them`() {
        val read = SettingsJson.read(
            """{"version":1,"receiveTree":"","receiveTreeName":""}""",
        )

        assertTrue(read.notifyTransfers)
        assertTrue(read.checkUpdates)
    }
}
