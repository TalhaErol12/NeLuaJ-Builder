package com.nekolaska.apk

import com.nekolaska.data.InitConfigContract
import com.reandroid.app.AndroidManifest
import com.reandroid.arsc.chunk.xml.AndroidManifestBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BaseSdkTest {
    @get:Rule val temp = TemporaryFolder()

    private fun manifest() = AndroidManifestBlock().apply {
        setPackageName("org.example.base")
        getOrCreateApplicationElement()
    }

    @Test fun readsTheFrozenBinaryManifestIndependentOfItsTargetSdk() {
        val xml = temp.newFile("AndroidManifest.xml")
        manifest().apply {
            setMinSdkVersion(26)
            setTargetSdkVersion(33)
            refreshFull()
            writeBytes(xml)
        }
        val apk = temp.newFile("base.apk")
        ZipOutputStream(apk.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry(xml.name))
            xml.inputStream().use { it.copyTo(zip) }
        }
        assertEquals(26, frozenBaseMinSdk(readBuildManifest(apk), 26))
        assertEquals(26, frozenBaseMinSdk(readBuildManifest(apk), null))
    }

    @Test fun aMissingManifestFloorUsesOnlyTheSameArchiveMetadata() {
        val base = manifest()
        assertEquals(1, frozenBaseMinSdk(base, 1))
        assertNull(frozenBaseMinSdk(base, null))
        assertNull(frozenBaseMinSdk(base, 0))
        base.setTargetSdkVersion(34)
        assertEquals(1, frozenBaseMinSdk(base, 1))
    }

    @Test fun malformedOrConflictingFloorsAreNotGuessed() {
        val base = manifest().apply { setMinSdkVersion(26) }
        assertNull(frozenBaseMinSdk(base, 21))
        val extra = checkNotNull(base.documentElement).newElement("uses-sdk")
        extra.getOrCreateAndroidAttribute("minSdkVersion", AndroidManifest.ID_minSdkVersion)
            .setValueAsString("preview")
        assertNull(frozenBaseMinSdk(base, 26))
    }

    @Test fun sdkDefaultsInAFrozenLegacyProjectStayUnchanged() {
        val project = temp.newFolder("project")
        val source = "package_name = 'dev.example.project'\n"
        val init = project.resolve("init.lua").apply { writeText(source) }
        val config = FrozenProject(project, keepIcon = true, compiledLua = null)
            .prepareInitConfig("legacy", baseTryLoopTransferAbi = 0)
        assertEquals(21, config.minSDK)
        assertEquals(29, config.targetSDK)
        assertEquals(BaseSdkChange.MINIMUM, requiredSdkChange(26, config.minSDK, config.targetSDK))
        assertEquals(BaseSdkChange.BOTH, requiredSdkChange(30, config.minSDK, config.targetSDK))
        assertNull(requiredSdkChange(21, config.minSDK, config.targetSDK))
        assertEquals(source, init.readText())
    }

    @Test fun acceptsEqualAndHigherFloorsWithoutRequiringTheDeviceOrBuilderSdk() {
        assertNull(requiredSdkChange(26, 26, 33))
        assertNull(requiredSdkChange(26, 30, 34))
        assertEquals(BaseSdkChange.MINIMUM, requiredSdkChange(26, 25, 26))
        assertEquals(BaseSdkChange.BOTH, requiredSdkChange(26, 25, 25))
        val invalid = InitConfigContract.read(
            "package_name='dev.example.project'\nmin_sdk=30\ntarget_sdk=29", "invalid"
        )
        assertTrue(invalid.validationErrors().any { it.key == "target_sdk" })
    }
}
