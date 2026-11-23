plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.kotlin.multiplatform.library) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.compose.multiplatform) apply false
}

// interchange.buildRoot in ~/.gradle/gradle.properties moves every module's build
// folder there, one folder per checkout. Without it everything builds in the
// usual place. The root build/ (renders, release/) stays where it is.
providers.gradleProperty("interchange.buildRoot").orNull?.let { root ->
    val base = File(root, rootDir.name)
    subprojects {
        layout.buildDirectory.set(File(base, path.removePrefix(":").replace(':', '/')))
    }
}
