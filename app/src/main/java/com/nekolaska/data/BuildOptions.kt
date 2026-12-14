package com.nekolaska.data

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

enum class LuaCompileMode(val recordValue: String) {
    AS_IS("as_is"),
    DEBUG("debug"),
    STRIPPED("stripped");

    companion object {
        fun fromLegacy(compileLua: Boolean) = if (compileLua) STRIPPED else AS_IS
    }
}

@Parcelize
data class BuildOptions(
    val luaMode: LuaCompileMode,
    val deDex: Boolean,
    val skipSmaliComment: Boolean,
    val skipDexDebug: Boolean,
    val keepIcon: Boolean,
    val keepOpt: Boolean,
    val keepAService: Boolean,
    val keepWService: Boolean,
    val keepLuaService: Boolean,
    val keepNotificationService: Boolean,
    val v1: Boolean,
    val v2: Boolean,
    val v3: Boolean,
    val v4: Boolean
) : Parcelable {
    // Keep old callers and receipts on the original two choices. Only the mode is parcelled.
    constructor(
        compileLua: Boolean, deDex: Boolean, skipSmaliComment: Boolean, skipDexDebug: Boolean,
        keepIcon: Boolean, keepOpt: Boolean, keepAService: Boolean, keepWService: Boolean,
        keepLuaService: Boolean, keepNotificationService: Boolean,
        v1: Boolean, v2: Boolean, v3: Boolean, v4: Boolean
    ) : this(
        LuaCompileMode.fromLegacy(compileLua), deDex, skipSmaliComment, skipDexDebug,
        keepIcon, keepOpt, keepAService, keepWService, keepLuaService, keepNotificationService,
        v1, v2, v3, v4
    )

    val compileLua: Boolean get() = luaMode != LuaCompileMode.AS_IS

    val signingSchemes: List<String>
        get() = listOfNotNull(
            "V1".takeIf { v1 },
            "V2".takeIf { v2 },
            "V3".takeIf { v3 },
            "V4".takeIf { v4 }
        )
}
