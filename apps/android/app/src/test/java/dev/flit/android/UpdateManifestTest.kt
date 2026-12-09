package dev.flit.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The release list, read on a plain JVM.
 *
 * The phone trusts this file to say whether an update exists and exactly which
 * bytes belong to it. Every case here is one the app must survive without
 * crashing, and two of them decide whether anything is offered at all: a code
 * that is not newer, and a hash that is not a hash.
 */
class UpdateManifestTest {
    private val hash = "a".repeat(64)

    private fun manifest(
        versionCode: String = "7",
        sha: String = "\"$hash\"",
        size: String = "24310000",
        url: String = "\"https://github.com/rudra-th/Flit/releases/download/v0.5.0/Flit-0.5.0-android.apk\"",
        withAndroid: Boolean = true,
    ): String = buildString {
        append("{\"version\":\"0.5.0\",\"platforms\":{")
        if (withAndroid) {
            append("\"android\":{")
            append("\"version\":\"0.5.0\",")
            append("\"versionCode\":$versionCode,")
            append("\"size\":$size,")
            append("\"url\":$url,")
            append("\"sha256\":$sha")
            append("}")
        }
        append("}}")
    }

    @Test
    fun `a good manifest names the build and where to get it`() {
        val parsed = UpdateManifest.parse(manifest(), allowFile = false)

        assertNotNull(parsed)
        val release = parsed!!.android
        assertNotNull(release)
        assertEquals("0.5.0", parsed.version)
        assertEquals("0.5.0", release!!.version)
        assertEquals(7L, release.versionCode)
        assertEquals(24_310_000L, release.size)
        assertEquals(hash, release.sha256)
    }

    @Test
    fun `a newer code is offered and an equal or older one is not`() {
        val parsed = UpdateManifest.parse(manifest(), allowFile = false)!!

        assertEquals(7L, UpdateManifest.newer(parsed, 6L)?.versionCode)
        assertNull(UpdateManifest.newer(parsed, 7L))
        assertNull(UpdateManifest.newer(parsed, 8L))
    }

    @Test
    fun `a manifest with no android block is readable and offers nothing`() {
        val parsed = UpdateManifest.parse(manifest(withAndroid = false), allowFile = false)

        assertNotNull(parsed)
        assertEquals("0.5.0", parsed!!.version)
        assertNull(parsed.android)
        assertNull(UpdateManifest.newer(parsed, 1L))
    }

    @Test
    fun `a string version code is a typo, not a number to coerce`() {
        val parsed = UpdateManifest.parse(
            manifest(versionCode = "\"7\""),
            allowFile = false,
        )

        // The file itself is still a release list for other platforms; only
        // this phone's entry is unusable.
        assertNotNull(parsed)
        assertNull(parsed!!.android)
    }

    @Test
    fun `a hash that is not sixty four hex characters offers nothing`() {
        val short = UpdateManifest.parse(manifest(sha = "\"abc\""), allowFile = false)
        val notHex = UpdateManifest.parse(
            manifest(sha = "\"${"z".repeat(64)}\""),
            allowFile = false,
        )

        assertNull(short!!.android)
        assertNull(notHex!!.android)
    }

    @Test
    fun `a missing checksum offers nothing`() {
        // The key is absent from the entry entirely: the entry is not a release.
        val raw = manifest().replace(",\"sha256\":\"$hash\"", "")
        val parsed = UpdateManifest.parse(raw, allowFile = false)

        assertNull(parsed!!.android)
    }

    @Test
    fun `a zero or negative code is not an update`() {
        assertNull(UpdateManifest.parse(manifest(versionCode = "0"), false)!!.android)
        assertNull(UpdateManifest.parse(manifest(versionCode = "-2"), false)!!.android)
    }

    @Test
    fun `a zero size is not a file anyone can install`() {
        assertNull(UpdateManifest.parse(manifest(size = "0"), false)!!.android)
    }

    @Test
    fun `an https link is required unless a debug build allows a local file`() {
        val http = manifest(url = "\"http://example.test/Flit.apk\"")
        val file = manifest(url = "\"file:///sdcard/Android/data/dev.flit.android/files/Flit.apk\"")

        assertNull(UpdateManifest.parse(http, allowFile = true)!!.android)
        assertNull(UpdateManifest.parse(file, allowFile = false)!!.android)
        assertEquals(
            "0.5.0",
            UpdateManifest.parse(file, allowFile = true)!!.android?.version,
        )
    }

    @Test
    fun `text that is not json, or names no version at all, is not a manifest`() {
        assertNull(UpdateManifest.parse("not json", allowFile = false))
        assertNull(UpdateManifest.parse("{}", allowFile = false))
        assertNull(UpdateManifest.parse("{\"platforms\":{}}", allowFile = false))
    }

    @Test
    fun `the android entry may inherit the version at the top`() {
        val raw = """
            {
              "version": "0.5.0",
              "platforms": {
                "android": {
                  "versionCode": 7,
                  "size": 24310000,
                  "url": "https://example.test/Flit.apk",
                  "sha256": "$hash"
                }
              }
            }
        """.trimIndent()

        val parsed = UpdateManifest.parse(raw, allowFile = false)

        assertNotNull(parsed)
        assertEquals("0.5.0", parsed!!.android?.version)
        assertEquals("0.5.0", parsed.version)
    }

    @Test
    fun `an entry for another platform is ignored, not an error`() {
        val raw = """
            {
              "version": "0.5.0",
              "platforms": {
                "windows-x86_64": {
                  "version": "0.5.0",
                  "url": "https://example.test/Flit.exe",
                  "sha256": "$hash"
                }
              }
            }
        """.trimIndent()

        val parsed = UpdateManifest.parse(raw, allowFile = false)
        assertNotNull(parsed)
        assertNull(parsed!!.android)
    }
}
