import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// 签名口令放在 keystore/keystore.properties（本地文件，不进任何仓库）。
// 环境变量优先，方便以后换机器时覆盖。
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore/keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

fun prop(key: String, env: String): String =
    System.getenv(env) ?: keystoreProps.getProperty(key) ?: ""

android {
    namespace = "com.zhangyuanquan.safebox"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.zhangyuanquan.safebox"
        // 26 = Android 8.0。为了让 java.util.Base64 可用，加密层才能在普通 JVM 上跑测试
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        resourceConfigurations += listOf("zh", "en")

        // 只留真机 ABI。x86/x86_64 是模拟器架构，ML Kit 的 native 库在
        // 这两套上各占约 5.7 MB，全部是纯浪费；arm64 覆盖 2017 年之后的全部设备，
        // armeabi-v7a 兜住 32 位老机。
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    packaging {
        resources {
            // BouncyCastle 带来了整套后量子算法的数据文件（Picnic / ML-KEM 等），
            // 我们只用它的 Argon2id，这些一个字节都用不到。单元测试会实际跑
            // Argon2id，排错了会立刻红。
            excludes += listOf("org/bouncycastle/**")
        }
    }

    signingConfigs {
        create("release") {
            val path = prop("storeFile", "SAFEBOX_STORE_FILE")
            if (path.isNotBlank()) {
                storeFile = rootProject.file(path)
                storeType = "PKCS12"
                storePassword = prop("storePassword", "SAFEBOX_STORE_PASSWORD")
                keyAlias = prop("keyAlias", "SAFEBOX_KEY_ALIAS")
                keyPassword = prop("keyPassword", "SAFEBOX_KEY_PASSWORD")
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (prop("storeFile", "SAFEBOX_STORE_FILE").isNotBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }
            // 防截屏在 release 永远开启
            buildConfigField("boolean", "SECURE_SCREEN", "true")
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            // 防截屏 debug 也默认开——别人自构建装出来的密码箱不该裸奔；
            // 需要截图（README 素材等）时加 -PallowScreenshot 构建
            buildConfigField("boolean", "SECURE_SCREEN",
                if (providers.gradleProperty("allowScreenshot").isPresent) "false" else "true")
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            // 只排冲突的：OSGI 清单和 kotlin_module 重复会打包报错。
            // 第三方许可归属见 docs/THIRD_PARTY_NOTICES.md
            excludes += setOf(
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF",
                "META-INF/*.kotlin_module"
            )
        }
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    implementation("androidx.biometric:biometric:1.1.0")
    // BiometricPrompt 需要 FragmentActivity
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // Argon2id（内存硬 KDF）
    implementation("org.bouncycastle:bcprov-jdk18on:1.78.1")

    // 扫码：CameraX + ML Kit
    // 注意必须用 com.google.mlkit（bundled，模型打进包），不能用 play-services-mlkit（依赖 Google Play 服务）
    implementation("androidx.camera:camera-core:1.4.0")
    implementation("androidx.camera:camera-camera2:1.4.0")
    implementation("androidx.camera:camera-lifecycle:1.4.0")
    implementation("androidx.camera:camera-view:1.4.0")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")

    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.2")

    testImplementation("junit:junit:4.13.2")
    // Android 里的 org.json 是桩实现，单元测试要换成真的才能跑序列化
    testImplementation("org.json:json:20240303")
}
