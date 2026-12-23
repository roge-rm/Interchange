import java.net.URI
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin { jvmToolchain(21) }

val versionName = Regex("versionName = \"([^\"]+)\"")
    .find(rootProject.file("app/build.gradle.kts").readText())!!.groupValues[1]

// Keep target runtimes separate from the host runtime as more packages are added.
fun targetRuntime(name: String): Configuration = configurations.create(name) {
    isCanBeConsumed = false
    extendsFrom(configurations.implementation.get())
    val source = configurations.runtimeClasspath.get().attributes
    attributes {
        for (key in source.keySet()) {
            @Suppress("UNCHECKED_CAST")
            attribute(key as Attribute<Any>, source.getAttribute(key)!!)
        }
    }
}
val debAmd64Runtime = targetRuntime("debAmd64Runtime")
val debArm64Runtime = targetRuntime("debArm64Runtime")
val windowsX64Runtime = targetRuntime("windowsX64Runtime")
dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.common)
    runtimeOnly(compose.desktop.currentOs)
    debAmd64Runtime(compose.desktop.linux_x64)
    debArm64Runtime(compose.desktop.linux_arm64)
    windowsX64Runtime(compose.desktop.windows_x64)
    // GLFW runs the map context and reads the game controllers; each runtime gets the natives for its own system.
    val lwjgl = "3.3.6"
    val host = System.getProperty("os.name").let { os ->
        if (os.startsWith("Windows")) "natives-windows"
        else if (System.getProperty("os.arch") == "aarch64") "natives-linux-arm64" else "natives-linux"
    }
    for (module in listOf("lwjgl", "lwjgl-glfw", "lwjgl-opengl")) {
        runtimeOnly("org.lwjgl:$module:$lwjgl:$host")
        debAmd64Runtime("org.lwjgl:$module:$lwjgl:natives-linux")
        debArm64Runtime("org.lwjgl:$module:$lwjgl:natives-linux-arm64")
        windowsX64Runtime("org.lwjgl:$module:$lwjgl:natives-windows")
    }
}

val nativeBuild = layout.buildDirectory.dir("native")
val configureEngine = tasks.register<Exec>("configureEngine") {
    inputs.dir("native")
    outputs.file(nativeBuild.map { it.file("CMakeCache.txt") })
    environment("JAVA_HOME", javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(21) }
        .get().metadata.installationPath.asFile.absolutePath)
    commandLine("cmake", "-S", file("native"), "-B", nativeBuild.get().asFile, "-DCMAKE_BUILD_TYPE=Release")
}
val buildEngine = tasks.register<Exec>("buildEngine") {
    dependsOn(configureEngine)
    inputs.dir("native")
    inputs.dir(rootProject.file("app/src/main/cpp/synth"))
    val library = System.mapLibraryName("interchange_audio")
    outputs.file(nativeBuild.map { it.file(library) })
    commandLine("cmake", "--build", nativeBuild.get().asFile, "--parallel", "4")
}

// Use ccache if this machine has it. The build containers have their own, with a cache folder
// mounted in for each, because their versions differ from this machine's.
val ccache: Boolean = File("/usr/bin/ccache").canExecute()
val launcher = if (ccache) "-DCMAKE_C_COMPILER_LAUNCHER=ccache -DCMAKE_CXX_COMPILER_LAUNCHER=ccache" else ""
private fun shellArg(value: String): String = "'" + value.replace("'", "'\"'\"'") + "'"

private fun compilerCache(image: String) =
    File(System.getProperty("user.home"), ".cache/ccache-containers/$image")

/** The source and output keep their host paths, including an output on a separate build disk. */
fun containerArgs(image: String, out: File): String {
    val root = rootProject.projectDir.absolutePath
    val cache = compilerCache(image)
    return "-v ${shellArg("$root:$root")} -v ${shellArg("${out.path}:${out.path}")} " +
        "-e ${shellArg("BUILD_OUT=${out.path}")}" +
        if (ccache) " -v ${shellArg("$cache:/ccache")} -e CCACHE_DIR=/ccache" else ""
}

// The engine for 64-bit ARM, cross-compiled in a Debian Trixie container (native/Dockerfile.arm64).
// The repo root is mounted because the engine also builds the shared synth from app/src/main/cpp.
val nativeArm64 = layout.buildDirectory.dir("native-arm64")
val buildEngineArm64 = tasks.register<Exec>("buildEngineArm64") {
    inputs.dir("native")
    inputs.dir(rootProject.file("app/src/main/cpp/synth"))
    outputs.dir(nativeArm64)
    val out = nativeArm64.get().asFile
    val src = file("native").absolutePath
    workingDir = file("native")
    doFirst {
        out.mkdirs()
        if (ccache) compilerCache("arm64-cross").mkdirs()
    }
    commandLine(
        "sh", "-c",
        "docker build -q -t interchange-arm64-cross -f Dockerfile.arm64 . >/dev/null && " +
            "docker run --rm -u \$(id -u):\$(id -g) ${containerArgs("arm64-cross", out)} -w ${shellArg(src)} interchange-arm64-cross sh -c '" +
            "J=/usr/lib/jvm/java-21-openjdk-amd64/include; " +
            "cmake -S . -B \"\$BUILD_OUT\" -DCMAKE_BUILD_TYPE=Release -DCMAKE_TOOLCHAIN_FILE=aarch64-linux-gnu.cmake $launcher \"-DJNI_INCLUDE_DIRS=\$J;\$J/linux\" >/dev/null && " +
            "cmake --build \"\$BUILD_OUT\" -j8'",
    )
}
compose.desktop {
    application {
        mainClass = "com.rm.interchange.desktop.MainKt"
        jvmArgs += listOf("-Djava.library.path=${nativeBuild.get().asFile.absolutePath}", "--enable-native-access=ALL-UNNAMED")
        // What the libraries need that the image's cut-down Java leaves out, from the suggestRuntimeModules task.
        nativeDistributions { modules("java.instrument", "jdk.management", "jdk.unsupported") }
    }
}
tasks.matching { it.name == "run" }.configureEach { dependsOn(buildEngine) }

fun registerDeb(arch: String, runtime: Configuration, engine: TaskProvider<Exec>, engineDir: Provider<Directory>) {
    val cap = arch.replaceFirstChar { it.uppercase() }
    val stage = layout.buildDirectory.dir("deb/$arch/root")
    val stageDeb = tasks.register<Sync>("stageDeb$cap") {
        dependsOn(engine)
        into(stage)
        filePermissions { unix("rw-r--r--") }
        dirPermissions { unix("rwxr-xr-x") }
        from(tasks.named("jar")) { into("usr/lib/interchange/lib") }
        from(engineDir.map { it.file("libinterchange_audio.so") }) { into("usr/lib/interchange/native") }
        from("deb/interchange") {
            into("usr/bin")
            filePermissions { unix("rwxr-xr-x") }
        }
        from("deb/interchange.desktop") { into("usr/share/applications") }
        from(rootProject.file("shared/src/commonMain/composeResources/drawable/app_icon.png")) {
            into("usr/share/icons/hicolor/256x256/apps")
            rename { "interchange.png" }
        }
        from(rootProject.file("LICENSE")) { into("usr/share/doc/interchange"); rename { "copyright" } }
    }
    tasks.register("deb$cap") {
        group = "distribution"
        description = "Builds interchange_${versionName}_$arch.deb for Debian Trixie"
        notCompatibleWithConfigurationCache("stages resolved artifacts and Debian metadata")
        dependsOn(stageDeb)
        val artifacts = runtime.incoming.artifacts.resolvedArtifacts
        val root = stage.get().asFile
        val output = layout.buildDirectory.file("deb/interchange_${versionName}_$arch.deb").get().asFile
        val template = file("deb/control")
        val version = versionName
        inputs.files(runtime)
        inputs.dir(stage)
        inputs.file(template)
        inputs.property("version", versionName)
        outputs.file(output)
        doFirst {
            // The amd64 package uses the engine built on this machine; arm64 is cross-built in a container.
            check(System.getProperty("os.name") == "Linux" && (arch != "amd64" || System.getProperty("os.arch") in listOf("amd64", "x86_64"))) {
                "deb${cap} needs a Linux build host" + if (arch == "amd64") " on amd64 (Debian Trixie recommended)." else " with Docker."
            }
        }
        doLast {
            val lib = File(root, "usr/lib/interchange/lib")
            for (artifact in artifacts.get()) {
                val id = artifact.id.componentIdentifier
                val name = if (id is org.gradle.api.artifacts.component.ModuleComponentIdentifier)
                    "${id.group}-${artifact.file.name}" else artifact.file.name
                artifact.file.copyTo(File(lib, name), overwrite = true)
            }
            val size = root.walkTopDown().filter { it.isFile }.sumOf { it.length() } / 1024
            val control = File(root, "DEBIAN/control")
            control.parentFile.mkdirs()
            control.writeText(template.readText().replace("@VERSION@", version).replace("@ARCH@", arch).replace("@SIZE@", size.toString()))
            root.walkTopDown().forEach {
                Files.setPosixFilePermissions(it.toPath(), PosixFilePermissions.fromString(if (it.isDirectory || it == File(root, "usr/bin/interchange")) "rwxr-xr-x" else "rw-r--r--"))
            }
            val process = ProcessBuilder("dpkg-deb", "--root-owner-group", "--build", root.path, output.path).inheritIO().start()
            check(process.waitFor() == 0) { "dpkg-deb failed" }
            control.parentFile.deleteRecursively()
        }
    }
}

registerDeb("amd64", debAmd64Runtime, buildEngine, nativeBuild)
registerDeb("arm64", debArm64Runtime, buildEngineArm64, nativeArm64)

// --- The AppImages --------------------------------------------------------------
//
// One file that runs on most Linux desktops: Ubuntu 22.04 and newer, Fedora, Arch, the Steam Deck.
// It carries a Java runtime (Eclipse Temurin) and a sound engine built on Ubuntu 22.04
// (native/Dockerfile.appimage) with the C++ runtime linked in, so it only needs glibc 2.35.
// Downloads are pinned and checked against their SHA-256.

/** A download needed to build a package, fetched once into build/downloads. */
class Download(val url: String, val sha256: String) {
    val name: String get() = url.substringAfterLast('/')
}
val appImageTool = Download(
    "https://github.com/AppImage/appimagetool/releases/download/1.9.1/appimagetool-x86_64.AppImage",
    "ed4ce84f0d9caff66f50bcca6ff6f35aae54ce8135408b3fa33abfc3cb384eb0",
)
val downloads = layout.buildDirectory.dir("downloads")

fun fetch(d: Download, into: File): File {
    val file = File(into, d.name)
    fun sum(f: File) = MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) }
    if (file.isFile && sum(file) == d.sha256) return file
    into.mkdirs()
    URI(d.url).toURL().openStream().use { input -> file.outputStream().use { input.copyTo(it) } }
    val got = sum(file)
    check(got == d.sha256) { "${d.name}: expected SHA-256 ${d.sha256}, got $got" }
    return file
}

/** Runs [command] and returns its output, failing the build with the output if it fails. */
fun runCommand(vararg command: String, env: Map<String, String> = emptyMap(), dir: File? = null): String {
    val process = ProcessBuilder(*command).redirectErrorStream(true).apply { environment().putAll(env); dir?.let { directory(it) } }.start()
    val said = process.inputStream.bufferedReader().readText()
    check(process.waitFor() == 0) { "${command.first().substringAfterLast('/')} failed: $said" }
    return said.trim()
}

fun registerAppImage(
    arch: String, appImageArch: String, runtime: Configuration,
    jre: Download, appImageRuntime: Download, cmakeArgs: String,
) {
    val cap = arch.replaceFirstChar { it.uppercase() }
    val engineDir = layout.buildDirectory.dir("native-appimage-$arch")
    val engine = tasks.register<Exec>("buildEngineAppImage$cap") {
        inputs.dir("native")
        inputs.dir(rootProject.file("app/src/main/cpp/synth"))
        outputs.dir(engineDir)
        val out = engineDir.get().asFile
        val src = file("native").absolutePath
        workingDir = file("native")
        doFirst {
            out.mkdirs()
            if (ccache) compilerCache("appimage").mkdirs()
        }
        commandLine(
            "sh", "-c",
            "docker build -q -t interchange-appimage -f Dockerfile.appimage . >/dev/null && " +
                "docker run --rm -u \$(id -u):\$(id -g) ${containerArgs("appimage", out)} -w ${shellArg(src)} interchange-appimage sh -c '" +
                "cmake -S . -B \"\$BUILD_OUT\" -DCMAKE_BUILD_TYPE=Release $launcher " +
                "\"-DCMAKE_SHARED_LINKER_FLAGS=-static-libstdc++ -static-libgcc\" " +
                // FindJNI in 22.04's CMake wants AWT, which a headless JDK doesn't have.
                "\"-DJNI_INCLUDE_DIRS=/usr/lib/jvm/java-17-openjdk-amd64/include;/usr/lib/jvm/java-17-openjdk-amd64/include/linux\" " +
                "$cmakeArgs >/dev/null && " +
                "cmake --build \"\$BUILD_OUT\" -j8'",
        )
    }
    val appDir = layout.buildDirectory.dir("appimage/$arch/Interchange.AppDir")
    val icon = rootProject.file("shared/src/commonMain/composeResources/drawable/app_icon.png")
    val stage = tasks.register<Sync>("stageAppImage$cap") {
        dependsOn(engine)
        into(appDir)
        duplicatesStrategy = DuplicatesStrategy.EXCLUDE
        from(tasks.named("jar")) { into("usr/lib/interchange/lib") }
        from(engineDir.map { it.file("libinterchange_audio.so") }) { into("usr/lib/interchange/native") }
        from(file("appimage/AppRun")) { filePermissions { unix("rwxr-xr-x") } }
        from(file("deb/interchange.desktop"))
        from(icon) { rename { "interchange.png" } }
        from(rootProject.file("LICENSE")) { into("usr/share/doc/interchange") }
        // The runtime is unpacked here later and replaced each build. Pruning it deletes
        // java.base before the links into it, which fails the sync.
        preserve { include("usr/lib/interchange/jre/**") }
    }
    val out = layout.buildDirectory.file("appimage/interchange-$versionName-$appImageArch.AppImage")
    tasks.register("appImage$cap") {
        group = "distribution"
        description = "Builds interchange-$versionName-$appImageArch.AppImage"
        notCompatibleWithConfigurationCache("uses the build script's download and exec helpers")
        dependsOn(stage)
        val artifacts = runtime.incoming.artifacts.resolvedArtifacts
        val dir = appDir.get().asFile
        val cache = downloads.get().asFile
        val image = out.get().asFile
        inputs.files(runtime)
        inputs.dir(appDir)
        inputs.property("downloads", listOf(jre.sha256, appImageRuntime.sha256, appImageTool.sha256))
        outputs.file(image)
        doLast {
            val lib = File(dir, "usr/lib/interchange/lib")
            lib.mkdirs()
            for (artifact in artifacts.get()) {
                val id = artifact.id.componentIdentifier
                val name = if (id is org.gradle.api.artifacts.component.ModuleComponentIdentifier)
                    "${id.group}-${artifact.file.name}" else artifact.file.name
                artifact.file.copyTo(File(lib, name), overwrite = true)
            }
            // The Java runtime, unpacked under the name AppRun looks for.
            val jreDir = File(dir, "usr/lib/interchange/jre")
            jreDir.deleteRecursively()
            jreDir.mkdirs()
            runCommand("tar", "-xzf", fetch(jre, cache).path, "-C", jreDir.path, "--strip-components=1")
            val tool = fetch(appImageTool, cache).apply { setExecutable(true) }
            val runtimeFile = fetch(appImageRuntime, cache)
            image.delete()
            // Extract and run instead of mounting, so building doesn't need FUSE.
            runCommand(
                tool.path, "--no-appstream", "--runtime-file", runtimeFile.path, dir.path, image.path,
                env = mapOf("ARCH" to appImageArch, "APPIMAGE_EXTRACT_AND_RUN" to "1"),
            )
        }
    }
}

registerAppImage(
    "amd64", "x86_64", debAmd64Runtime,
    Download(
        "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.12.1%2B1/OpenJDK21U-jre_x64_linux_hotspot_21.0.12.1_1.tar.gz",
        "2413149700df0f7d440500a84a8f764c535f21e5a5e87d38328b64eec2c5b500",
    ),
    Download(
        "https://github.com/AppImage/type2-runtime/releases/download/20251108/runtime-x86_64",
        "2fca8b443c92510f1483a883f60061ad09b46b978b2631c807cd873a47ec260d",
    ),
    "",
)
registerAppImage(
    "arm64", "aarch64", debArm64Runtime,
    Download(
        "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.12.1%2B1/OpenJDK21U-jre_aarch64_linux_hotspot_21.0.12.1_1.tar.gz",
        "14be1f35ebdbd1f6e8d57eb911a3ffb74d6d9aa255abc5daf2b1302002cf2cf2",
    ),
    Download(
        "https://github.com/AppImage/type2-runtime/releases/download/20251108/runtime-aarch64",
        "00cbdfcf917cc6c0ff6d3347d59e0ca1f7f45a6df1a428a0d6d8a78664d87444",
    ),
    "-DCMAKE_TOOLCHAIN_FILE=aarch64-linux-gnu.cmake",
)

// --- Windows -------------------------------------------------------------------
//
// 64-bit Windows 10 and 11, cross-built here: the sound engine and Interchange.exe with MinGW-w64
// (native/Dockerfile.windows), the same jars with Skia's Windows natives, and Eclipse Temurin's
// Java runtime for Windows. As an installer (NSIS) and a portable zip.

val nativeWindows = layout.buildDirectory.dir("native-windows")
val buildEngineWindows = tasks.register<Exec>("buildEngineWindows") {
    inputs.dir("native")
    inputs.dir("windows")
    inputs.dir(rootProject.file("app/src/main/cpp/synth"))
    inputs.property("version", versionName)
    outputs.dir(nativeWindows)
    val out = nativeWindows.get().asFile
    val src = file("native").absolutePath
    val version = versionName
    workingDir = file("native")
    doFirst {
        out.mkdirs()
        if (ccache) compilerCache("windows").mkdirs()
    }
    commandLine(
        "sh", "-c",
        "docker build -q -t interchange-windows -f Dockerfile.windows . >/dev/null && " +
            "docker run --rm -u \$(id -u):\$(id -g) ${containerArgs("windows", out)} -w ${shellArg(src)} interchange-windows sh -c '" +
            "J=/usr/lib/jvm/java-21-openjdk-amd64/include; " +
            "cmake -S . -B \"\$BUILD_OUT\" -DCMAKE_BUILD_TYPE=Release -DCMAKE_TOOLCHAIN_FILE=x86_64-w64-mingw32.cmake $launcher " +
            "\"-DJNI_INCLUDE_DIRS=\$J;\$PWD/win32\" -DINTERCHANGE_VERSION=$version >/dev/null && " +
            "cmake --build \"\$BUILD_OUT\" -j8'",
    )
}

val windowsStage = layout.buildDirectory.dir("windows/Interchange")
val stageWindows = tasks.register<Sync>("stageWindowsX64") {
    dependsOn(buildEngineWindows)
    into(windowsStage)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(nativeWindows.map { it.file("Interchange.exe") })
    from(nativeWindows.map { it.file("interchange_audio.dll") }) { into("app") }
    from(tasks.named("jar")) { into("app/lib") }
    from(rootProject.file("LICENSE")) { rename { "LICENSE.txt" } }
    // The runtime is added later and replaced each build.
    preserve { include("runtime/**") }
}

tasks.register("windowsX64") {
    group = "distribution"
    description = "Builds interchange-$versionName-setup.exe and the portable zip for 64-bit Windows"
    notCompatibleWithConfigurationCache("uses the build script's download and exec helpers")
    dependsOn(stageWindows)
    val artifacts = windowsX64Runtime.incoming.artifacts.resolvedArtifacts
    val appJar = tasks.named<Jar>("jar").get().archiveFile.get().asFile
    val stage = windowsStage.get().asFile
    val out = layout.buildDirectory.dir("windows").get().asFile
    val cache = downloads.get().asFile
    val version = versionName
    val jre = Download(
        "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.12.1%2B1/OpenJDK21U-jre_x64_windows_hotspot_21.0.12.1_1.zip",
        "d35f31e712f0fcf6ac5a093edc90204fbff22f720ba3950bd09d331d5e621636",
    )
    inputs.files(windowsX64Runtime)
    inputs.dir(windowsStage)
    inputs.dir("windows")
    inputs.property("downloads", listOf(jre.sha256))
    inputs.property("version", versionName)
    val setup = "interchange-$version-setup.exe"
    val portable = "interchange-$version-windows-x64.zip"
    outputs.files(File(out, setup), File(out, portable))
    doLast {
        val lib = File(stage, "app/lib")
        lib.listFiles()?.forEach { it.delete() }
        lib.mkdirs()
        for (artifact in artifacts.get()) {
            val id = artifact.id.componentIdentifier
            val name = if (id is org.gradle.api.artifacts.component.ModuleComponentIdentifier)
                "${id.group}-${artifact.file.name}" else artifact.file.name
            artifact.file.copyTo(File(lib, name), overwrite = true)
        }
        appJar.copyTo(File(lib, appJar.name), overwrite = true)
        val runtime = File(stage, "runtime")
        runtime.deleteRecursively()
        val unpacked = File(out, "jre-unpacked").apply { deleteRecursively(); mkdirs() }
        runCommand("unzip", "-q", fetch(jre, cache).path, "-d", unpacked.path)
        unpacked.listFiles()!!.single().renameTo(runtime)
        unpacked.delete()
        File(out, setup).delete()
        File(out, portable).delete()
        // The output folder at the same path inside the container.
        val inContainer = out.absolutePath
        runCommand("docker", "build", "-q", "-t", "interchange-windows", "-f", "Dockerfile.windows", ".", dir = file("native"))
        runCommand(
            "docker", "run", "--rm", "-u", "${runCommand("id", "-u")}:${runCommand("id", "-g")}",
            "-v", "$inContainer:$inContainer", "-v", "${file("windows").absolutePath}:/windows",
            "-w", "/windows", "interchange-windows", "sh", "-c",
            "makensis -V2 -DVERSION=$version -DSTAGE=$inContainer/Interchange -DOUT=$inContainer/$setup installer.nsi && " +
                "cd $inContainer && zip -qr $portable Interchange",
        )
    }
}
