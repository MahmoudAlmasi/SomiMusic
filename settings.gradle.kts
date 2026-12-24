pluginManagement {
    repositories {
        google()
        // Maven Central rate-limits CI runners (HTTP 429), so CI asks Google's mirror of it first.
        if (System.getenv("CI") != null) maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
    plugins {
        id("org.jetbrains.kotlin.android") version "2.4.21"
        id("org.jetbrains.kotlin.multiplatform") version "2.4.21"
        id("org.jetbrains.kotlin.jvm") version "2.4.21"
        id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
        id("org.jetbrains.kotlin.plugin.serialization") version "2.4.21"
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // See pluginManagement above.
        if (System.getenv("CI") != null) maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        // NewPipeExtractor is published via JitPack.
        maven("https://jitpack.io")
    }
}

rootProject.name = "SomiMusic"
include(":shared")
include(":sharedUi")

val androidSdk: String? = file("local.properties")
    .takeIf { it.isFile }
    ?.let { f -> java.util.Properties().apply { f.inputStream().use(::load) } }
    ?.getProperty("sdk.dir")
    ?.trim()
    ?: System.getenv("ANDROID_HOME")
    ?: System.getenv("ANDROID_SDK_ROOT")

if (androidSdk != null && file(androidSdk).isDirectory) {
    include(":app")
    // The TV and watch apps are built only when asked for, which keeps the
    // phone's build quick: -Psomimusic.tv=true, -Psomimusic.wear=true.
    if (providers.gradleProperty("somimusic.tv").orNull.toBoolean()) include(":tv")
    if (providers.gradleProperty("somimusic.wear").orNull.toBoolean()) include(":wearos")
} else {
    logger.lifecycle("No Android SDK found — building the desktop targets only.")
}
