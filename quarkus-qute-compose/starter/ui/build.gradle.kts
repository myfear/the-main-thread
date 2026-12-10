import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("multiplatform")
    id("org.jetbrains.kotlin.plugin.compose")
}

kotlin {
    jvm {
        compilerOptions.jvmTarget.set(JvmTarget.JVM_25)
    }
    js {
        browser {
            commonWebpackConfig {
                outputFileName = "quantity-picker.js"
            }
        }
        binaries.executable()
    }

    sourceSets {
        commonMain.dependencies {
            implementation("androidx.compose.runtime:runtime:1.12.0")
            implementation("org.jetbrains.compose.html.eap:html-core-eap:0.0.2+dev8")
            implementation("org.jetbrains.compose.html:kotlinx-browser-common-subset:0.0.1+dev2")
        }
    }
}
