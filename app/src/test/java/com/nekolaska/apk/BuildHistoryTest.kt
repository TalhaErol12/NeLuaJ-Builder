package com.nekolaska.apk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Properties

class BuildHistoryTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun keepsTheMostRecentRecordsInABoundedList() {
        val storage = temporary.newFolder("storage")
        val builds = storage.resolve("LuaJ/Builds").apply { mkdirs() }
        for (number in 1..HISTORY_LIMIT + 2) {
            exportFixture(builds, "build-$number.apk", "Demo", 100000L + number * 2000)
        }

        val entries = readBuildHistory(storage, "Demo", null) {}
        assertEquals(HISTORY_LIMIT, entries.size)
        assertEquals("build-${HISTORY_LIMIT + 2}.apk", entries.first().target.apkName)
        assertEquals("build-3.apk", entries.last().target.apkName)
    }

    @Test
    fun sameNameAndPackageNeverOverrideADifferentRecordedPath() {
        val storage = temporary.newFolder("storage")
        val builds = storage.resolve("LuaJ/Builds").apply { mkdirs() }
        fun projectPath(parent: String): String {
            val folder = storage.resolve("LuaJ/Projects/$parent/Demo").apply { mkdirs() }
            return historyProjectPath(resolveSelectedProject(folder, storage), storage)
        }
        val first = projectPath("甲")
        val second = projectPath("乙")
        assertEquals("甲/Demo", first)
        assertEquals("乙/Demo", second)
        exportFixture(builds, "first.apk", first, 10000)
        exportFixture(builds, "second.apk", second, 20000)
        exportFixture(builds, "flat.apk", "Demo", 30000)
        exportFixture(builds, "blank.apk", "", 40000)
        exportFixture(builds, "alias.apk", "乙/../甲/Demo", 50000)

        for ((path, apk) in listOf(first to "first.apk", second to "second.apk")) {
            val entry = readBuildHistory(storage, path, "com.example.app") {}.single()
            assertEquals(apk, entry.target.apkName)
            assertEquals(path, entry.projectPath)
            assertFalse(entry.packageChanged)
        }
    }

    @Test
    fun reusedPathKeepsEarlierPackagesDistinctFromLegacyPackageMatches() {
        val storage = temporary.newFolder("storage")
        val builds = storage.resolve("LuaJ/Builds").apply { mkdirs() }
        exportFixture(builds, "earlier.apk", "Demo", 10000)
        exportFixture(builds, "legacy.apk", null, 20000)
        val earlier = readBuildHistory(storage, "Demo", "com.example.replacement") {}.single()
        assertEquals("earlier.apk", earlier.target.apkName)
        assertEquals("Demo", earlier.projectPath)
        assertTrue(earlier.packageChanged)
        assertFalse(readBuildHistory(storage, "Demo", null) {}.single().packageChanged)

        val legacy = readBuildHistory(storage, "Elsewhere", "com.example.app") {}.single()
        assertEquals("legacy.apk", legacy.target.apkName)
        assertNull(legacy.projectPath)
        assertFalse(legacy.packageChanged)
        assertTrue(readBuildHistory(storage, "Elsewhere", null) {}.isEmpty())
    }

    @Test
    fun readsLegacyReceiptsAndIgnoresUnfinishedUnrelatedOrMalformedExports() {
        val storage = temporary.newFolder("storage")
        assertTrue(readBuildHistory(storage, "Demo", "com.example.app") {}.isEmpty())
        val builds = storage.resolve("LuaJ/Builds").apply { mkdirs() }
        val legacy = exportFixture(builds, "old.apk", owner = null, time = 10000)
        val newer = exportFixture(builds, "new.apk", owner = "Demo", time = 20000)
        exportFixture(builds, "other.apk", owner = "Other", time = 30000)
        exportFixture(builds, "unfinished.apk", owner = "Demo", time = 30000).delete()
        exportFixture(builds, "modified.apk", owner = "Demo", time = 30000).appendText("larger")
        exportFixture(builds, "redirected.apk", owner = "Demo", time = 30000).let { apk ->
            val receipt = apk.resolveSibling(apk.name + BUILD_RECORD_SUFFIX)
            receipt.appendText("\noutput.apk=../${legacy.name}\n")
        }
        exportFixture(builds, "malformed.apk", owner = "Demo", time = 30000).let { apk ->
            apk.resolveSibling(apk.name + BUILD_RECORD_SUFFIX).writeText("output.apk=\\uZZZZ")
        }

        val entries = readBuildHistory(storage, "Demo", "com.example.app") {}
        assertEquals(listOf(newer.name, legacy.name), entries.map { it.target.apkName })
        assertEquals(listOf(newer.name), readBuildHistory(storage, "Demo", null) {}.map { it.target.apkName })
        assertEquals("com.example.base", entries.first().base.packageName)
        assertEquals("2.0", entries.first().target.app.versionName)
    }

    private fun exportFixture(builds: File, name: String, owner: String?, time: Long): File {
        val apk = builds.resolve(name).apply { writeText(name) }
        val record = Properties().apply {
            setProperty("app.packageName", "com.example.app")
            setProperty("app.versionName", "2.0")
            setProperty("app.versionCode", "2")
            setProperty("base.packageName", "com.example.base")
            setProperty("base.versionCode", "72")
            setProperty("output.apk", name)
            setProperty("output.apk.sha256", sha256(apk) {})
            setProperty("signing.certificate.sha256", "ab".repeat(32))
            setProperty("signing.schemes", "V1,V2")
            if (owner != null) {
                setProperty("project.path", owner)
                setProperty("output.apk.bytes", apk.length().toString())
            }
        }
        apk.resolveSibling(name + BUILD_RECORD_SUFFIX).outputStream().use { record.store(it, null) }
        assertTrue(apk.setLastModified(time))
        return apk
    }
}
