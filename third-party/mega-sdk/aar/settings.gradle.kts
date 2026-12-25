// Packages the MEGA SDK that third-party/mega-sdk/build-native.sh builds — libmega.so and the Java bindings generated
// with it — as an Android library, and publishes it to the local repository the app's build resolves it from. A build of
// its own, not a project of the app's: it runs once per build of the SDK (./thirdparty_build.sh mega-sdk build).
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
    // The app's catalog, so the library is built with the app's Android Gradle Plugin and
    // published under the coordinates the app depends on.
    versionCatalogs {
        create("libs") {
            from(files("../../../gradle/libs.versions.toml"))
        }
    }
}

rootProject.name = "mega-sdk"
