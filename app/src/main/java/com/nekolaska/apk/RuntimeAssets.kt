package com.nekolaska.apk

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.util.zip.ZipFile

/** APK-root assets owned by a runtime dependency, never the base's Lua project. */
internal object RuntimeAssets {
    // OkHttp 5 reads this exact path through AssetManager, even for offline domain lookups.
    private const val SUFFIX_LIST = "PublicSuffixDatabase.list"

    fun checkProject(base: File, project: File) {
        val candidate = project.resolve(SUFFIX_LIST)
        if (candidate.exists()) withSuffixList(base) { input -> checkMatch(candidate, input) }
    }

    // Read the frozen APK after restoring the cache: old cache entries already lost the list.
    fun restore(base: File, assets: File) = withSuffixList(base) { input ->
        val target = assets.resolve(SUFFIX_LIST)
        if (target.exists()) checkMatch(target, input) else Files.copy(input, target.toPath())
    }

    private fun withSuffixList(base: File, action: (InputStream) -> Unit) {
        ZipFile(base).use { zip ->
            val entry = zip.getEntry("assets/$SUFFIX_LIST") ?: return
            if (entry.isDirectory) return
            zip.getInputStream(entry).buffered().use(action)
        }
    }

    private fun checkMatch(candidate: File, source: InputStream) {
        if (candidate.isFile) candidate.inputStream().buffered().use { file ->
            while (true) {
                val byte = source.read()
                if (byte != file.read()) break
                if (byte == -1) return
            }
        }
        throw IOException("$SUFFIX_LIST conflicts with the base runtime. Rename the project file or folder.")
    }
}
