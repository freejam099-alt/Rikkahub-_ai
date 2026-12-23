plugins {
    id("rikkahub.android.library.compose")
}

android {
    namespace = "dev.supergooey.materialglass"
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    api(libs.androidx.material3)
    implementation(libs.androidx.activity.compose)
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material:material-icons-extended")
}
