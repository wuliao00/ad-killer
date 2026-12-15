plugins { kotlin("jvm") version "2.1.21" }
kotlin { jvmToolchain(17) }
dependencies {
    implementation("com.google.re2j:re2j:1.8")
    testImplementation(kotlin("test"))
}
