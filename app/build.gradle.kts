plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.roborazzi)
  alias(libs.plugins.secrets)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.docquiz.qxzpwt"
    // PP-OCRv6 SDK 要求 minSdk 26（Android 8.0）
    minSdk = 26
    targetSdk = 36
    versionCode = 3
    versionName = "1.2.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  // 正式发布时通过 KEYSTORE_PATH / STORE_PASSWORD / KEY_PASSWORD 环境变量注入真实上传密钥；
  // 本地没有 my-upload-key.jks 时回退到 debug 签名，保证 release 包可直接构建、安装验证。
  val hasUploadKey = (System.getenv("KEYSTORE_PATH") != null) ||
      file("${rootDir}/my-upload-key.jks").exists()

  buildTypes {
    release {
      isCrunchPngs = true
      // 开启 R8：代码压缩、混淆、优化；配合 shrinkResources 裁剪无用资源
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.getByName(if (hasUploadKey) "release" else "debugConfig")

      // 生产包只保留 arm64-v8a。
      // onnxruntime + opencv 的 x86_64 版 so 合计约 87MB（仅 OpenCV 就 49MB），
      // 而 arm64 仅 50MB；x86_64 只是模拟器调试需要，不应进入正式包。
      ndk {
        abiFilters += listOf("arm64-v8a")
      }
    }
    debug {
      signingConfig = signingConfigs.getByName("debugConfig")
      // 调试包额外保留 x86_64，便于在模拟器上验证 PP-OCRv6 的真实推理效果
      ndk {
        abiFilters += listOf("arm64-v8a", "x86_64")
      }
    }
  }

  // 仅保留中文与英文资源，裁掉 AndroidX/Compose 内置的多语言字符串
  androidResources {
    localeFilters += listOf("zh", "en")
    // OCR 模型体积大且只需顺序读取，不压缩可加快冷启动加载
    noCompress += listOf("onnx")
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
}

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation("com.google.zxing:core:3.5.3")
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  // implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  // implementation(libs.coil.compose)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // 本地 OCR：ML Kit 中文识别（自带离线模型，约 1.9MB）
  implementation(libs.mlkit.text.recognition.chinese)
  // 本地 OCR：PP-OCRv6 端侧推理（onnxruntime + opencv，仅 arm64 打包）
  implementation(libs.onnxruntime.android)
  implementation(libs.opencv.android)
  // Liquid Glass 背景模糊（模糊其后方内容，API 31+ 走真模糊）
  implementation(libs.haze)
  // 后台定时同步与长任务队列（切后台/锁屏不中断）
  implementation(libs.androidx.work.runtime.ktx)
  // implementation(libs.play.services.location)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.org.json)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  testImplementation(libs.roborazzi)
  testImplementation(libs.roborazzi.compose)
  testImplementation(libs.roborazzi.junit.rule)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  "ksp"(libs.moshi.kotlin.codegen)
}
