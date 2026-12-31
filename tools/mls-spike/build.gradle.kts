plugins {
    alias(libs.plugins.com.android.library)
}

android {
    namespace = "com.ava2lon.tapchat.mlsspike"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
    }
}

dependencies {
    // Deliberately isolated: this dependency is not added to :app.
    implementation("com.vitorpamplona.mls:mls-android:1.6.0")
}

tasks.register("verifyMlsSpike") {
    group = "verification"
    description = "Compiles the isolated MLS Android artifact against TapChat's current Android toolchain."
    dependsOn("compileDebugKotlin")
}
