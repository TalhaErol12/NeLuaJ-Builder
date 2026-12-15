package com.nekolaska.apk

import android.content.Context
import android.graphics.BitmapFactory
import com.nekolaska.language.PhoneBundle
import com.reandroid.apk.ApkModule
import com.reandroid.archive.ByteInputSource
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipFile

/** Consumes only the private Android template and the immutable compiler result. */
internal object PhonePack {
    data class Result(val apk: File, val name: String, val identity: ApkIdentity, val hash: String)

    private const val ICON = "res/drawable/nelua_icon.png"
    private val packagePattern = Regex("""[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+""")

    suspend fun build(context: Context, snapshot: Map<String, ByteArray>): Result {
        val job = currentCoroutineContext()
        val config = JSONObject(requireNotNull(snapshot["nelua.json"]) { "缺少 nelua.json" }.decodeToString())
        val label = config.getString("appName").trim()
        require(label.length in 1..100 && label.none { it.isISOControl() }) { "应用名无效" }
        val id = config.getString("packageName")
        require(id.length <= 126 && packagePattern.matches(id) && id !in setOf(
            context.packageName, "github.znzsofficial.neluaj", "com.nekolaska.nelua.runner"
        )) { "应用包名无效" }
        val version = config.optString("versionName", "1.0")
        val code = config.optLong("versionCode", 1)
        require(version.length in 1..100 && version.none { it.isISOControl() } && code in 1L..2100000000L) {
            "应用版本无效"
        }
        val identity = ApkIdentity(id, version, code)
        val assets = PhoneBundle.compile(snapshot)
        val icon = config.optString("icon").takeIf(String::isNotBlank)?.let { path ->
            val bytes = requireNotNull(assets[path]) { "图标不存在 $path" }
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            require(options.outMimeType == "image/png" && options.outWidth in 1..2048 && options.outHeight in 1..2048) {
                "图标须为不超过 2048 × 2048 的 PNG"
            }
            bytes
        }
        job.ensureActive()
        val work = BuildWorkspace.create(context)
        try {
            val template = work.resolve("runtime.apk")
            context.assets.open("nelua-template.apk").use { input ->
                template.outputStream().use { input.copyTo(it) }
            }
            val unsigned = work.resolve("unsigned.apk")
            BuildWorkspace.mutex.withLock {
                ApkModule.loadApkFile(template).use { apk ->
                    apk.apkSignatureBlock = null
                    // The template is v2+ signed. Preserve the VM service provider and license files.
                    apk.removeInputSource("META-INF/MANIFEST.MF")
                    apk.removeDir("assets")
                    apk.packageName = id
                    apk.androidManifest.apply {
                        setApplicationLabel(label)
                        setVersionName(version)
                        setVersionCode(code.toInt())
                        setDebuggable(false)
                    }
                    apk.refreshManifest()
                    apk.refreshTable()
                    if (icon != null) {
                        requireNotNull(apk.removeInputSource(ICON)) { "模板未包含 $ICON" }
                        apk.add(ByteInputSource(icon, ICON))
                    }
                    for ((key, bytes) in assets) {
                        require(key.startsWith("assets/") && key.split('/').none { it in setOf(".", "..", "") })
                        apk.add(ByteInputSource(bytes, key))
                    }
                    apk.writeApk(unsigned)
                }
            }
            job.ensureActive()
            // Do not reuse or rotate the user's normal Builder release identity.
            val keys = context.filesDir.resolve("nelua-test-key").apply { mkdirs() }
            val signer = MySigner(keys, context.getSharedPreferences("nelua-test-key", Context.MODE_PRIVATE))
            val cert = signer.certificateSha256()
            val signed = work.resolve("result.apk")
            signer.start(unsigned.path, signed.path, expectedCertificateSha256 = cert)
            verifyHandoffApk(signed, identity, cert)
            require(readBuildManifest(signed).applicationLabelString == label) { "应用名校验失败" }
            ZipFile(signed).use { zip ->
                requireNotNull(zip.getEntry("META-INF/services/org.luajvm.spi.CoroutineThreads")) {
                    "Runtime 缺少 Android 协程服务"
                }
                for ((key, bytes) in assets + (icon?.let { mapOf(ICON to it) } ?: emptyMap())) {
                    job.ensureActive()
                    val entry = requireNotNull(zip.getEntry(key)) { "APK 缺少 $key" }
                    require(entry.size == bytes.size.toLong() &&
                        zip.getInputStream(entry).use { it.readBytes() }.contentEquals(bytes)) { "资源校验失败 $key" }
                }
            }
            val hash = sha256(signed) { job.ensureActive() }
            val dir = context.cacheDir.resolve("nelua-outputs").apply { mkdirs() }
            val expire = System.currentTimeMillis() - 24 * 3600000L
            dir.listFiles()?.filter { it.extension == "apk" && it.lastModified() < expire }?.forEach { it.delete() }
            val out = File.createTempFile("$id-$code-", ".apk", dir)
            if (!signed.renameTo(out)) {
                out.delete()
                error("无法保存已验证的 APK")
            }
            return Result(out, label, identity, hash)
        } finally {
            BuildWorkspace.release(work)
        }
    }
}
