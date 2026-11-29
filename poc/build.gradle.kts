plugins {
    kotlin("jvm")
    application
}

dependencies {
    implementation(project(":shared"))
}

application {
    mainClass.set("snupitube.poc.MainKt")
}

tasks.named<JavaExec>("run") {
    // Downloads vão para <raiz do projeto>/downloads
    workingDir = rootDir
}
