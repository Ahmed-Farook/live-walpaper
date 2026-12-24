package com.uphill.app.platform

import com.uphill.app.data.Updates
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** This system's file in every GitHub release. Installed apps look for these exact names, so they must not change. */
val INSTALLER: String = when {
    !IS_MAC -> "Uphill-Windows.exe"
    System.getProperty("os.arch") == "aarch64" -> "Uphill-Mac-Apple-Silicon.dmg"
    else -> "Uphill-Mac-Intel.dmg"
}

/** Test builds only (-PupdateFeed=…): reads update.json and the installers from there instead of GitHub. */
val UPDATE_FEED: String? = System.getProperty("uphill.feed")

/** The packaged program, or null when run from Gradle. */
private val executable: File? = System.getProperty("jpackage.app-path")?.let(::File)

/** The same, for starting it from elsewhere. Null when it runs from a place it won't stay in, like the disk image. */
val PROGRAM: File? get() = executable.takeIf { CAN_INSTALL_UPDATES }

/** The Uphill.app this runs from, or null anywhere but in a packaged Mac app. */
val MAC_APP: File? = if (IS_MAC) executable?.parentFile?.parentFile?.parentFile else null

/** Not when opened straight from the disk image, or from the read-only place macOS moves apps it doesn't trust yet to. */
val CAN_INSTALL_UPDATES: Boolean =
    if (IS_MAC) MAC_APP != null && !MAC_APP.path.startsWith("/Volumes/") && "/AppTranslocation/" !in MAC_APP.path else executable != null

const val UPDATE_ENDING = "Uphill closes and opens again by itself when it's done."

private lateinit var work: File
private var quit: () -> Unit = {}

/** Where updates are prepared, and how to end the app so that it can be replaced. */
fun prepareUpdates(dataFolder: File, onQuit: () -> Unit) {
    quit = onQuit
    work = File(dataFolder, "update")
    // Left by the script that finished the last update, if it couldn't.
    val failed = File(work, "failed").exists()
    work.deleteRecursively()
    if (failed) Updates.installEnded(failed = true)
}

fun updateFolder(): File = work

fun installUpdate(file: File) {
    val command = if (IS_MAC) prepareMac(file) else windowsCommand(ProcessHandle.current().pid(), file, executable!!, File(work, "failed"))
    closeAssistants()
    ProcessBuilder(command)
        .redirectErrorStream(true).redirectOutput(File(work, "log")).redirectInput(File(if (IS_MAC) "/dev/null" else "NUL"))
        .start()
    quit()
}

/**
 * An AI app keeps `Uphill --mcp` running. It would hold on to the files that Windows is about to replace,
 * and on either system the old version would go on changing the new one's tasks. The AI app starts it again.
 */
internal fun closeAssistants(program: String? = executable?.path, self: Long = ProcessHandle.current().pid()) {
    ProcessHandle.allProcesses()
        .filter { it.pid() != self && program != null && it.info().command().orElse("").equals(program, ignoreCase = !IS_MAC) }
        .forEach { it.destroyForcibly() }
}

/** Copies the new app out of the disk image, ready to be swapped in once this one has quit. */
private fun prepareMac(image: File): List<String> {
    val app = MAC_APP!!
    if (!app.parentFile.canWrite()) throw IOException("No permission to change ${app.parent}")
    val mounted = File(work, "image").apply { mkdirs() }
    val fresh = File(work, "Uphill.app")
    run("hdiutil", "attach", "-quiet", "-nobrowse", "-noautoopen", "-readonly", "-mountpoint", mounted.path, image.path)
    try {
        run("ditto", File(mounted, "Uphill.app").path, fresh.path)
    } finally {
        runCatching { run("hdiutil", "detach", "-quiet", "-force", mounted.path) }
    }
    run("codesign", "--verify", "--deep", "--strict", fresh.path)
    return macCommand(ProcessHandle.current().pid(), app, fresh, work)
}

/**
 * Waits for the app to quit, swaps its contents for the new ones, or puts them back if that fails, and
 * opens it again. The app itself is never moved, and macOS is told about the new contents at once:
 * otherwise it forgets the widget that came with it.
 */
internal fun macCommand(pid: Long, app: File, fresh: File, work: File): List<String> = listOf(
    "/bin/sh", "-c",
    """
    i=0; while kill -0 "$1" 2>/dev/null && [ ${'$'}i -lt 150 ]; do sleep 0.2; i=${'$'}((i+1)); done
    if [ -d "$3/Contents" ] && mv "$2/Contents" "$4/previous" && mv "$3/Contents" "$2/Contents"; then rm -rf "$4/previous" "$3"; touch "$2"
    else touch "$4/failed"; [ -e "$2/Contents" ] || mv "$4/previous" "$2/Contents"; fi
    /System/Library/Frameworks/CoreServices.framework/Frameworks/LaunchServices.framework/Support/lsregister -f "$2"
    if [ -n "${'$'}UPHILL_DATA" ]; then open -n --env "UPHILL_DATA=${'$'}UPHILL_DATA" "$2"; else open "$2"; fi
    """.trimIndent(),
    "uphill-update", "$pid", app.path, fresh.path, work.path,
)

/** Waits for the app to quit, runs the installer with only a progress bar to see, and opens the app again. */
internal fun windowsCommand(pid: Long, installer: File, app: File, failed: File): List<String> {
    fun quoted(file: File) = "'${file.path.replace("'", "''")}'"
    return listOf(
        "powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-WindowStyle", "Hidden", "-Command",
        "Wait-Process -Id $pid -Timeout 30 -ErrorAction SilentlyContinue; " +
            "\$p = Start-Process -FilePath ${quoted(installer)} -ArgumentList '/passive' -Wait -PassThru; " +
            "if (\$p.ExitCode -ne 0) { New-Item -ItemType File -Force -Path ${quoted(failed)} | Out-Null }; " +
            "Start-Process -FilePath ${quoted(app)}",
    )
}

private fun run(vararg command: String) {
    val process = ProcessBuilder(*command).redirectErrorStream(true).redirectOutput(File(work, "log")).start()
    if (!process.waitFor(3, TimeUnit.MINUTES)) { process.destroyForcibly(); throw IOException("${command[0]} took too long") }
    if (process.exitValue() != 0) throw IOException("${command[0]} ended with ${process.exitValue()}")
}
