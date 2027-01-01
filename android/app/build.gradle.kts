import java.util.Properties

plugins {
    id("com.android.application")
    kotlin("android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Optional local debug-key location keeps updates consistent across agent hosts.
// The ignored file contains a path only; never put release credentials here.
val debugSigningProperties = Properties().apply {
    val configuration = rootProject.file("debug-signing.properties")
    if (configuration.isFile) configuration.inputStream().use { load(it) }
}

val receiverOutput = layout.buildDirectory.file("generated/receiver/receiver.aar")
val buildReceiver by tasks.registering(Exec::class) {
    workingDir(rootProject.projectDir)
    inputs.dir(rootProject.file("native/receiver"))
    inputs.file(rootProject.file("scripts/build-receiver.sh"))
    outputs.file(receiverOutput)
    commandLine("bash", "scripts/build-receiver.sh", receiverOutput.get().asFile.absolutePath)
}

val prepareLicenceAssets by tasks.registering(Sync::class) {
    into(layout.buildDirectory.dir("generated/licenceAssets/licenses"))
    from(rootProject.file("COPYING")) { rename { "Project-GPL-3.0.txt" } }
    from(rootProject.file("LICENSE.md"))
    from(rootProject.file("THIRD_PARTY_NOTICES.md"))
    from(rootProject.file("LICENSES"))
    from(rootProject.file("native/receiver/LICENSES"))
}

android {
    namespace = "za.co.raithlin.moontoshelf"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    defaultConfig {
        applicationId = "za.co.raithlin.moontoshelf"
        minSdk = 36
        targetSdk = 36
        versionCode = 10
        versionName = "0.2.0-beta.2"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }
    buildFeatures { compose = true }
    signingConfigs.getByName("debug") {
        debugSigningProperties.getProperty("storeFile")?.let { storeFile = rootProject.file(it) }
    }
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/licenceAssets"))
    compileOptions { sourceCompatibility = JavaVersion.VERSION_21; targetCompatibility = JavaVersion.VERSION_21 }
    kotlinOptions { jvmTarget = "21" }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    buildTypes {
        release { isMinifyEnabled = false }
        create("beta") {
            initWith(getByName("release"))
            isDebuggable = false
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }
}

tasks.named("preBuild") { dependsOn(buildReceiver, prepareLicenceAssets) }
dependencies {
    implementation(project(":core"))
    implementation(files(receiverOutput).builtBy(buildReceiver))
    val composeBom = platform("androidx.compose:compose-bom:2025.10.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    // Test-only toolchain: Android 17's InputManager changed; older Espresso
    // crashes before a Compose test runs. These are not packaged in the app.
    androidTestImplementation("androidx.test:runner:1.8.0-alpha04")
    androidTestImplementation("androidx.test.ext:junit:1.4.0-alpha04")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.8.0-alpha04")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    testImplementation("junit:junit:4.13.2")
}
