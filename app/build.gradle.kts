import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.HexFormat
import java.util.UUID

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.kotlinAndroid)
    id("org.jetbrains.kotlin.plugin.parcelize")
}

android {
    namespace = "com.nekolaska.Builder"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.nekolaska.Builder"
        minSdk = 26
        targetSdk = 37
        versionCode = 15
        versionName = "1.3.4"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
        // The optional VM JAR contains JDK 21 classes. Android output stays at JVM 17.
        jvmToolchain(if (providers.gradleProperty("neluaTemplate").isPresent) 21 else 17)
        compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
    applicationVariants.all {
        outputs.all {
            val currentDateTime = LocalDateTime.now()
            // 定义时间格式
            val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH_mm_ss")
            // 格式化时间并打印输出
            val formattedDateTime = currentDateTime.format(formatter)
            val ver = defaultConfig.versionName
            (this as com.android.build.gradle.internal.api.BaseVariantOutputImpl).outputFileName =
                "Builder-$formattedDateTime-$ver.APK";
        }
    }
}

// An explicit local experiment. Ordinary Debug and Release builds retain only the legacy path.
providers.gradleProperty("neluaTemplate").orNull?.let { template ->
    val checkout = rootProject.file(providers.gradleProperty("neluaCheckout").orElse("../NeLuaJ+").get())
    val hostJar = rootProject.file(providers.gradleProperty("neluaHostJar").get())
    val sourceApk = rootProject.file(template)
    require(sourceApk.isFile && hostJar.isFile) { "Build the Android host JAR and Runtime template first" }
    val staged = layout.buildDirectory.dir("generated/nelua-template")
    val stage = tasks.register<Sync>("stageNeLuaTemplate") {
        from(sourceApk) { rename { "nelua-template.apk" } }
        into(staged)
    }
    android.sourceSets.getByName("debug").apply {
        manifest.srcFile("src/nelua/AndroidManifest.xml")
        java.srcDirs("src/nelua/java", checkout.resolve("language/src/main/java"),
            checkout.resolve("phone-compiler/src/main/java"))
        res.srcDir("src/nelua/res")
        assets.srcDir(staged.get().asFile)
    }
    dependencies.add("debugImplementation", files(hostJar))
    tasks.matching { it.name == "mergeDebugAssets" }.configureEach { dependsOn(stage) }
}

// Clean only this invocation's private directories, after the worker has released APK handles.
val scratchRoot = providers.environmentVariable("NELUAJ_TEST_TEMP").orNull
    ?.takeIf { it.isNotBlank() }?.let { file(it) } ?: layout.buildDirectory.dir("test-scratch").get().asFile
val scratchRun = scratchRoot.resolve("neluaj-builder-${UUID.randomUUID()}")
val cleanTestScratch = tasks.register<Delete>("cleanTestScratch") { delete(scratchRun) }

// The legacy Luaj++ JAR omits StackMapTable entries. ART accepts it; local unit tests do not.
tasks.withType<Test>().configureEach {
    val scratch = scratchRun.resolve(name)
    doFirst {
        check(scratch.mkdirs() || scratch.isDirectory) { "Cannot create $scratch" }
        (this as Test).systemProperty("java.io.tmpdir", scratch.absolutePath)
    }
    finalizedBy(cleanTestScratch)
    jvmArgs("-noverify")
}

val luajppBaseline = file("libs/luajpp.jar")
val luajppOverlay = file("libs/luajpp-try-transfer.jar")
val luajppOverlayClasses = listOf(
    "org/luaj/Lua.class",
    "org/luaj/LuaClosure.class",
    "org/luaj/compiler/LexState.class",
    "org/luaj/compiler/FuncState.class"
)
val mergeLuajppCompiler = tasks.register<Jar>("mergeLuajppCompiler") {
    archiveFileName.set("luajpp-builder.jar")
    destinationDirectory.set(layout.buildDirectory.dir("generated/luajpp"))
    duplicatesStrategy = DuplicatesStrategy.FAIL
    from(zipTree(luajppBaseline)) { exclude(luajppOverlayClasses) }
    from(zipTree(luajppOverlay)) { include(luajppOverlayClasses) }

    // Recheck the complete input JARs, including the baseline classes filtered out above.
    inputs.files(luajppBaseline, luajppOverlay)
    doFirst {
        val pinnedInputs = mapOf(
            luajppBaseline to "8045621052ffa0ed5bb25ac3fdaafcea612234c7e9cb98f7c8d76da026e9cc8c",
            luajppOverlay to "68aa5566959ea099242fea22859eb66d9180611a32f1b43d6fbb6c3f6cc5fbb4"
        )
        for ((file, expectedSha256) in pinnedInputs) {
            val digest = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
            val actualSha256 = HexFormat.of().formatHex(digest)
            check(actualSha256 == expectedSha256) {
                "Unexpected SHA-256 for ${file.name}: $actualSha256. See docs/BuilderMaintenance.md."
            }
        }
    }
}

dependencies {
    implementation(fileTree("libs") {
        include("*.jar")
        exclude("luajpp.jar", "luajpp-try-transfer.jar")
    })
    implementation(files(mergeLuajppCompiler.flatMap { it.archiveFile }))

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.espresso.core)

    //AndroidX
    implementation(libs.core.ktx)
    implementation(libs.appcompat)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.annotation)
    implementation(libs.androidx.collection)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.fragment)
    implementation(libs.androidx.lifecycle.common)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.startup.runtime)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.transition)
    implementation(libs.androidx.window)

    //Material
    implementation(libs.material)

    implementation(libs.library)

    implementation(libs.coil)
    implementation(libs.coil.svg)
    implementation(libs.coil.gif)
}
