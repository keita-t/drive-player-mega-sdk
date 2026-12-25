plugins {
    alias(libs.plugins.android.library)
    `maven-publish`
}

// Both given by ./thirdparty_build.sh mega-sdk build: what build-native.sh left (its out/ directory, with java/ and jni/),
// and the repository directory to publish into.
val nativeOutput: File = file(providers.gradleProperty("megaSdk.nativeOutput").get())
val repository: File = file(providers.gradleProperty("megaSdk.repository").get())
val coordinates = libs.mega.sdk.get()

android {
    namespace = "nz.mega.sdk"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    // Java alone: the generated bindings and the reader below.
    enableKotlin = false

    defaultConfig {
        // The library is built against API 28 (build-native.sh), and the app's minSdk is lower: the MEGA Storage registers
        // itself on the devices the library runs on alone (docs/architecture/storage-spi/mega.md). Stated as the app's, so
        // that the manifest merger does not refuse the app for it.
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    sourceSets {
        getByName("main").java.directories += nativeOutput.resolve("java").path
        getByName("main").jniLibs.directories += nativeOutput.resolve("jni").path
    }

    packaging {
        jniLibs {
            // build-native.sh strips the library it hands over; packaged as it is.
            keepDebugSymbols += "**/*.so"
        }
    }

    publishing {
        singleVariant("release")
    }
}

// What MEGA writes by hand over the generated bindings is left out: it opens the whole of the SDK to any caller, uploads
// and deletions with it, where the generated MegaApi is visible in its own package alone. MegaReader, in src/main, is what
// the app is given instead. The images and Android helpers would bring dependencies of their own as well.
tasks.withType<JavaCompile>().configureEach {
    exclude(
        "nz/mega/sdk/MegaApiJava.java", "nz/mega/sdk/MegaApiAndroid.java", "nz/mega/sdk/MegaApiSwing.java",
        "nz/mega/sdk/Delegate*.java", "nz/mega/sdk/AndroidGfxProcessor.java", "nz/mega/sdk/MegaChildren.java",
        "nz/mega/sdk/Mega*Android.java", "nz/mega/sdk/MegaTreeProcessorInterface.java",
    )
}

publishing {
    publications {
        register<MavenPublication>("release") {
            groupId = coordinates.module.group
            artifactId = coordinates.module.name
            version = coordinates.versionConstraint.requiredVersion
            afterEvaluate {
                from(components["release"])
            }
            pom {
                name.set("MEGA SDK for Android (DrivePlayer build)")
                description.set("The MEGA SDK and its Java bindings, built by DrivePlayer from MEGA's sources, for reading an account.")
                licenses {
                    license {
                        name.set("BSD 2-Clause \"Simplified\" License")
                        url.set("https://github.com/meganz/sdk/blob/master/LICENSE")
                    }
                }
            }
        }
    }
    repositories {
        maven {
            name = "selfBuilt"
            url = uri(repository)
        }
    }
}
