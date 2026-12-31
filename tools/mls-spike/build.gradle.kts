plugins {
    id("com.android.library") version "9.0.0"
}

android {
    namespace = "com.ava2lon.tapchat.mlsspi ke".replace(" ", "")
    compileSdk = 36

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
