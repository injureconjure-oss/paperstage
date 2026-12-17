import java.net.URI

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}
// Модель распознавания речи (русская, ~45 МБ, Apache 2.0). Скачивается при сборке и кладётся внутрь APK,
// поэтому самому приложению интернет не нужен. Имя должно совпадать с MODEL в Transcriber.kt.
val voskModel = "vosk-model-small-ru-0.22"
val voskAssets = layout.buildDirectory.dir("generated/vosk-assets")
val fetchVoskModel = tasks.register("fetchVoskModel") {
    val address = "https://alphacephei.com/vosk/models/$voskModel.zip"
    val zipFile = layout.buildDirectory.file("vosk/$voskModel.zip")
    val target = voskAssets
    inputs.property("model", voskModel)
    outputs.dir(target)
    doLast {
        val zip = zipFile.get().asFile
        if (!zip.exists()) {
            zip.parentFile.mkdirs()
            val part = File(zip.path + ".part")
            var attempt = 1
            while (true) {
                try {
                    val connection = URI(address).toURL().openConnection()
                    connection.connectTimeout = 30_000
                    connection.readTimeout = 60_000
                    connection.getInputStream().use { input -> part.outputStream().use { input.copyTo(it) } }
                    break
                } catch (e: Exception) {
                    if (attempt++ >= 4) throw GradleException("Не удалось скачать модель распознавания: $address", e)
                    Thread.sleep(10_000)
                }
            }
            check(part.renameTo(zip))
        }
        val dir = target.get().asFile
        dir.deleteRecursively()
        copy { from(zipTree(zip)); into(dir) }
        if (!File(dir, "$voskModel/am/final.mdl").exists()) {
            zip.delete()
            throw GradleException("Архив модели распознавания повреждён, запустите сборку ещё раз")
        }
    }
}
tasks.matching { it.name == "preBuild" || (it.name.startsWith("merge") && it.name.endsWith("Assets")) }
    .configureEach { dependsOn(fetchVoskModel) }

android {
    namespace = "app.paper"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.paper"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "0.3.0"
        resourceConfigurations += listOf("ru", "en")
        ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a") } // телефоны; без x86 APK заметно меньше
    }
    sourceSets { getByName("main") { assets.srcDir(voskAssets.get().asFile) } }
    signingConfigs {
        create("sofi") {
            storeFile = file("sofi-debug.keystore")
            storePassword = "sofi-debug-pass"
            keyAlias = "sofi"
            keyPassword = "sofi-debug-pass"
        }
    }
    buildTypes {
        debug { signingConfig = signingConfigs.getByName("sofi"); isMinifyEnabled = true; isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro") }
        release { signingConfig = signingConfigs.getByName("sofi"); isMinifyEnabled = true; isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro") }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}
dependencies {
    val bom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(bom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.navigation:navigation-compose:2.8.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("net.java.dev.jna:jna:5.18.1@aar") // нужна библиотеке распознавания речи
    implementation("com.alphacephei:vosk-android:0.3.75@aar") // офлайн-распознавание речи (Vosk)
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
}
