plugins {
    id("idea")
}

idea {
    project {
        setLanguageLevel(JavaVersion.VERSION_25)
        targetBytecodeVersion = JavaVersion.VERSION_25
    }
}
