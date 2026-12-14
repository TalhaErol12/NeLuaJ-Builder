package com.nekolaska.apk

import com.nekolaska.data.BuildOptions
import com.nekolaska.data.LuaCompileMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DecompileCacheTest {
    @get:Rule val temp = TemporaryFolder()

    private val options = BuildOptions(
        luaMode = LuaCompileMode.AS_IS, deDex = false, skipSmaliComment = false, skipDexDebug = false,
        keepIcon = true, keepOpt = true, keepAService = true, keepWService = true,
        keepLuaService = false, keepNotificationService = true, v1 = true, v2 = true, v3 = false, v4 = false
    )

    @Test
    fun switchingBasesAndUpgradingAtTheSamePathRequiresAFreshDecode() {
        val full = frozen("com.example.full", 1, "full-v1")
        val standard = frozen("com.example.standard", 1, "lite-v1")
        val update = frozen("com.example.standard", 2, "lite-v2")
        val repack = frozen("com.example.standard", 2, "lite-v3")
        assertEquals(standard.sourcePath, update.sourcePath)
        assertEquals(standard.file.length(), update.file.length())
        assertEquals(update.identity, repack.identity)
        for (base in listOf(full, standard, update, repack, full)) {
            decode(base, cold = true)
            decode(base, cold = false)
        }
        decode(full.copy(sourcePath = "/elsewhere/base.apk"), cold = true)
    }

    @Test
    fun onlyOptionsUsedByTheDecoderInvalidateTheBase() {
        val base = frozen("com.example.app", 1, "base")
        decode(base, cold = true)
        decode(base, cold = false, options.copy(
            skipSmaliComment = true, skipDexDebug = true, keepOpt = false, luaMode = LuaCompileMode.DEBUG
        ))
        val smali = options.copy(deDex = true)
        decode(base, cold = true, smali)
        decode(base, cold = false, smali.copy(luaMode = LuaCompileMode.STRIPPED))
        decode(base, cold = true, smali.copy(skipSmaliComment = true))
        decode(base, cold = true, smali.copy(skipSmaliComment = true, skipDexDebug = true))
    }

    @Test
    fun damagedInventoryOrTreeIsReplacedAndThenReusable() {
        val base = frozen("com.example.app", 1, "base")
        val cached = BuildWorkspace.decompileCache(temp.root)
        val marker = BuildWorkspace.decompileCacheMarker(temp.root)
        decode(base, cold = true)
        fun recoverAfter(damage: () -> Unit) {
            damage()
            decode(base, cold = true)
            decode(base, cold = false)
        }
        recoverAfter { marker.writeText("format=1\n") }
        recoverAfter { marker.appendText("\nbad=\\uZZZZ") }
        recoverAfter {
            assertTrue(marker.delete())
            assertTrue(marker.mkdir())
            marker.resolve("stale").writeText("stale")
        }
        recoverAfter { cached.resolve("extra").writeText("unlisted") }
        recoverAfter {
            val file = cached.resolve("payload")
            assertTrue(file.delete())
            assertTrue(file.mkdir())
        }
        recoverAfter { cached.resolve("payload").writeText("xxxx") }
        recoverAfter { assertTrue(cached.resolve("AndroidManifest.xml").delete()) }
    }

    private fun frozen(pkg: String, version: Long, contents: String): FrozenBaseApk {
        val file = temp.newFile().apply { writeText(contents) }
        return FrozenBaseApk(file, ApkIdentity(pkg, null, version), "/$pkg/base.apk", 1, sha256(file) {}, 0, 28)
    }

    // Fake only APKEditor. The production cache copies, hashes and checks each fresh workspace.
    private fun decode(base: FrozenBaseApk, cold: Boolean, settings: BuildOptions = options) {
        val editor = Editor(temp.root, temp.newFolder()) {}
        val decoded = editor.cacheDir
        var calls = 0
        editor.decodeBase(base, settings, {}) {
            calls++
            assertTrue(decoded.mkdir())
            decoded.resolve("AndroidManifest.xml").writeText(base.identity.packageName)
            base.file.copyTo(decoded.resolve("payload"))
        }
        assertEquals(if (cold) 1 else 0, calls)
        assertEquals(base.identity.packageName, decoded.resolve("AndroidManifest.xml").readText())
        assertEquals(base.file.readText(), decoded.resolve("payload").readText())
        assertFalse(decoded.resolve("extra").exists())
    }
}
