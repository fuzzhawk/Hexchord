plugins {
    id("com.android.application") version "9.5.3"
}

// The run number in GitHub Actions, so each build installs over the one before.
val build = providers.environmentVariable("GITHUB_RUN_NUMBER").orNull?.toInt() ?: 1
val signingStore = providers.environmentVariable("SIGNING_KEYSTORE").orNull
val signingPassword = providers.environmentVariable("SIGNING_PASSWORD").orNull

android {
    namespace = "io.github.fuzzhawk.hexchords"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.fuzzhawk.hexchords"
        minSdk = 26
        targetSdk = 36
        versionCode = build
        versionName = "0.1.$build"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (signingStore != null) create("own") {
            storeFile = file(signingStore)
            storePassword = signingPassword
            keyAlias = "hexchords"
            keyPassword = signingPassword
        }
    }

    buildTypes {
        release {
            // Without your own key, fall back to the build machine's throwaway debug key.
            signingConfig = signingConfigs.getByName(if (signingStore != null) "own" else "debug")
        }
    }

    // The device test compares the app's MIDI output with reference/default-song.mid.
    sourceSets["androidTest"].assets.directories.add("../reference")
}

dependencies {
    implementation("androidx.activity:activity:1.13.1")
    implementation("androidx.core:core:1.20.0")
    implementation("androidx.webkit:webkit:1.18.0")

    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.4.1")
}

/** Copies the web app into the APK, changing only what can't work offline. Fails if the web app no longer matches. */
abstract class PackageWebApp : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val page: RegularFileProperty

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun run() {
        val changes = listOf(
            Regex("""<link rel="stylesheet" href="https://fonts\.googleapis\.com/[^>]*>""") to
                """<link rel="stylesheet" href="fonts.css">""",
            Regex("Songs are kept in this browser only") to "Songs are kept on this phone only",
            Regex("</body>") to """<script src="android.js"></script></body>""",
        )
        val html = changes.fold(page.get().asFile.readText()) { text, (find, replacement) ->
            val matches = find.findAll(text).count()
            check(matches == 1) { "Expected one match for \"$find\" in ${page.get().asFile}, found $matches" }
            find.replace(text, Regex.escapeReplacement(replacement))
        }
        output.file("index.html").get().asFile.writeText(html)
    }
}

val packageWebApp = tasks.register<PackageWebApp>("packageWebApp") {
    page = rootProject.layout.projectDirectory.file("reference/index.html")
}

androidComponents.onVariants { variant ->
    variant.sources.assets?.addGeneratedSourceDirectory(packageWebApp, PackageWebApp::output)
}
