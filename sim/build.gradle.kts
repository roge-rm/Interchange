import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The world and everything that happens in it. Plain Kotlin with no UI or
// platform code, so the whole simulation can be tested on the JVM:
// ./gradlew :sim:jvmTest
plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    jvm {
        compilerOptions { jvmTarget = JvmTarget.JVM_11 }
    }

    @OptIn(ExperimentalWasmDsl::class)
    wasmJs { nodejs() }

    sourceSets {
        wasmJsMain.dependencies {
            implementation(libs.kotlinx.coroutines.core)
            implementation(npm("pako", "2.1.0"))
        }
        // The base pack's data goes in as resources, base/manifest.json and base/vehicles.json.
        jvmMain {
            resources.srcDir(rootProject.file("packs"))
            resources.include("base/*.json")
        }
        wasmJsTest.dependencies { implementation(kotlin("test")) }

        jvmTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

// -Pinterchange.* is passed on to the tests, for the slow balance runs such as PlayerRun.
tasks.withType<Test>().configureEach {
    val asked = providers.gradlePropertiesPrefixedBy("interchange.").get()
    for ((k, v) in asked) systemProperty(k, v.toString())
    // A 4096 map and a loaded copy of it take about 2 GB.
    maxHeapSize = "3g"
    if (asked.isNotEmpty()) {
        maxHeapSize = "6g"
        // The runs write their tables outside the task's outputs, so they always run.
        outputs.cacheIf { false }
        outputs.upToDateWhen { false }
    }
}
