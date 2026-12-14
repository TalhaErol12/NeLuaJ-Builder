package com.nekolaska.dialog

import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.edit
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.nekolaska.Builder.R
import com.nekolaska.Builder.databinding.DialogSetBaseBinding
import com.nekolaska.MainActivity
import com.nekolaska.apk.baseSdkProblem
import com.nekolaska.apk.identity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal fun Context.selectedBasePackage(): String = BaseRuntimeChoice.selected(
    getSharedPreferences("config", Context.MODE_PRIVATE).getString(BaseRuntimeChoice.KEY, null)
)

internal fun Context.baseRuntimeSource(name: String, minSdk: Int, installed: Boolean = false): String {
    val label = when (BaseRuntimeChoice.from(name)) {
        BaseRuntimeChoice.IDE -> R.string.base_choice_ide
        BaseRuntimeChoice.STANDARD -> R.string.base_choice_standard
        BaseRuntimeChoice.CUSTOM -> R.string.base_choice_custom
    }
    val summary = if (installed) R.string.base_choice_installed else R.string.base_choice_summary
    return getString(summary, getString(label), minSdk)
}

// This is an installed-package preview only. Preflight checks the actual frozen APK.
@Suppress("DEPRECATION")
internal fun Context.baseRuntimePreview(name: String, minSdk: Int? = null, targetSdk: Int? = null): String {
    try {
        val info = packageManager.getPackageInfo(name, 0)
        val app = info.applicationInfo
        if (!info.splitNames.isNullOrEmpty() || !app?.splitSourceDirs.isNullOrEmpty()) {
            return getString(R.string.build_error_base_split, name)
        }
        val source = app?.sourceDir?.let(::File)
        if (app == null || source == null || !source.isFile || !source.canRead()) {
            return getString(R.string.build_error_base_source, name)
        }
        val identity = info.identity()
        val sdk = app.minSdkVersion
        if (sdk < 1) return getString(R.string.build_error_base_sdk_unknown, name)
        val customLabel = if (BaseRuntimeChoice.from(name) == BaseRuntimeChoice.CUSTOM) {
            packageManager.getApplicationLabel(app).toString().takeIf { it != name && it.isNotBlank() }
        } else null
        val build = getString(R.string.workflow_project_identity, name,
            identity.versionName ?: getString(R.string.build_no_version_name), identity.versionCode)
        val warning = if (minSdk != null && targetSdk != null) {
            baseSdkProblem(this, name, sdk, minSdk, targetSdk)
        } else null
        return listOfNotNull(baseRuntimeSource(name, sdk, installed = true), customLabel, build, warning)
            .joinToString("\n")
    } catch (_: PackageManager.NameNotFoundException) {
        return getString(R.string.base_choice_missing, name)
    } catch (_: SecurityException) {
        return getString(R.string.build_error_base_source, name)
    }
}

internal class BaseRuntimeDialog(private val activity: MainActivity) {
    fun show(minSdk: Int? = null, targetSdk: Int? = null, onClose: () -> Unit = {}) {
        val binding = DialogSetBaseBinding.inflate(activity.layoutInflater)
        val preferences = activity.getSharedPreferences("config", Context.MODE_PRIVATE)
        val current = activity.selectedBasePackage()
        val initial = BaseRuntimeChoice.from(current)
        binding.baseChoices.check(when (initial) {
            BaseRuntimeChoice.IDE -> R.id.base_ide
            BaseRuntimeChoice.STANDARD -> R.id.base_standard
            BaseRuntimeChoice.CUSTOM -> R.id.base_custom
        })
        if (initial == BaseRuntimeChoice.CUSTOM) binding.etDialogSetBase.setText(current)

        fun choice() = when (binding.baseChoices.checkedRadioButtonId) {
            R.id.base_ide -> BaseRuntimeChoice.IDE
            R.id.base_standard -> BaseRuntimeChoice.STANDARD
            else -> BaseRuntimeChoice.CUSTOM
        }
        fun preference() = choice().preference(binding.etDialogSetBase.text.toString())

        var preview: Job? = null
        fun refresh(typing: Boolean = false) {
            preview?.cancel()
            binding.customPackage.isVisible = choice() == BaseRuntimeChoice.CUSTOM
            val name = BaseRuntimeChoice.selected(preference())
            binding.runtimePreview.text = name
            preview = activity.lifecycleScope.launch {
                if (typing) delay(200)
                val text = withContext(Dispatchers.IO) { activity.baseRuntimePreview(name, minSdk, targetSdk) }
                binding.runtimePreview.text = text
            }
        }
        binding.baseChoices.setOnCheckedChangeListener { _, _ -> refresh() }
        binding.etDialogSetBase.doAfterTextChanged { refresh(typing = true) }
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.build_base_runtime)
            .setView(binding.root)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val selected = preference()
                preferences.edit {
                    if (selected == null) remove(BaseRuntimeChoice.KEY)
                    else putString(BaseRuntimeChoice.KEY, selected)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .setOnDismissListener {
                preview?.cancel()
                onClose()
            }
            .show()
        refresh()
    }
}
