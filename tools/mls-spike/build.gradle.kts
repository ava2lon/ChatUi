plugins {
    alias(libs.plugins.com.android.library)
}

android {
    namespace = "com.ava2lon.tapchat.mlsspike"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
    }
}

dependencies {
    // Isolated compatibility probe; never added to :app.
    // Gradle's Android variant currently selects crypto-android (compileSdk 37)
    // even for mls-jvm. Exclude that variant and pin the published JVM crypto
    // implementation so D8/runtime compatibility can be tested on API 36.
    implementation("com.vitorpamplona.mls:mls-jvm:1.6.0") {
        exclude(group = "com.vitorpamplona.crypto", module = "crypto-android")
    }
    implementation("com.vitorpamplona.crypto:crypto-jvm:2.1.2")
}

tasks.register("verifyMlsSpike") {
    group = "verification"
    description = "Compiles the isolated MLS JVM artifact and JVM crypto dependency against TapChat's Android toolchain."
    dependsOn("compileDebugKotlin")
}
