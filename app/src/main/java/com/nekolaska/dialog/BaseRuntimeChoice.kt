package com.nekolaska.dialog

/** Keep the existing global package preference. Availability never changes the selection. */
internal enum class BaseRuntimeChoice {
    IDE, STANDARD, CUSTOM;

    fun preference(input: String): String? = when (this) {
        IDE -> null
        STANDARD -> STANDARD_PACKAGE
        CUSTOM -> input.trim().ifEmpty { null }
    }

    companion object {
        const val KEY = "baseApkPackage"
        private const val IDE_PACKAGE = "github.znzsofficial.neluaj"
        private const val STANDARD_PACKAGE = "$IDE_PACKAGE.standard"

        fun selected(stored: String?): String = stored ?: IDE_PACKAGE

        fun from(name: String) = when (name) {
            IDE_PACKAGE -> IDE
            STANDARD_PACKAGE -> STANDARD
            else -> CUSTOM
        }
    }
}
