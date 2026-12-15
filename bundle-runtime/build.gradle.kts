import java.util.UUID

plugins { alias(libs.plugins.androidApplication) }

val checkout = rootProject.file(providers.gradleProperty("neluaCheckout").orElse("../NeLuaJ+").get())
val template = providers.gradleProperty("neluaBuildTemplate").orNull == "true"
val bundle = providers.gradleProperty("neluaBundle").orNull?.let { rootProject.file(it) }
val hybrid = providers.gradleProperty("neluaHybridSources").orNull?.let { rootProject.file(it) }
require(listOf(template, bundle != null, hybrid != null).count { it } == 1) {
    "Choose exactly one of template, verified bundle or hybrid Lua sources"
}
val host = rootProject.file(providers.gradleProperty("neluaHostJar").get())
val generated = layout.buildDirectory.dir("generated/verified")
val verifier = tasks.register<JavaCompile>("compileVerifier") {
    source(checkout.resolve("compiler/src/main/java/com/nekolaska/artifact/BundleReader.java"),
        file("tools/StageBundle.java"))
    classpath = files()
    options.release.set(8)
    destinationDirectory.set(layout.buildDirectory.dir("verifier"))
}
val verify = if (bundle == null) null else tasks.register<JavaExec>("stageBundle") {
    classpath = files(verifier.flatMap { it.destinationDirectory })
    mainClass.set("StageBundle")
    args(requireNotNull(bundle).absolutePath, generated.get().asFile.absolutePath)
    // The reader checks the complete directory including unlisted paths on every invocation.
    outputs.dir(generated)
    outputs.upToDateWhen { false }
}
// Local source experiment only. Never accept Class/DEX files from an IDE snapshot or bundle.
val hybridRun = layout.buildDirectory.dir("generated/hybrid/${UUID.randomUUID()}")
val staging = hybridRun.map { it.dir("output") }
val hybridJar = if (hybrid == null) null else {
    val sources = requireNotNull(hybrid)
    val tools = checkout.resolve("compiler/build/install/compiler/lib")
    val stage = tasks.register<JavaExec>("compileHybridModules") {
        classpath = fileTree(tools) { include("*.jar") }
        mainClass.set("com.nekolaska.compiler.ApplicationCompiler")
        javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(21)) })
        val output = staging.get().asFile
        args(sources.absolutePath, output.absolutePath, "--hybrid")
        outputs.dir(hybridRun)
        outputs.upToDateWhen { false }
        doFirst {
            require(tools.isDirectory) { "Run :compiler:installDist in the IDE checkout first" }
        }
        doLast { logger.lifecycle(output.resolve("targets.tsv").readText()) }
    }
    tasks.named("preBuild").configure { dependsOn(stage) }
    tasks.register<Jar>("hybridClasses") {
        dependsOn(stage)
        from(staging.map { it.dir("classes") })
        archiveFileName.set("nelua-generated.jar")
    }
}
android {
    namespace = "com.nekolaska.bundle"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "com.nekolaska.nelua.standalone"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "experiment"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    sourceSets["main"].apply {
        java.srcDir(checkout.resolve("runtime-host/src/android/java"))
        if (bundle != null) assets.setSrcDirs(listOf(generated))
        if (hybrid != null) assets.setSrcDirs(listOf(staging.map { it.dir("assets") }))
    }
}
if (verify != null) tasks.named("preBuild").configure { dependsOn(requireNotNull(verify)) }
dependencies {
    implementation(files(host))
    hybridJar?.let { implementation(files(it.flatMap { jar -> jar.archiveFile })) }
}
