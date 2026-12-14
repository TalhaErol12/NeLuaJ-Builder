package com.nekolaska.apk

import com.nekolaska.data.BuildOptions
import com.nekolaska.data.LuaCompileMode
import com.nekolaska.utils.CompileUtil
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.luaj.LuaError
import org.luaj.compiler.DumpState
import org.luaj.lib.jse.JsePlatform
import java.io.File

class LuaCompileModeTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val script = """
        local function outer()
            local function nested()
                error('marker')
            end
            nested()
        end
        outer()
    """.trimIndent()

    private fun freeze(project: File, mode: LuaCompileMode): FrozenProject {
        val workspace = temp.newFolder()
        val root = workspace.resolve("project")
        snapshotProject(project, root)
        val output = workspace.resolve("compiled").takeUnless { mode == LuaCompileMode.AS_IS }
        return FrozenProject(root, keepIcon = true, compiledLua = output, luaMode = mode)
    }

    // Execute only these fixed test fixtures. The preflight loader never calls the project.
    private fun errorMessage(file: File, name: String): String {
        val globals = JsePlatform.debugGlobals()
        val chunk = file.inputStream().buffered().use { globals.load(it, "@$name", "bt", globals) }
        return assertThrows(LuaError::class.java) { chunk.call() }.message.orEmpty()
    }

    @Test
    fun comparesEntryModuleAndConfigWithoutChangingProjectOrSnapshot() {
        val project = temp.newFolder().canonicalFile
        val config = "package_name = 'com.example.app'\ncustom_setting = must_not_run()\n"
        val sources = mapOf("init.lua" to config, "main.lua" to script, "sub/module.lua" to script)
        for ((name, text) in sources) {
            val file = project.resolve(name)
            file.parentFile!!.mkdirs()
            file.writeText(text)
        }
        for (mode in LuaCompileMode.entries) {
            val frozen = freeze(project, mode)
            assertTrue(frozen.hasLaunchScript)
            assertEquals("com.example.app", frozen.prepareInitConfig("Demo", 0).packageName)
            frozen.prepareLua(0) {}
            val assets = temp.newFolder()
            frozen.copyAssets(assets) {}
            for ((name, text) in sources) {
                assertArrayEquals(text.toByteArray(), project.resolve(name).readBytes())
                assertArrayEquals(text.toByteArray(), frozen.root.resolve(name).readBytes())
                val output = assets.resolve(name)
                val prototype = CompileUtil.loadScript(output, name, stripBom = false)
                when (mode) {
                    LuaCompileMode.AS_IS -> assertArrayEquals(text.toByteArray(), output.readBytes())
                    LuaCompileMode.DEBUG -> {
                        assertEquals(0x1b, output.inputStream().use { it.read() })
                        assertEquals("@$name", prototype.i.tojstring())
                        assertTrue(prototype.f.isNotEmpty())
                    }
                    LuaCompileMode.STRIPPED -> {
                        val legacy = temp.newFile().apply { writeText(text) }
                        CompileUtil.dump(legacy)
                        assertArrayEquals(legacy.readBytes(), output.readBytes())
                        assertTrue(prototype.f.isEmpty())
                    }
                }
                if (name == "init.lua") continue
                val message = errorMessage(output, name)
                assertTrue(message, message.contains("marker"))
                assertEquals(message, mode != LuaCompileMode.STRIPPED, message.contains("$name:3"))
                assertFalse(message, message.contains(temp.root.path))
            }
        }
    }

    @Test
    fun debugReplacesEmbeddedSourcePathsButCannotRecoverMissingLineNumbers() {
        val project = temp.newFolder().canonicalFile
        val globals = JsePlatform.standardGlobals()
        val prototype = globals.load(script, "@/old/host/absolute.lua").checkclosure().c
        for (stripped in listOf(false, true)) {
            val name = if (stripped) "stripped.lua" else "main.lua"
            project.resolve(name).outputStream().use { DumpState.dump(prototype, it, stripped) }
        }
        val binary = project.resolve("main.lua").copyTo(project.resolve("preserved.luac"))
        val frozen = freeze(project, LuaCompileMode.DEBUG)
        frozen.prepareLua(0) {}
        val assets = temp.newFolder()
        frozen.copyAssets(assets) {}
        assertArrayEquals(binary.readBytes(), assets.resolve(binary.name).readBytes())
        assertArrayEquals(binary.readBytes(), project.resolve("main.lua").readBytes())
        for (name in listOf("main.lua", "stripped.lua")) {
            val output = assets.resolve(name)
            val root = CompileUtil.loadScript(output, "other.lua", stripBom = false)
            for (function in listOf(root, root.e.single(), root.e.single().e.single())) {
                assertEquals("@$name", function.i.tojstring())
                assertEquals(name == "stripped.lua", function.f.isEmpty())
            }
            val message = errorMessage(output, "other.lua")
            assertFalse(message, message.contains("/old/host"))
            assertEquals(message, name == "main.lua", message.contains("$name:3"))
        }
    }

    @Test
    fun legacyOptionsAndReceiptsRemainCompatible() {
        fun legacy(compile: Boolean) = BuildOptions(
            compileLua = compile, deDex = false, skipSmaliComment = false, skipDexDebug = false,
            keepIcon = true, keepOpt = false, keepAService = false, keepWService = false,
            keepLuaService = true, keepNotificationService = false, v1 = false, v2 = true, v3 = false, v4 = false
        )
        val modes = mapOf(
            legacy(false) to "as_is",
            legacy(true) to "stripped",
            legacy(false).copy(luaMode = LuaCompileMode.DEBUG) to "debug"
        )
        val project = temp.newFolder().canonicalFile
        project.resolve("init.lua").writeText("package_name = 'com.example.app'")
        val apk = temp.newFile().apply { writeText("test content") }
        val base = FrozenBaseApk(apk, ApkIdentity("com.example.base", "1", 1), apk.path, 0, sha256(apk) {}, 0, 26)
        for ((options, value) in modes) {
            val frozen = freeze(project, options.luaMode)
            val preflight = BuildPreflight(
                base, frozen, frozen.prepareInitConfig("Demo", 0), options, "a".repeat(64), "app.apk", "Demo"
            )
            val record = preflight.buildRecord(listOf("V2"))
            assertEquals(value, record.getProperty("lua.mode"))
            assertEquals((value != "as_is").toString(), record.getProperty("lua.precompiled"))
            if (value != "debug") record.remove("lua.mode")
            val storage = temp.newFolder().canonicalFile
            exportBuild(storage.resolve("LuaJ/Builds"), "app.apk", apk, null, record) {}
            val entry = readBuildHistory(storage, "Demo", "com.example.app") {}.single()
            assertEquals("app.apk", entry.target.apkName)
        }
    }
}
