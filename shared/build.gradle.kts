import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

// The map renderer, the screens and the input. The Android app (:app) depends
// on this. It's multiplatform so a desktop or browser build can share it later.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library) apply false
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

val hasAndroidSdk = rootProject.file("local.properties").exists() ||
    System.getenv("ANDROID_HOME") != null || System.getenv("ANDROID_SDK_ROOT") != null
if (hasAndroidSdk) apply(plugin = libs.plugins.android.kotlin.multiplatform.library.get().pluginId)

val synthOut = layout.buildDirectory.dir("web-synth")
val emsdk = File(System.getenv("EMSDK") ?: "${System.getProperty("user.home")}/.local/share/emsdk")
val buildSynth = tasks.register<Exec>("buildSynth") {
    inputs.dir(rootProject.file("app/src/main/cpp/synth"))
    inputs.dir(rootProject.file("web/synth"))
    outputs.dir(synthOut)
    val hasEmsdk = File(emsdk, "emsdk_env.sh").exists()
    onlyIf("Emscripten is installed") { hasEmsdk }
    commandLine(rootProject.file("web/synth/build.sh").absolutePath, synthOut.get().asFile.absolutePath)
}

val copyBaseData = tasks.register<Sync>("copyBrowserBaseData") {
    from(rootProject.file("packs")) { include("base/*.json") }
    into(layout.buildDirectory.dir("web-base-data"))
}

kotlin {
    if (hasAndroidSdk) extensions.configure<com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget>("android") {
        namespace = "com.rm.interchange.shared"
        compileSdk = 37
        minSdk = 27
        androidResources { enable = true }
        // Plain JVM tests of the map's pixel code: ./gradlew :shared:testAndroidHostTest
        withHostTest {}
    }

    jvm {
        compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21) }
    }

    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        outputModuleName = "interchange"
        browser { commonWebpackConfig { outputFileName = "interchange.js" } }
        binaries.executable()
    }

    sourceSets {
        jvmMain.dependencies {
            implementation(compose.desktop.common)
            implementation("org.lwjgl:lwjgl:3.3.6")
            implementation("org.lwjgl:lwjgl-glfw:3.3.6")
            implementation("org.lwjgl:lwjgl-opengl:3.3.6")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:${libs.versions.kotlinxCoroutines.get()}")
        }
        wasmJsMain {
            dependencies { implementation("org.jetbrains.kotlinx:kotlinx-browser:0.5.0") }
            resources.srcDir(files(copyBaseData))
            resources.srcDir(files(synthOut).builtBy(buildSynth))
        }
        commonMain.dependencies {
            api(project(":server"))
            implementation(libs.jb.compose.runtime)
            implementation(libs.jb.compose.foundation)
            implementation(libs.jb.compose.ui)
            implementation(libs.jb.compose.material3)
            implementation(libs.jb.compose.resources)
            implementation(libs.kotlinx.coroutines.core)
        }
        if (hasAndroidSdk) getByName("androidHostTest").dependencies {
            implementation(kotlin("test"))
        }
    }
}

compose.resources {
    packageOfResClass = "com.rm.interchange.res"
    publicResClass = false
}

val browserDistribution = layout.buildDirectory.dir("dist/wasmJs/productionExecutable")
tasks.matching { it.name == "wasmJsBrowserDistribution" }.configureEach {
    val output = browserDistribution
    doLast {
        val folder = output.get().asFile
        val assets = folder.listFiles().orEmpty().filter {
            it.name == "interchange.js" || (it.extension == "wasm" && it.name != "synth.wasm")
        }
        File(folder, "load-sizes.json").writeText(assets.sortedBy { it.name }
            .joinToString(",", "{", "}") { "\"${it.name}\":${it.length()}" })
    }
}

// The resource copy only adds and replaces files, so art taken out of composeResources would stay in the APK. Start
// each copy from an empty folder.
tasks.matching { it.name == "copyAndroidMainComposeResourcesToAndroidAssets" }.configureEach {
    doFirst { outputs.files.forEach { it.deleteRecursively() } }
}

// -Pinterchange.* is passed on to the host tests, for slow measures such as OverviewRun.
tasks.withType<Test>().configureEach {
    val asked = providers.gradlePropertiesPrefixedBy("interchange.").get()
    for ((k, v) in asked) systemProperty(k, v.toString())
    if (asked.isNotEmpty()) {
        maxHeapSize = "6g"
        outputs.cacheIf { false }
        outputs.upToDateWhen { false }
    }
}

plugins.withType<org.jetbrains.kotlin.gradle.targets.wasm.binaryen.BinaryenPlugin> {
    the<org.jetbrains.kotlin.gradle.targets.wasm.binaryen.BinaryenEnvSpec>().downloadBaseUrl.set(null as String?)
}
