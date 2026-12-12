plugins {
    id("com.android.application")
}

android {
    namespace = "com.kuaijie.richeng"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.kuaijie.richeng"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
}

// 让产物直接叫「快捷日程-v版本号.apk」，不再是 app-debug.apk
androidComponents {
    onVariants { variant ->
        variant.outputs.forEach { output ->
            val name = "快捷日程-v0.1.apk"
            (output as com.android.build.api.variant.impl.VariantOutputImpl)
                .outputFileName.set(name)
        }
    }
}
