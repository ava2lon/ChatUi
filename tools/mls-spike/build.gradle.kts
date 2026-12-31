plugins {
    alias(libs.plugins.com.android.library)
}

android {
    namespace = "com.ava2lon.tapchat.mlsspike"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
}

dependencies {
    // Isolated compatibility probe; never added to :app.
    // Keep the Android variant that currently requires compileSdk 37 out of
    // this API-36 spike and test the JVM implementation on an Android runtime.
    implementation("com.vitorpamplona.mls:mls-jvm:1.6.0") {
        exclude(group = "com.vitorpamplona.crypto", module = "crypto-android")
    }
    implementation("com.vitorpamplona.crypto:crypto-jvm:2.1.2")

    androidTestImplementation("androidx.test:runner:1.6.1")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("junit:junit:4.13.2")
}

tasks.register("verifyMlsSpike") {
    group = "verification"
    description = "Compiles the isolated MLS JVM artifact and JVM crypto dependency against TapChat's Android toolchain."
    dependsOn("compileDebugKotlin")
}
