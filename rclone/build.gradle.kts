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

        val patched = patchedModule()
        val dir = output.get().asFile.apply { deleteRecursively(); mkdirs() }
        if (abis.get().isEmpty()) {
            go(patched, rclone, dir.resolve("rclone"), mapOf("CGO_ENABLED" to "0"), tags = "noselfupdate")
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
            go(patched, rclone, binary, env, tags = "android noselfupdate")
            checkAlignment(binary)
        }
    }

    /**
     * Makes a copy of rclone's source without two errors of rclone 1.76.1. Remove each once it is fixed there.
     *
     * It takes the files of a destination folder that it cannot list for missing ones and overwrites them without a
     * copy in the backup folder. Reported as https://github.com/rclone/rclone/issues/10704.
     *
     * And it repeats a move on a WebDAV server that answered with an error. Nextcloud sometimes does so although it
     * moved the file. The second attempt then finds nothing to move, and the new version is not uploaded. A server that
     * empties the destination first even loses the file.
     *
     * On Android it also replaces the characters in file names that the shared storage refuses, as rclone does on Windows.
     * The option for that is no way out: bisync names its lists after it and would not find those of earlier runs.
     *
     * Nor does the shared storage tell names apart that differ only in case. rclone must know that, or it deletes a file
     * right after giving it a new case. Android compares like Unicode does: "Straße" is "STRASSE", and invisible characters
     * do not count. rclone's own comparison knows neither. And when a file gets a new case on one side and a new content
     * on the other, bisync must not take the old name for a deletion, or the winner of the conflict vanishes.
     *
     * @return a go.mod that uses the copy
     */
    private fun patchedModule(): File {
        // "go list" names no folder for a module that was never downloaded.
        exec.exec {
            workingDir(moduleDir)
            environment("GOTOOLCHAIN", "local")
            commandLine("go", "mod", "download", "github.com/rclone/rclone")
        }
        val found = ByteArrayOutputStream()
        exec.exec {
            workingDir(moduleDir)
            environment("GOTOOLCHAIN", "local")
            commandLine("go", "list", "-mod=readonly", "-f", "{{.Dir}}", "-m", "github.com/rclone/rclone")
            standardOutput = found
        }
        val copy = temporaryDir.resolve("rclone").apply { deleteRecursively() }
        // Go protects its originals against writing, and the copy must not inherit that.
        File(found.toString().trim()).walk().filter { it.isFile }.forEach { file ->
            file.inputStream().use { input ->
                val target = copy.resolve(file.relativeTo(File(found.toString().trim()))).apply { parentFile.mkdirs() }
                target.outputStream().use { input.copyTo(it) }
            }
        }
        lateinit var file: File
        lateinit var text: String
        fun open(path: String) {
            file = copy.resolve(path)
            text = file.readText()
        }
        fun replace(old: String, new: String) {
            if (text.split(old).size != 2) throw GradleException("${file.name} of rclone has changed, check whether the fix is still needed")
            text = text.replace(old, new)
        }

        open("fs/march/march.go")
        replace("\t\tdstListCancelled       bool\n", "\t\tdstListCancelled       bool\n\t\tdstListFailed          atomic.Bool\n")
        replace(
            "\t\t\t\tdstListCancelled = true\n\t\t\t}\n",
            "\t\t\t\tdstListCancelled = true\n\t\t\t} else if dstListErr != nil && dstListErr != fs.ErrorDirNotFound {\n" +
                "\t\t\t\tdstListFailed.Store(true)\n\t\t\t}\n",
        )
        replace(
            "\t\trecurse := m.Callback.SrcOnly(src)\n\t\tif recurse && job.srcDepth > 0 {",
            "\t\tif dstListFailed.Load() {\n\t\t\treturn // It may well exist.\n\t\t}\n" +
                "\t\trecurse := m.Callback.SrcOnly(src)\n\t\tif recurse && job.srcDepth > 0 {",
        )
        if ("\t\"sync/atomic\"\n" !in text) replace("\t\"sync\"\n", "\t\"sync\"\n\t\"sync/atomic\"\n")
        file.writeText(text)

        open("backend/webdav/webdav.go")
        replace(
            "src.ModTime(ctx).Unix())\n\t}\n\t// Direct the MOVE/COPY to the source server\n" +
                "\terr = srcFs.pacer.Call(func() (bool, error) {\n" +
                "\t\tresp, err = srcFs.srv.Call(ctx, &opts)\n\t\treturn srcFs.shouldRetry(ctx, resp, err)\n\t})\n",
            "src.ModTime(ctx).Unix())\n\t}\n\t// Direct the MOVE/COPY to the source server\n" +
                "\tfor tries := 1; ; tries++ {\n" +
                "\t\tretry := false\n" +
                "\t\terr = srcFs.pacer.CallNoRetry(func() (bool, error) {\n" +
                "\t\t\tresp, err = srcFs.srv.Call(ctx, &opts)\n\t\t\tretry, err = srcFs.shouldRetry(ctx, resp, err)\n\t\t\treturn retry, err\n\t\t})\n" +
                "\t\tif err == nil || !retry || tries >= fs.GetConfig(ctx).LowLevelRetries {\n\t\t\tbreak\n\t\t}\n" +
                "\t\tif method != \"MOVE\" {\n\t\t\tcontinue\n\t\t}\n" +
                "\t\t// It may have moved in spite of the error. Some servers would now delete it, to make room for a source that is gone.\n" +
                "\t\tif _, srcErr := srcFs.NewObject(ctx, srcObj.remote); !errors.Is(srcErr, fs.ErrorObjectNotFound) {\n\t\t\tcontinue\n\t\t}\n" +
                "\t\tmoved, movedErr := f.NewObject(ctx, remote)\n" +
                "\t\tif movedErr == nil && moved.Size() == src.Size() && moved.ModTime(ctx).Unix() == src.ModTime(ctx).Unix() {\n\t\t\terr = nil\n\t\t}\n" +
                "\t\tbreak\n\t}\n",
        )
        file.writeText(text)

        open("lib/encoder/os_other.go")
        replace("//go:build !windows && !darwin\n", "//go:build !windows && !darwin && !android\n")
        file.writeText(text)
        // The same as LocalNames in the engine.
        copy.resolve("lib/encoder/os_android.go").writeText(
            "package encoder\n\n// OS is the encoding used by the local backend on Android\n" +
                "const OS = Base | EncodeWin | EncodeBackSlash | EncodeCtl | EncodeDel\n",
        )

        open("backend/local/local.go")
        replace("return runtime.GOOS == \"windows\" ||", "return runtime.GOOS == \"android\" || runtime.GOOS == \"windows\" ||")
        file.writeText(text)
        copy.resolve("lib/casefold").mkdirs()
        copy.resolve("lib/casefold/casefold.go").writeText(CASEFOLD)
        val import = "\t\"github.com/rclone/rclone/lib/casefold\"\n"
        open("fs/march/march.go")
        replace("m.transforms, strings.ToLower)", "m.transforms, casefold.Fold)")
        replace("\t\"strings\"\n", "")
        replace("\t\"github.com/rclone/rclone/lib/transform\"\n", import + "\t\"github.com/rclone/rclone/lib/transform\"\n")
        file.writeText(text)
        open("cmd/bisync/deltas.go")
        replace("s = strings.ToLower(s)", "s = casefold.Fold(s)")
        replace("\tb.updateAliases(ctx, ds1, ds2)\n", "\tb.updateAliases(ctx, ds1, ds2)\n\tb.forgetOldCases(ctx, ds1, ds2)\n")
        text += FORGET_OLD_CASES
        replace("\t\"github.com/rclone/rclone/lib/terminal\"\n", import + "\t\"github.com/rclone/rclone/lib/terminal\"\n")
        file.writeText(text)
        open("fs/operations/operations.go")
        replace("srcPath = strings.ToLower(srcPath)", "srcPath = casefold.Fold(srcPath)")
        replace("dstPath = strings.ToLower(dstPath)", "dstPath = casefold.Fold(dstPath)")
        replace("strings.EqualFold(dstFilePath, srcFilePath)", "casefold.Fold(dstFilePath) == casefold.Fold(srcFilePath)")
        replace("\t\"github.com/rclone/rclone/lib/random\"\n", import + "\t\"github.com/rclone/rclone/lib/random\"\n")
        file.writeText(text)

        val root = moduleDir.get().asFile
        root.resolve("go.sum").copyTo(temporaryDir.resolve("go.sum"), overwrite = true)
        // A relative path, because it ends up in the program, which must not depend on where it was built.
        val replace = "\nreplace github.com/rclone/rclone => ./${copy.relativeTo(root).invariantSeparatorsPath}\n"
        return temporaryDir.resolve("go.mod").apply { writeText(root.resolve("go.mod").readText() + replace) }
    }

    private fun go(goMod: File, version: String, target: File, env: Map<String, String>, tags: String) {
        exec.exec {
            workingDir(moduleDir)
            // No path, no build id and no version control stamp, so the same input gives the same bytes.
            environment(env + mapOf("GOTOOLCHAIN" to "local", "GOFLAGS" to "-mod=readonly -trimpath -buildvcs=false"))
            commandLine(
                "go", "build", "-modfile", goMod.path, "-tags", tags, "-o", target.path,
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

        val FORGET_OLD_CASES = """

            // forgetOldCases drops the deletion of a name that lives on with another case, if the other side changed the file too.
            func (b *bisyncRun) forgetOldCases(ctx context.Context, ds1, ds2 *deltaSet) {
            	if !fs.GetConfig(ctx).IgnoreCaseSync {
            		return
            	}
            	forget := func(ds, other *deltaSet, ls *fileList) {
            		present := map[string]bool{}
            		for _, name := range ls.list {
            			present[casefold.Fold(name)] = true
            		}
            		changed := map[string]bool{}
            		for name, d := range other.deltas {
            			if d.is(deltaOther) {
            				changed[casefold.Fold(name)] = true
            			}
            		}
            		for name, d := range ds.deltas {
            			if key := casefold.Fold(name); d.is(deltaDeleted) && present[key] && changed[key] {
            				delete(ds.deltas, name)
            			}
            		}
            	}
            	forget(ds1, ds2, b.march.ls1)
            	forget(ds2, ds1, b.march.ls2)
            }
        """.trimIndent() + "\n"

        val CASEFOLD = """
            // Package casefold compares names like the shared storage of Android does.
            package casefold

            import (
            	"strings"
            	"unicode"

            	"golang.org/x/text/cases"
            	"golang.org/x/text/unicode/norm"
            )

            // Fold returns the same for all names that Android takes for one.
            func Fold(s string) string {
            	s = strings.Map(func(r rune) rune {
            		if unicode.In(r, unicode.Variation_Selector, unicode.Other_Default_Ignorable_Code_Point, unicode.Join_Control) || r == 0xAD || r == 0x2060 || r == 0xFEFF {
            			return -1
            		}
            		return r
            	}, s)
            	return norm.NFC.String(cases.Fold().String(norm.NFD.String(s)))
            }
        """.trimIndent() + "\n"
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
