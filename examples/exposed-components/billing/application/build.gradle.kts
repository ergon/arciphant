dependencies {
    // 'orders:domain' is hidden: depending on it instead would fail the build
    "implementation"(arciphant.component(module = "orders", component = "api"))
}
