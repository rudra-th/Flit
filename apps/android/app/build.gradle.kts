import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The release key is never in the repository: CI holds it base64-encoded in
// secrets, and a local build can point FLIT_KEYSTORE at the same file. When it
// is absent the release build is unsigned, which is a test artifact, not
// something to publish.
val releaseKey = System.getenv("FLIT_KEYSTORE")
val releaseKeyPassword = System.getenv("FLIT_KEYSTORE_PASSWORD")
val releaseKeyAlias = System.getenv("FLIT_KEY_ALIAS")
val releaseKeyPassword2 = System.getenv("FLIT_KEY_PASSWORD")
val hasReleaseKey = listOf(
    releaseKey,
    releaseKeyPassword,
    releaseKeyAlias,
    releaseKeyPassword2,
).all { !it.isNullOrBlank() }

// The two ABIs CI compiles. JNA's aar carries mips and armeabi stubs; shipping
// them would claim an install the engine cannot serve.
val shippedAbis = listOf("arm64-v8a", "x86_64")

// Where the phone reads the shared release manifest. The default is the same
// file the desktop updater reads; `-Pflit.updateManifest=file:///…` points a
// debug build at a manifest on the test phone, which is how the checksum, the
// missing-Android case and the installer hand-off are proved without
// publishing anything. It is a build field, never a setting a person edits,
// and only the debug build type reads the override; a release always asks the
// published file.
val updateManifestUrl =
    "https://github.com/rudra-th/Flit/releases/latest/download/latest.json"
val updateManifestOverride = providers.gradleProperty("flit.updateManifest").orNull
    ?.takeIf { it.isNotBlank() }

// The Kotlin bindings and the libraries are both generated, both git-ignored,
// and only consistent with each other when they were produced by the same
// build. A stale pair compiles happily and then dies on the phone with
// "Error looking up function …", which says nothing about the real fault. This
// task compares them before anything is packed, so that build fails here
// instead.
val verifyNativeSurface = tasks.register("verifyNativeSurface") {
    group = "verification"
    description = "Checks libflit_mobile.so against the functions the bindings call."

    val bindingsFile = layout.projectDirectory.file(
        "src/main/java/dev/flit/android/ffi/flit_mobile.kt",
    )
    val librariesDir = layout.projectDirectory.dir("src/main/jniLibs")

    inputs.file(bindingsFile).optional()
    inputs.dir(librariesDir).optional()
    outputs.upToDateWhen { false }

    doLast {
        val bindings = bindingsFile.asFile
        if (!bindings.exists()) {
            throw GradleException(
                "The UniFFI Kotlin bindings are missing (${bindings.path}).\n" +
                    "Generate them from the same revision as the libraries — see " +
                    "apps/android/README.md; the app does not compile without them.",
            )
        }
        val wanted = Regex("""fun\s+([A-Za-z0-9_]*flit_mobile[A-Za-z0-9_]*)\s*\(""")
            .findAll(bindings.readText())
            .map { it.groupValues[1] }
            .toSortedSet()
        if (wanted.isEmpty()) {
            throw GradleException(
                "The bindings at ${bindings.path} declare no native functions; " +
                    "regenerate them from a debug host build.",
            )
        }
        shippedAbis.forEach { abi ->
            val library = librariesDir.file("$abi/libflit_mobile.so").asFile
            if (!library.exists()) {
                throw GradleException(
                    "libflit_mobile.so is missing for $abi (${library.path}).\n" +
                        "An APK packed without it installs and then fails to start " +
                        "its receiver. Build it with cargo ndk as apps/android/README.md " +
                        "describes, or fetch a pair from a green CI run.",
                )
            }
            // Symbol names live in the dynamic string table as plain bytes, so
            // the library can be read without an ELF parser. A name that is not
            // there cannot be exported, which is exactly the failure this task
            // exists to catch.
            val table = String(library.readBytes(), Charsets.ISO_8859_1)
            val missing = wanted.filterNot { table.contains(it) }
            if (missing.isNotEmpty()) {
                throw GradleException(
                    "libflit_mobile.so for $abi was built from another revision: it is " +
                        "missing ${missing.size} of the ${wanted.size} functions the " +
                        "bindings call, starting with ${missing.first()}.\n" +
                        "Rebuild the library and the bindings from one revision — see " +
                        "apps/android/README.md. On a phone this pair fails with " +
                        "\"Error looking up function\".",
                )
            }
        }
    }
}

tasks.named("preBuild").configure { dependsOn(verifyNativeSurface) }

android {
    namespace = "dev.flit.android"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.flit.android"
        minSdk = 26
        targetSdk = 36
        versionCode = 9
        versionName = "1.0.0"

        // The two ABIs CI compiles. JNA's aar carries mips and armeabi stubs;
        // shipping them would claim an install the engine cannot serve.
        ndk {
            abiFilters += shippedAbis
        }

        buildConfigField("String", "UPDATE_MANIFEST_URL", "\"$updateManifestUrl\"")
    }

    signingConfigs {
        create("release") {
            if (hasReleaseKey) {
                storeFile = file(releaseKey!!)
                storePassword = releaseKeyPassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword2
            }
        }
    }

    buildTypes {
        debug {
            // Only a debug build may point its update check at a local file.
            // Release builds take the default field and nothing else.
            if (updateManifestOverride != null) {
                buildConfigField(
                    "String",
                    "UPDATE_MANIFEST_URL",
                    "\"$updateManifestOverride\"",
                )
            }
        }
        release {
            // The APK is an unsigned test artifact unless the release key is
            // present. A tag run always supplies it, so the published APK keeps
            // one identity and upgrades over the previous install.
            isMinifyEnabled = false
            if (hasReleaseKey) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        // libflit_mobile.so arrives through jniLibs from `cargo ndk`; JNA ships
        // its own .so files the same way. Both must stay loadable as-is.
        jniLibs {
            useLegacyPackaging = false
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.06.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")

    // The generated Kotlin bindings borrow JNA's cleaner to free Rust objects;
    // everything else in JNA is only used by the FFI caller machinery.
    //
    // 5.19.1 links libjnidispatch.so for 16 KB pages on every ABI. 5.14.0's
    // x86_64 copy is 4 KB-aligned, which an Android 15 image with 16 KB pages
    // cannot load. Flit's own library and every other native file in the APK
    // are already 16 KB-aligned, so this was the last one out of step.
    implementation("net.java.dev.jna:jna:5.19.1@aar")

    // Walking a SAF tree and mirroring it on disk is DocumentFile's whole job;
    // hand-rolling DocumentsContract queries for nested folders is more code
    // and more ways to fail.
    implementation("androidx.documentfile:documentfile:1.1.0")

    // A browser share is a local address; ZXing turns it into a QR code on the
    // phone so another device can scan it instead of typing the address. Core
    // is pure Java with no Android or camera permissions attached.
    implementation("com.google.zxing:core:3.5.3")

    debugImplementation("androidx.compose.ui:ui-tooling")

    // The policy and settings text is parsed on a plain JVM so the one-time
    // migration can be proved before it runs on someone's phone. Android ships
    // its own org.json; the test classpath needs a real one to parse with.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
