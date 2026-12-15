package com.nekolaska.apk

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.ResultReceiver
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.nekolaska.language.RunSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Same-signature handoff. No shared-storage permission is needed to compile, export or install. */
class NeLuaPackActivity : ComponentActivity() {
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var actions: LinearLayout
    private var artifact: PhonePack.Result? = null
    private val mime = "application/vnd.android.package-archive"
    private val installPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (packageManager.canRequestPackageInstalls()) install() else status.text = "未授权安装，可另存为 APK"
    }
    private val export = registerForActivityResult(ActivityResultContracts.CreateDocument(mime)) { uri ->
        val file = artifact?.apk ?: return@registerForActivityResult
        if (uri != null) lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    requireNotNull(contentResolver.openOutputStream(uri, "wt")).use { output ->
                        file.inputStream().use { it.copyTo(output) }
                    }
                }
                status.text = "已导出 APK"
            } catch (ex: Exception) {
                if (ex is CancellationException) throw ex
                status.text = "导出失败\n${ex.message}"
            }
        }
    }

    private fun install() {
        val file = artifact?.apk ?: return
        try {
            if (!packageManager.canRequestPackageInstalls()) {
                installPermission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
                return
            }
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (ex: Exception) {
            status.text = "无法启动安装器\n${ex.message}"
        }
    }

    private fun label(value: String, size: Float) = TextView(this).apply {
        textSize = size
        text = value
        setTextIsSelectable(true)
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val pad = (24 * resources.displayMetrics.density).toInt()
        actions = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 3, pad, pad * 2)
        }
        setContentView(ScrollView(this).apply { addView(actions) })
        actions.addView(label("NeLua Builder", 28f))
        progress = ProgressBar(this)
        actions.addView(progress)
        status = label("正在编译模块、合并资源和验证签名…", 17f)
        status.setPadding(0, pad, 0, pad)
        actions.addView(status)
        if (state != null) {
            progress.visibility = View.GONE
            status.text = "打包会话已中断，请从 IDE 重新发起"
            return
        }
        val source = intent.data
        @Suppress("DEPRECATION")
        val reply = intent.getParcelableExtra<ResultReceiver>("reply")
        lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val snapshot = try {
                        require(source != null && source.scheme == "content" &&
                            source.authority == "github.znzsofficial.neluaj.fileprovider") { "需要来自 IDE 的工程快照" }
                        requireNotNull(contentResolver.openInputStream(source)).buffered().use { RunSnapshot.read(it) }
                    } finally {
                        reply?.send(0, null)
                    }
                    PhonePack.build(applicationContext, snapshot)
                }
                artifact = result
                val app = result.identity
                status.text = "已验证 APK · 实验签名"
                actions.addView(label(result.name, 22f))
                actions.addView(label("${app.packageName}\n${app.versionName}  (${app.versionCode})\n\nSHA-256\n${result.hash}\n", 14f))
                actions.addView(Button(this@NeLuaPackActivity).apply {
                    text = "安装 APK"
                    setOnClickListener { install() }
                })
                actions.addView(Button(this@NeLuaPackActivity).apply {
                    text = "另存为"
                    setOnClickListener { export.launch("${app.packageName}-${app.versionCode}.apk") }
                })
            } catch (ex: Exception) {
                if (ex is CancellationException) throw ex
                status.text = "打包失败\n${ex.message ?: ex.javaClass.simpleName}"
            } finally {
                progress.visibility = View.GONE
            }
        }
    }
}
