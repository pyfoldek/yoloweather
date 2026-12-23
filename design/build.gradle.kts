plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}
kotlin { jvmToolchain(21) }
android {
    namespace = "org.pyfold.yoloweather.design"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 29 }
    buildFeatures { compose = true }
}
dependencies {
    api(platform(libs.compose.bom))
    api(libs.compose.foundation)
    api(libs.compose.material3)
    api(libs.shapes)
    implementation(libs.core)
    testImplementation(libs.junit)
}
