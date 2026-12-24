plugins { alias(libs.plugins.kotlin.jvm); alias(libs.plugins.serialization) }
kotlin { jvmToolchain(17) }
dependencies { implementation(libs.serialization.json); testImplementation(libs.junit) }
