pluginManagement {
    repositories { mavenCentral(); gradlePluginPortal(); google() }
    plugins {
        id("com.android.application") version "8.7.3"
        id("org.jetbrains.kotlin.android") version "2.0.21"
        id("org.jetbrains.kotlin.jvm") version "2.0.21"
    }
}
dependencyResolutionManagement {
    repositories { mavenCentral(); google() }
}
rootProject.name = "mick-plus"
include(":app", ":core")
