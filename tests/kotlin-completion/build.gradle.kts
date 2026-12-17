plugins {
    kotlin("jvm") version "2.0.21"
    application
}
dependencies { implementation("org.json:json:20240303") }

sourceSets["main"].kotlin.srcDir("../../tv-app/app/src/main/java/app/gtavi/companion/completion")
sourceSets["main"].kotlin.exclude("**/CompletionWatcher.kt")
application { mainClass.set("HarnessKt") }
tasks.named<JavaExec>("run") { workingDir = rootDir; standardInput = System.`in` }
