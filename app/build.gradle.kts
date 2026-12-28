plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "app.myfinance"
    // AndroidX (Compose 1.13, core 1.20, Hilt 1.4) needs compileSdk 37.1 or later. targetSdk stays at
    // 36, the level Google Play requires, so no new runtime behaviour is opted into.
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "app.myfinance"
        minSdk = 26
        targetSdk = 36
        versionCode = 29
        versionName = "0.10.0"

        // The logos of MoMo, I&M, MoKash, Binance and Airtel on their accounts and numbers. They belong to those
        // companies, and Google Play wants their permission first: -PnoLogos builds without them (see the README).
        buildConfigField("boolean", "COMPANY_LOGOS", (!providers.gradleProperty("noLogos").isPresent).toString())
    }

    // "notif" reads MoMo alerts from notifications only and is the first Play release.
    // "sms" also reads the SMS inbox, once Play approves the SMS permissions declaration.
    flavorDimensions += "ingest"
    productFlavors {
        create("notif") {
            dimension = "ingest"
        }
        create("sms") {
            dimension = "ingest"
            versionNameSuffix = "-sms"
        }
    }

    buildTypes {
        // What goes on phones. R8 takes out unused code and compiles the rest for speed, and the baseline
        // profile (src/main/baselineProfiles) tells Android what to compile before it is first used.
        // -Punshrunk leaves R8 out, to record that profile with the names the source has (see the README).
        val shrunk = !providers.gradleProperty("unshrunk").isPresent
        release {
            isMinifyEnabled = shrunk
            isShrinkResources = shrunk
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Until there is a Play upload key: the test key every build so far was signed with, so this
            // one installs over them and keeps their data.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            // Robolectric reads the app's resources (fonts, drawables) for the screenshot tests.
            isIncludeAndroidResources = true
        }
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/LICENSE.md",
                "META-INF/NOTICE.md",
                "META-INF/LICENSE.txt",
                "META-INF/NOTICE.txt",
                "META-INF/DEPENDENCIES",
            )
        }
    }
}

// Dagger 2.61 reads Kotlin class metadata with kotlin-metadata-jvm 2.3, which rejects classes built by
// Kotlin 2.5 ("maximum supported version is 2.4.0"). The 2.5 reader reads both.
configurations.configureEach {
    resolutionStrategy.eachDependency {
        if (requested.group == "org.jetbrains.kotlin" && requested.name == "kotlin-metadata-jvm") {
            useVersion(libs.versions.kotlin.get())
            because("Hilt's processor must read Kotlin ${libs.versions.kotlin.get()} metadata")
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.generateKotlin", "true")
}

dependencies {
    implementation(project(":core:parser"))
    implementation(project(":core:insights"))
    implementation(project(":core:pay"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.sqlcipher.android)
    implementation(libs.androidx.sqlite)

    implementation(libs.work.runtime.ktx)
    implementation(libs.androidx.biometric)
    implementation(libs.datastore.preferences)
    implementation(libs.coroutines.android)
    implementation(libs.javamail.android)
    implementation(libs.javamail.activation)
    implementation(libs.jsoup)

    testImplementation(libs.junit4)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}

tasks.withType<Test>().configureEach {
    // Robolectric downloads Android's framework jars at test time. A machine that can't reach Maven
    // Central directly can point it at a mirror with -ProbolectricRepoUrl=... (or in gradle.properties).
    providers.gradleProperty("robolectricRepoUrl").orNull?.let { systemProperty("robolectric.dependency.repo.url", it) }
    // Screenshots are written here when -Pscreenshots is given; otherwise the screenshot tests skip. With -Pphone
    // and -Ptext every page is on that phone or has text of that size instead, in a folder named after them.
    val phone = providers.gradleProperty("phone").orNull
    val text = providers.gradleProperty("text").orNull
    phone?.let { systemProperty("screenshots.phone", it) }
    text?.let { systemProperty("screenshots.text", it) }
    providers.gradleProperty("screenshots").orNull?.let {
        val folder = listOfNotNull("screenshots", phone, text?.let { "text-$it" }).joinToString("-")
        systemProperty("screenshots.dir", layout.buildDirectory.dir(folder).get().asFile.absolutePath)
    }
    // The same for the film of the app in motion (MotionFilm), with -Pfilm.
    providers.gradleProperty("film").orNull?.let {
        systemProperty("film.dir", layout.buildDirectory.dir("film").get().asFile.absolutePath)
    }
    maxHeapSize = "2g"
}
