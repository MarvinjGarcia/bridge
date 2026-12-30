import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget = JvmTarget.JVM_17 }
}

dependencies {
    implementation(libs.serialization.json)
    testImplementation(libs.junit)
}

tasks.test {
    // Path to the `bridge-dev` tool of the Mac. With it, the tests also talk to the real Mac code.
    val mac = providers.environmentVariable("BRIDGE_DEV")
    inputs.property("bridgeDev", mac.orElse(""))
    outputs.upToDateWhen { !mac.isPresent }
}
