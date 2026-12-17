// JVM-only harness: runs the TV app's Completion.kt (pure Kotlin + org.json) on the same scenarios as js/completion.js.
pluginManagement { repositories { mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { mavenCentral() } }
rootProject.name = "completion-parity"
