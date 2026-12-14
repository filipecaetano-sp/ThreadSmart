// Módulo Android de persistência: Room (histórico de eventos) e DataStore (configurações).
// Kotlin já vem embutido no AGP 9, por isso não há plugin kotlin-android.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.ksp)
    alias(libs.plugins.androidx.room)
}

android {
    namespace = "br.com.threadsmart.data"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

room {
    // O esquema do banco é versionado no repositório para permitir migrações seguras.
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    // Tipos do núcleo, do DataStore e do Flow aparecem na API pública deste módulo, por isso são "api".
    api(project(":core"))
    api(libs.androidx.datastore.preferences)
    api(libs.kotlinx.coroutines.android)
    // BancoDeDados expõe RoomDatabase como superclasse na API pública.
    api(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)
}
