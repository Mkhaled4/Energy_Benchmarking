plugins { application }

java { toolchain { languageVersion = JavaLanguageVersion.of(25) } }

application {
    mainClass = "energy.sampler.Sampler"
    applicationDefaultJvmArgs = listOf("--enable-native-access=ALL-UNNAMED")
}
