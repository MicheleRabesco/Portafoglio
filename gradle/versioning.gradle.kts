import java.util.Properties

val versionFile = rootProject.file("version.properties")

fun loadVersionProps(): Properties {
    val props = Properties()
    if (versionFile.exists()) {
        versionFile.inputStream().use { props.load(it) }
    }
    return props
}

fun saveVersionProps(major: Int, minor: Int, patch: Int, code: Int) {
    val content = buildString {
        appendLine("VERSION_MAJOR=$major")
        appendLine("VERSION_MINOR=$minor")
        appendLine("VERSION_PATCH=$patch")
        appendLine("VERSION_CODE=$code")
    }
    versionFile.writeText(content)
}

tasks.register("printVersion") {
    group = "versioning"
    description = "Prints the current app versionName and versionCode."
    doLast {
        val props = loadVersionProps()
        val major = props.getProperty("VERSION_MAJOR", "1").toInt()
        val minor = props.getProperty("VERSION_MINOR", "0").toInt()
        val patch = props.getProperty("VERSION_PATCH", "0").toInt()
        val code = props.getProperty("VERSION_CODE", "1").toInt()
        println("Portafoglio v$major.$minor.$patch (versionCode=$code)")
    }
}

fun registerBumpTask(taskName: String, taskDescription: String, transform: (Int, Int, Int, Int) -> List<Int>) {
    tasks.register(taskName) {
        group = "versioning"
        description = taskDescription
        doLast {
            val props = loadVersionProps()
            val major = props.getProperty("VERSION_MAJOR", "1").toInt()
            val minor = props.getProperty("VERSION_MINOR", "0").toInt()
            val patch = props.getProperty("VERSION_PATCH", "0").toInt()
            val code = props.getProperty("VERSION_CODE", "1").toInt()
            val (newMajor, newMinor, newPatch, newCode) = transform(major, minor, patch, code)
            saveVersionProps(newMajor, newMinor, newPatch, newCode)
            println("Bumped version: $major.$minor.$patch ($code) -> $newMajor.$newMinor.$newPatch ($newCode)")
        }
    }
}

registerBumpTask("bumpPatch", "Increments PATCH version and versionCode.") { major, minor, patch, code ->
    listOf(major, minor, patch + 1, code + 1)
}

registerBumpTask("bumpMinor", "Increments MINOR version, resets PATCH, and increments versionCode.") { major, minor, _, code ->
    listOf(major, minor + 1, 0, code + 1)
}

registerBumpTask("bumpMajor", "Increments MAJOR version, resets MINOR/PATCH, and increments versionCode.") { major, _, _, code ->
    listOf(major + 1, 0, 0, code + 1)
}
