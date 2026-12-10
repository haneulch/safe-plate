import java.util.Base64
import java.util.Properties
import java.net.URI
import groovy.json.JsonSlurper

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
val local = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun setting(name: String): String = System.getenv(name) ?: local.getProperty(name, "")
val endpoint = setting("SAFEPLATE_SUPABASE_URL").trimEnd('/')
val publicKey = setting("SAFEPLATE_PUBLIC_KEY")
require(endpoint.isEmpty() == publicKey.isEmpty())
if (endpoint.isNotEmpty()) {
    val uri = URI(endpoint)
    require(uri.scheme == "https" && uri.host != null && uri.path.isEmpty() && uri.userInfo == null && uri.query == null && uri.fragment == null)
    val anon = runCatching {
        val payload = String(Base64.getUrlDecoder().decode(publicKey.split('.')[1]))
        (JsonSlurper().parseText(payload) as Map<*, *>)["role"] == "anon"
    }.getOrDefault(false)
    require(publicKey.matches(Regex("sb_publishable_[A-Za-z0-9_-]+")) || (anon && publicKey.matches(Regex("[A-Za-z0-9_.-]+")))) {
        "Use a publishable or anon key only"
    }
}
android {
    namespace = "today.devlab.safeplate"
    compileSdk = 36
    defaultConfig {
        applicationId = "today.devlab.safeplate"
        minSdk = 24
        targetSdk = 36
        versionCode = setting("SAFEPLATE_VERSION_CODE").ifBlank { "20261210" }.toInt()
        versionName = "2.0.4"
        buildConfigField("String", "SUPABASE_URL", "\"" + endpoint + "\"")
        buildConfigField("String", "PUBLIC_KEY", "\"" + publicKey + "\"")
    }
    signingConfigs {
        if (setting("SAFEPLATE_STORE_FILE").isNotBlank()) create("upload") {
            storeFile = file(setting("SAFEPLATE_STORE_FILE"))
            storePassword = setting("SAFEPLATE_STORE_PASSWORD").ifBlank {
                setting("SAFEPLATE_STORE_PASSWORD_FILE").takeIf { it.isNotBlank() }?.let { file(it).readText().trimEnd() }.orEmpty()
            }
            keyAlias = setting("SAFEPLATE_KEY_ALIAS")
            keyPassword = setting("SAFEPLATE_KEY_PASSWORD").ifBlank { storePassword.orEmpty() }
        }
    }
    buildTypes {
        debug {
            resValue("string", "admob_app_id", "ca-app-pub-3940256099942544~3347511713")
            buildConfigField("String", "MENU_BANNER_ID", "\"ca-app-pub-3940256099942544/9214589741\"")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("upload")
            resValue("string", "admob_app_id", "ca-app-pub-9203871905829608~9987657226")
            buildConfigField("String", "MENU_BANNER_ID", "\"ca-app-pub-9203871905829608/7033531681\"")
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("com.google.android.libraries.ads.mobile.sdk:ads-mobile-sdk:1.7.0")
    implementation("com.google.android.ump:user-messaging-platform:4.0.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.security:security-crypto:1.1.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
}

val contentDir = layout.buildDirectory.dir("generated/safeplateAssets")
val generateContent by tasks.registering(Exec::class) {
    inputs.dir(rootProject.file("content"))
    inputs.dir(rootProject.file("../src/lib"))
    outputs.dir(contentDir)
    commandLine("node", rootProject.file("content/build.mjs"), contentDir.get().file("catalog.json").asFile)
}
android.sourceSets["main"].assets.srcDir(contentDir)
tasks.named("preBuild").configure { dependsOn(generateContent) }

val fixtureDir = layout.buildDirectory.dir("generated/verdictTest")
val generateFixtures by tasks.registering(Exec::class) {
    inputs.dir(rootProject.file("content"))
    inputs.dir(rootProject.file("../src/lib"))
    outputs.dir(fixtureDir)
    commandLine("node", rootProject.file("content/build.mjs"), fixtureDir.get().file("verdict.json").asFile, "fixtures")
}
android.sourceSets["test"].resources.srcDirs(fixtureDir, contentDir)
tasks.withType<Test>().configureEach { dependsOn(generateFixtures, generateContent) }
tasks.matching { it.name.startsWith("process") && it.name.endsWith("UnitTestJavaRes") }.configureEach { dependsOn(generateFixtures, generateContent) }
