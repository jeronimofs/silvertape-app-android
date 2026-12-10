// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "br.dev.jeronimo.silvertape.summarization"
    compileSdk = 35

    defaultConfig {
        minSdk = 31
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    if (rootProject.file("third_party/llama.cpp/CMakeLists.txt").exists()) {
        externalNativeBuild {
            cmake {
                path = file("src/main/cpp/CMakeLists.txt")
                version = "3.22.1"
            }
        }
    }
}

dependencies {
    implementation(project(":content-kit"))
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

tasks.register("verifyNoNetworkDependencies") {
    group = "verification"
    description = "Verifies summarization-kit has no networking libraries or imports (§6.1)."
    doLast {
        val forbiddenModules = listOf("okhttp", "retrofit", "ktor-client", "volley", "cronet")
        configurations
            .filter { it.isCanBeResolved }
            .forEach { cfg ->
                cfg.incoming.resolutionResult.allComponents.forEach { component ->
                    val id = component.id.displayName.lowercase()
                    forbiddenModules.forEach { forbidden ->
                        if (id.contains(forbidden)) {
                            throw GradleException("Forbidden networking dependency '$id' in summarization-kit ($cfg)")
                        }
                    }
                }
            }

        val forbiddenImports = listOf("java.net.", "javax.net.", "okhttp", "HttpURLConnection")
        fileTree("src/main").matching { include("**/*.kt", "**/*.java") }.forEach { file ->
            val content = file.readText()
            forbiddenImports.forEach { token ->
                if (content.contains(token)) {
                    throw GradleException("Forbidden networking reference '$token' in ${file.path}")
                }
            }
        }
    }
}
