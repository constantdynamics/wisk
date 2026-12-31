plugins {
    id("org.jetbrains.kotlin.jvm")
}

// Everything Wisk knows and decides, without Android: the facts, what somebody knows and likes, what comes next, the
// quizzes and the documents shared with Tep. Tep uses an exact copy of src/ (tools/naar-tep.sh).
kotlin { jvmToolchain(21) }
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    testImplementation("junit:junit:4.13.2")
}
