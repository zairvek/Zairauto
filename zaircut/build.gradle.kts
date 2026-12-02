// Versiones de plugins en un solo sitio. AGP solo se resuelve si se compila la app.
buildscript {
    val kotlinVersion = "2.4.21"
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("androidx.*")
                includeGroupByRegex("com\\.google\\.android.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:$kotlinVersion")
        classpath("org.jetbrains.kotlin:kotlin-serialization:$kotlinVersion")
        classpath("org.jetbrains.kotlin:compose-compiler-gradle-plugin:$kotlinVersion")
        if (System.getenv("ZAIRCUT_CORE_ONLY") == null) {
            classpath("com.android.tools.build:gradle:9.5.3")
        }
    }
}
