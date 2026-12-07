plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.gitsync"
    compileSdk = 34

    defaultConfig {
        applicationId = "app.gitsync"
        minSdk = 26
        targetSdk = 34
        versionCode = 14
        versionName = "0.8.0"
    }

    // the same key on every build lets a new APK install over the old one; it comes from CI secrets
    val keystore = System.getenv("SIGNING_KEYSTORE").orEmpty()
    if (keystore.isNotBlank()) signingConfigs.create("fixed") {
        storeFile = file(keystore)
        storePassword = System.getenv("SIGNING_PASSWORD")
        keyAlias = "gitsync"
        keyPassword = System.getenv("SIGNING_PASSWORD")
    }
    buildTypes {
        release { isMinifyEnabled = false }
        debug {
            // a debuggable build disables most runtime optimisation and makes Compose visibly laggy
            isDebuggable = false
            if (keystore.isNotBlank()) signingConfig = signingConfigs.getByName("fixed")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    testOptions {
        unitTests.all {
            it.testLogging {
                events("passed", "skipped", "failed")
                exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            }
        }
    }
    packaging {
        resources {
            excludes += setOf(
                "META-INF/{AL2.0,LGPL2.1}",
                "META-INF/DEPENDENCIES",
                "META-INF/ECLIPSE_.*",
                "META-INF/*.SF", "META-INF/*.RSA", "META-INF/*.DSA",
                "plugin.properties", "about.html",
                "META-INF/versions/**"
            )
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.03"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    // JGit 5.13.x is the last line that is happy on Android without desugaring tricks
    implementation("org.eclipse.jgit:org.eclipse.jgit:5.13.3.202401111512-r")
    implementation("org.slf4j:slf4j-nop:1.7.36")
    // SSH: maintained JSch fork, plus Bouncy Castle for Ed25519
    implementation("com.github.mwiede:jsch:0.2.21")
    implementation("org.bouncycastle:bcprov-jdk18on:1.78.1")
    testImplementation("junit:junit:4.13.2")
    // README rendering: Markdown (with embedded HTML) to HTML
    implementation("org.commonmark:commonmark:0.21.0")
    implementation("org.commonmark:commonmark-ext-gfm-tables:0.21.0")
    implementation("org.commonmark:commonmark-ext-gfm-strikethrough:0.21.0")
    implementation("org.commonmark:commonmark-ext-task-list-items:0.21.0")
    implementation("org.commonmark:commonmark-ext-autolink:0.21.0")
}
