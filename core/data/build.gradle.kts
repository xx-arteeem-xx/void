plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.voidmsg.core.data"
    compileSdk = 35
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    api(project(":core:domain"))
    implementation(project(":core:common"))
    implementation(project(":core:crypto"))
    implementation(project(":core:keystore"))
    implementation(project(":core:protocol"))
    implementation(project(":core:network"))
    implementation(project(":core:tor"))
    implementation(project(":core:database"))

    implementation(libs.coroutines.android)
    implementation(libs.paging.runtime)
    implementation(libs.hilt.android)
    implementation(libs.javax.inject)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.coroutines.test)
}
