import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject

// Builds rclone from source. go.mod pins the versions of rclone, Go and all dependencies.
//   ./gradlew :rclone:android   librclone.so for the app, needs the NDK
//   ./gradlew :rclone:host      rclone for this computer, used by the engine tests

@CacheableTask
abstract class BuildRclone @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    /** Android ABI to GOARCH. Empty builds for this computer. */
    @get:Input abstract val abis: MapProperty<String, String>
    /** The computer that builds, because the host program only runs there. */
    @get:Input abstract val host: Property<String>
    @get:Input abstract val ndkVersion: Property<String>
    @get:Input abstract val minSdk: Property<Int>
    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY) abstract val module: ConfigurableFileCollection
    @get:Internal abstract val moduleDir: DirectoryProperty
    @get:Internal abstract val sdkDir: Property<String>
    @get:OutputDirectory abstract val output: DirectoryProperty

    @TaskAction
    fun build() {
        val goMod = moduleDir.file("go.mod").get().asFile.readText()
        val goWanted = Regex("""^go (\S+)""", RegexOption.MULTILINE).find(goMod)!!.groupValues[1]
        val rclone = Regex("""github\.com/rclone/rclone (v\S+)""").find(goMod)!!.groupValues[1]
        val goFound = ByteArrayOutputStream().also { out ->
            exec.exec { commandLine("go", "env", "GOVERSION"); environment("GOTOOLCHAIN", "local"); standardOutput = out }
        }.toString().trim()
        if (goFound != "go$goWanted") throw GradleException("rclone/go.mod asks for Go $goWanted, found $goFound")

        val dir = output.get().asFile.apply { deleteRecursively(); mkdirs() }
        if (abis.get().isEmpty()) {
            go(rclone, dir.resolve("rclone"), mapOf("CGO_ENABLED" to "0"), tags = "noselfupdate")
        }
        for ((abi, arch) in abis.get()) {
            val triple = mapOf("arm64" to "aarch64", "amd64" to "x86_64").getValue(arch) + "-linux-android${minSdk.get()}"
            val toolchain = if (System.getProperty("os.name").startsWith("Mac")) "darwin-x86_64" else "linux-x86_64"
            val clang = File(sdkDir.get(), "ndk/${ndkVersion.get()}/toolchains/llvm/prebuilt/$toolchain/bin/$triple-clang")
            if (!clang.exists()) throw GradleException("Missing $clang. Run: sdkmanager 'ndk;${ndkVersion.get()}'")
            // Android only starts programs from the library folder, hence the name.
            val binary = dir.resolve("$abi/librclone.so")
            val env = mapOf(
                "CGO_ENABLED" to "1", "GOOS" to "android", "GOARCH" to arch, "CC" to clang.path,
                "CGO_LDFLAGS" to "-fuse-ld=lld -Wl,--hash-style=both -Wl,-z,max-page-size=$PAGE_SIZE -s",
            )
            go(rclone, binary, env, tags = "android noselfupdate")
            checkAlignment(binary)
        }
    }

    private fun go(version: String, target: File, env: Map<String, String>, tags: String) {
        exec.exec {
            workingDir(moduleDir)
            // No path, no build id and no version control stamp, so the same input gives the same bytes.
            environment(env + mapOf("GOTOOLCHAIN" to "local", "GOFLAGS" to "-mod=readonly -trimpath -buildvcs=false"))
            commandLine(
                "go", "build", "-tags", tags, "-o", target.path,
                "-ldflags", "-s -buildid= -X github.com/rclone/rclone/fs.Version=$version", "github.com/rclone/rclone",
            )
        }
    }

    /** Devices with 16 KB memory pages refuse programs whose segments are aligned to less. */
    private fun checkAlignment(file: File) {
        val elf = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        val start = elf.getLong(0x20).toInt()
        val loads = (0 until elf.getShort(0x38)).map { start + it * elf.getShort(0x36) }.filter { elf.getInt(it) == 1 }
        if (loads.isEmpty() || loads.any { elf.getLong(it + 0x30) < PAGE_SIZE }) {
            throw GradleException("$file is not aligned to 16 KB pages")
        }
    }

    companion object {
        const val PAGE_SIZE = 16384
    }
}

val sdk = providers.environmentVariable("ANDROID_HOME").orElse(
    providers.fileContents(rootProject.layout.projectDirectory.file("local.properties")).asText
        .map { text -> Regex("""^sdk\.dir=(.*)$""", RegexOption.MULTILINE).find(text)?.groupValues?.get(1)?.trim().orEmpty() }
)

tasks.withType<BuildRclone>().configureEach {
    group = "build"
    module.from("go.mod", "go.sum")
    host = "${System.getProperty("os.name")} ${System.getProperty("os.arch")}"
    moduleDir = layout.projectDirectory
    ndkVersion = providers.gradleProperty("syncline.ndkVersion")
    minSdk = 33
    sdkDir = sdk
}

tasks.register<BuildRclone>("android") {
    description = "Builds rclone for the phone (arm64-v8a) and the emulator (x86_64)."
    abis = mapOf("arm64-v8a" to "arm64", "x86_64" to "amd64")
    output = layout.buildDirectory.dir("jniLibs")
}

tasks.register<BuildRclone>("host") {
    description = "Builds rclone for this computer."
    abis = emptyMap<String, String>()
    output = layout.buildDirectory.dir("host")
}
