// Aplicativo Android: serviço de acessibilidade, painel flutuante e tela de configuração inicial.
// Kotlin já vem embutido no AGP 9. O APK de depuração é assinado com a chave de depuração padrão do
// Android e pode ser instalado manualmente; a assinatura de lançamento fica para a fase final.
plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "br.com.threadsmart"
    compileSdk = 36

    defaultConfig {
        applicationId = "br.com.threadsmart"
        minSdk = 26
        targetSdk = 36
        versionCode = 4
        versionName = "0.4.0-preview"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":data"))
    implementation(libs.kotlinx.coroutines.android)
}
