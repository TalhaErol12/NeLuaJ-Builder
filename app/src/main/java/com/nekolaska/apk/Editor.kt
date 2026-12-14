package com.nekolaska.apk

import android.content.Context
import com.nekolaska.data.BuildOptions
import com.nekolaska.ktx.io.mkdirsIfNotExists
import com.reandroid.apkeditor.compile.Builder
import com.reandroid.apkeditor.decompile.Decompiler2
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.attribute.BasicFileAttributes
import java.util.Properties

fun interface LogCallback {
    operator fun invoke(msg: String)
}

class Editor(cacheRoot: File, workspace: File, val logCallback: LogCallback) {
    constructor(context: Context, workspace: File, logCallback: LogCallback) :
        this(context.cacheDir, workspace, logCallback)

    val cacheDir = workspace.resolve("decoded").mkdirsIfNotExists()

    /** 反编译缓存目录，用于跳过重复反编译 */
    private val decompileCache = BuildWorkspace.decompileCache(cacheRoot)
    private val decompileCacheMarker = BuildWorkspace.decompileCacheMarker(cacheRoot)

    internal fun decode(preflight: BuildPreflight, checkActive: () -> Unit): ManifestExpectation {
        val (base, project, config, options) = preflight
        project.checkFiles(checkActive)
        val apkFile = base.file
        if (!apkFile.isFile) {
            throw IOException("Base APK does not exist: ${apkFile.absolutePath}")
        }
        decodeBase(base, options, checkActive) {
            val args = mutableListOf("-i", apkFile.absolutePath, "-o", cacheDir.absolutePath, "-f")
            if (!options.deDex) args.add("-dex")
            else {
                if (options.skipSmaliComment) {
                    args.add("-comment-level")
                    args.add("off")
                }
                if (options.skipDexDebug) args.add("-no-dex-debug")
            }
            // load-dex 0 强制逐个解码 dex，避免 SmaliDecompiler 一次性加载全部 dex 导致 OOM
            args.add("-load-dex")
            args.add("0")
            Decompiler2.execute(logCallback, *args.toTypedArray())
        }

        checkActive()
        logCallback("Applying project manifest and resources...")
        val resources = DecodedApkResources.open(cacheDir, base.identity.packageName)
        val manifest = patchBuildManifest(
            cacheDir.resolve("AndroidManifest.xml"), preflight, resources
        ) { icon, roundIcon ->
            project.icon?.let { resources.replaceIcon(it, icon, roundIcon) }
        }
        resources.renamePackage(config.packageName)

        logCallback("Clearing assets...")
        clearAssets(cacheDir, keepDexOpt = options.keepOpt)

        logCallback("Copying project assets...")
        val assets = cacheDir.resolve("root/assets")
        project.copyAssets(assets, checkActive)
        RuntimeAssets.restore(apkFile, assets)

        if (project.welcome != null) {
            logCallback("Generating welcome screen...")
            WelcomeXml.apply(project.root, resources.directory)
        }
        return manifest
    }

    fun build(apkOutputPath: String, skipSmaliCache: Boolean = false) {
        logCallback("Building APK...")
        val args = mutableListOf("-i", cacheDir.absolutePath, "-o", apkOutputPath, "-f")
        if (skipSmaliCache) args.add("-no-cache")
        Builder.execute(logCallback, *args.toTypedArray())
    }

    private fun clearAssets(decodedRoot: File, keepDexOpt: Boolean) {
        val folder = decodedRoot.resolve("root/assets")
        if (!folder.exists()) return
        val assets = folder.listFiles() ?: throw IOException("Cannot read decoded assets: ${folder.absolutePath}")
        for (file in assets) {
            if (keepDexOpt && file.name == "dexopt") continue
            if (!file.deleteRecursively()) throw IOException("Cannot remove decoded asset: ${file.absolutePath}")
        }
    }

    /** Cache only the decoded base, before applying project files or build-specific overrides. */
    internal fun decodeBase(
        base: FrozenBaseApk,
        options: BuildOptions,
        checkActive: () -> Unit,
        decompile: () -> Unit
    ) {
        checkActive()
        val cacheKey = decompileCacheKey(base, options)
        val started = System.nanoTime()
        if (restoreDecompileCache(cacheKey, checkActive)) {
            logCallback("Restored from decompile cache.")
            logCallback("Cache restore: ${(System.nanoTime() - started) / 1_000_000} ms")
        } else {
            clearCacheEntry(cacheDir)
            logCallback("Decompiling base APK...")
            val decodeStarted = System.nanoTime()
            decompile()
            logCallback("Base decode: ${(System.nanoTime() - decodeStarted) / 1_000_000} ms")

            checkActive()
            clearAssets(cacheDir, keepDexOpt = true)
            logCallback("Caching decompiled result...")
            val cacheStarted = System.nanoTime()
            try {
                saveDecompileCache(cacheKey, checkActive)
                logCallback("Cache write: ${(System.nanoTime() - cacheStarted) / 1_000_000} ms")
            } catch (_: IOException) {
                checkActive()
                logCallback("Could not store decompile cache. Continuing with the decoded base.")
            }
        }
    }

    private fun decompileCacheKey(base: FrozenBaseApk, options: BuildOptions): Map<String, String> = buildMap {
        put("format", "2")
        put("base.path", base.sourcePath)
        put("base.size", base.file.length().toString())
        put("base.sha256", base.sha256)
        put("deDex", options.deDex.toString())
        if (options.deDex) put("smali", "${options.skipSmaliComment},${options.skipDexDebug}")
    }

    private fun restoreDecompileCache(key: Map<String, String>, checkActive: () -> Unit): Boolean {
        val markerPath = decompileCacheMarker.toPath()
        if (!Files.isRegularFile(markerPath, NOFOLLOW_LINKS)) return false
        val marker = try {
            Properties().apply { Files.newInputStream(markerPath, NOFOLLOW_LINKS).use(::load) }
        } catch (_: IOException) {
            return false
        } catch (_: IllegalArgumentException) {
            return false
        }
        // Markers without an inventory (including the legacy format) cannot prove a complete restore.
        if (key.any { (name, value) -> marker.getProperty(name) != value }) return false
        return try {
            clearCacheEntry(cacheDir)
            val entries = readDecodedTree(decompileCache, cacheDir, checkActive)
            marker == cacheMarker(key, entries)
        } catch (_: IOException) {
            false // Android can remove cache files between reading the marker and copying the tree.
        }
    }

    private fun saveDecompileCache(key: Map<String, String>, checkActive: () -> Unit) {
        clearCacheEntry(decompileCacheMarker)
        clearCacheEntry(decompileCache)
        val pendingMarker = cacheDir.resolveSibling(decompileCacheMarker.name)
        try {
            val entries = readDecodedTree(cacheDir, decompileCache, checkActive)
            checkActive()
            pendingMarker.outputStream().use { output ->
                cacheMarker(key, entries).store(output, "Decoded APK cache")
            }
            Files.move(pendingMarker.toPath(), decompileCacheMarker.toPath(), ATOMIC_MOVE)
        } catch (error: Exception) {
            pendingMarker.delete()
            // The missing marker invalidates this partial copy. Preserve the
            // original failure (including cancellation) if cleanup also fails.
            try {
                clearCacheEntry(decompileCache)
            } catch (cleanup: IOException) {
                error.addSuppressed(cleanup)
            }
            throw error
        }
    }

    private fun cacheMarker(key: Map<String, String>, entries: Map<String, String>) = Properties().apply {
        for ((name, value) in key) setProperty(name, value)
        // A truncated marker must not validate a cache pruned by the same number of entries.
        setProperty("entry.count", entries.size.toString())
        for ((path, info) in entries) setProperty("entry/$path", info)
    }

    // Hash the same bytes we copy. A later eviction or same-length edit is
    // detected on restore, without a second walk of the entire Smali tree.
    private fun readDecodedTree(source: File, copyTo: File, checkActive: () -> Unit): Map<String, String> {
        val sourcePath = source.toPath()
        val targetPath = copyTo.toPath()
        val buffer = ByteArray(64 * 1024)
        val entries = mutableMapOf<String, String>()
        Files.walkFileTree(sourcePath, object : SimpleFileVisitor<Path>() {
            override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                checkActive()
                val relative = sourcePath.relativize(dir)
                Files.createDirectory(targetPath.resolve(relative))
                entries[relative.toString()] = "directory"
                return FileVisitResult.CONTINUE
            }

            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                checkActive()
                val relative = sourcePath.relativize(file)
                if (!attrs.isRegularFile) throw IOException("Unsupported decoded entry: $relative")
                val digest = hashFile(file, targetPath.resolve(relative), checkActive, attrs.size(), buffer)
                entries[relative.toString()] = "file:$digest"
                return FileVisitResult.CONTINUE
            }
        })
        if (entries["AndroidManifest.xml"]?.startsWith("file:") != true) {
            throw IOException("Decoded APK has no manifest")
        }
        return entries
    }

    // A damaged marker can itself be a directory. Never follow links when removing stale entries.
    private fun clearCacheEntry(entry: File) {
        val path = entry.toPath()
        if (Files.notExists(path, NOFOLLOW_LINKS)) return
        Files.walkFileTree(path, object : SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                Files.deleteIfExists(file)
                return FileVisitResult.CONTINUE
            }

            override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                if (exc != null) throw exc
                Files.deleteIfExists(dir)
                return FileVisitResult.CONTINUE
            }
        })
    }
}
