import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

abstract class ReadVersionTask : DefaultTask() {
    @get:Internal
    abstract val versionPropsFile: RegularFileProperty

    @get:OutputFile
    abstract val resolvedVersionFile: RegularFileProperty

    init {
        outputs.upToDateWhen { false }
    }

    @TaskAction
    fun read() {
        val props = Properties()
        val sourceFile = versionPropsFile.get().asFile
        if (sourceFile.canRead()) {
            sourceFile.inputStream().use { props.load(it) }
        }
        val major = props.getProperty("VERSION_MAJOR")?.trim()?.ifEmpty { null } ?: "1"
        val minor = props.getProperty("VERSION_MINOR")?.trim()?.ifEmpty { null } ?: "2"
        val patch = props.getProperty("VERSION_PATCH")?.trim()?.ifEmpty { null } ?: "4"
        val code = props.getProperty("VERSION_CODE")?.trim()?.ifEmpty { null } ?: "4"
        props.setProperty("VERSION_MAJOR", major)
        props.setProperty("VERSION_MINOR", minor)
        props.setProperty("VERSION_PATCH", patch)
        props.setProperty("VERSION_CODE", code)

        val outFile = resolvedVersionFile.get().asFile
        outFile.parentFile?.mkdirs()
        outFile.outputStream().use { props.store(it, "Current version") }
    }
}

abstract class IncrementVersionTask : DefaultTask() {
    @get:Internal
    abstract val versionPropsFile: RegularFileProperty

    @get:OutputFile
    abstract val resolvedVersionFile: RegularFileProperty

    init {
        outputs.upToDateWhen { false }
    }

    @TaskAction
    fun increment() {
        val props = Properties()
        val sourceFile = versionPropsFile.get().asFile
        if (sourceFile.canRead()) {
            sourceFile.inputStream().use { props.load(it) }
        }
        val major = props.getProperty("VERSION_MAJOR")?.trim()?.toIntOrNull() ?: 1
        val minor = props.getProperty("VERSION_MINOR")?.trim()?.toIntOrNull() ?: 2
        val nextPatch = (props.getProperty("VERSION_PATCH")?.trim()?.toIntOrNull() ?: 4) + 1
        val nextCode = (props.getProperty("VERSION_CODE")?.trim()?.toIntOrNull() ?: 4) + 1

        props.setProperty("VERSION_MAJOR", major.toString())
        props.setProperty("VERSION_MINOR", minor.toString())
        props.setProperty("VERSION_PATCH", nextPatch.toString())
        props.setProperty("VERSION_CODE", nextCode.toString())

        sourceFile.parentFile?.mkdirs()
        sourceFile.outputStream().use { props.store(it, "Updated by incrementVersion task") }

        val outFile = resolvedVersionFile.get().asFile
        outFile.parentFile?.mkdirs()
        outFile.outputStream().use { props.store(it, "Resolved release version") }

        logger.lifecycle("Version updated to: $major.$minor.$nextPatch (Code: $nextCode)")
    }
}

val versionPropsSourceFile = layout.projectDirectory.file("version.properties")

val incrementVersionTask = tasks.register<IncrementVersionTask>("incrementVersion") {
    description = "Increments VERSION_PATCH and VERSION_CODE in version.properties"
    group = "versioning"
    versionPropsFile.set(versionPropsSourceFile)
    resolvedVersionFile.set(layout.buildDirectory.file("generated/version/release.properties"))
}

val readCurrentVersionTask = tasks.register<ReadVersionTask>("readCurrentVersion") {
    description = "Reads current version values from version.properties without incrementing"
    group = "versioning"
    versionPropsFile.set(versionPropsSourceFile)
    resolvedVersionFile.set(layout.buildDirectory.file("generated/version/current.properties"))
    mustRunAfter(incrementVersionTask)
}

android {
    namespace = "com.example.ministoreapp"
    compileSdk = 35

    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    defaultConfig {
        applicationId = "com.example.ministoreapp"
        minSdk = 24
        targetSdk = 35
        // Version values are supplied per-variant via androidComponents below.

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("debug")
        }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)

    // Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // Room
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Coroutines
    implementation(libs.kotlinx.coroutines.android)

    // CameraX & ML Kit Barcode/QR Scanning
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.mlkit.barcode.scanning)

    // Gson & Google Auth
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("com.google.android.gms:play-services-auth:21.3.0")

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}

androidComponents {
    onVariants { variant ->
        val versionFileProvider = if (variant.buildType == "release") {
            incrementVersionTask.flatMap { it.resolvedVersionFile }
        } else {
            readCurrentVersionTask.flatMap { it.resolvedVersionFile }
        }
        variant.outputs.forEach { output ->
            output.versionCode.set(
                versionFileProvider.map { file ->
                    val props = Properties()
                    file.asFile.inputStream().use { props.load(it) }
                    props.getProperty("VERSION_CODE")?.trim()?.toIntOrNull() ?: 4
                }
            )
            output.versionName.set(
                versionFileProvider.map { file ->
                    val props = Properties()
                    file.asFile.inputStream().use { props.load(it) }
                    val major = props.getProperty("VERSION_MAJOR")?.trim() ?: "1"
                    val minor = props.getProperty("VERSION_MINOR")?.trim() ?: "2"
                    val patch = props.getProperty("VERSION_PATCH")?.trim() ?: "4"
                    "$major.$minor.$patch"
                }
            )
        }
    }
}
