pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "ThreadSmart"

// :core é Kotlin puro e contém toda a lógica crítica de segurança.
include(":core")

// Os módulos Android podem ser excluídos com -PsemAndroid=true (usado pelo CI para testar
// o núcleo sem depender do Android SDK).
if (providers.gradleProperty("semAndroid").orNull != "true") {
    include(":data")
    include(":app")
}
