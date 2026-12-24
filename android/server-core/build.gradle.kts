plugins {
    id("org.jetbrains.kotlin.jvm")
    `java-library`
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    api("io.grpc:grpc-okhttp:1.66.0")
    api("io.grpc:grpc-core:1.66.0")
    api("io.grpc:grpc-stub:1.66.0")
    api("org.msgpack:msgpack-core:0.9.8")
    compileOnly("org.json:json:20240303")
    implementation("org.jetbrains.kotlin:kotlin-stdlib:1.9.24")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("org.xerial:sqlite-jdbc:3.46.1.3")
}

tasks.test {
    useJUnit()
}
