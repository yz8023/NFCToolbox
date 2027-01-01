package cn.nfctoolbox.zeroui.data

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.DocumentsContract
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * In-memory + on-disk runtime log for template developers.
 *
 * Everything lands in `logs/app-YYYYMMDD.log` next to the crash files, so a
 * bug report can ship the operation trail together with the stack trace. The
 * UI observes [flow]; disk writes happen on a dedicated single thread.
 */
object AppLog {
    enum class Level(val label: String) { DEBUG("D"), INFO("I"), WARN("W"), ERROR("E") }

    data class Entry(
        val time: Long,
        val level: Level,
        val tag: String,
        val message: String,
    )

    private const val MaxEntries = 1000
    private val lock = Any()
    private val buffer = ArrayDeque<Entry>()
    private val _flow = MutableStateFlow<List<Entry>>(emptyList())
    val flow: StateFlow<List<Entry>> = _flow

    private val io = Executors.newSingleThreadExecutor { r ->
        Thread(r, "app-log").apply { isDaemon = true }
    }

    @Volatile
    private var directory: File? = null

    /** Points the logger at `<external>/logs` (same folder as crash files). */
    fun install(context: Context) {
        val app = context.applicationContext
        directory = runCatching {
            (app.getExternalFilesDir("logs") ?: File(app.filesDir, "logs")).apply { mkdirs() }
        }.getOrNull()
        i("log", "AppLog installed pid=${Process.myPid()}")
    }

    fun d(tag: String, message: String) = log(Level.DEBUG, tag, message)
    fun i(tag: String, message: String) = log(Level.INFO, tag, message)
    fun w(tag: String, message: String) = log(Level.WARN, tag, message)
    fun e(tag: String, message: String) = log(Level.ERROR, tag, message)

    fun log(level: Level, tag: String, message: String) {
        val entry = Entry(System.currentTimeMillis(), level, tag, message)
        synchronized(lock) {
            buffer.addLast(entry)
            while (buffer.size > MaxEntries) buffer.removeFirst()
            _flow.value = buffer.toList()
        }
        val dir = directory ?: return
        io.execute {
            runCatching {
                val day = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(entry.time))
                val time = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date(entry.time))
                File(dir, "app-$day.log")
                    .appendText("$time ${level.label} $tag: $message\n")
            }
        }
    }

    fun snapshot(): List<Entry> = synchronized(lock) { buffer.toList() }

    fun clear() {
        synchronized(lock) {
            buffer.clear()
            _flow.value = emptyList()
        }
    }

    /** Name of a fresh export file. */
    fun exportFileName(): String =
        "app-log-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.txt"

    /**
     * Recent device logcat for this process (LogSleuth-style context): the
     * framework logs around our own trail — GC, render warnings, Binder errors —
     * are what make an export actually analyzable. Empty when logcat refuses
     * (some rooted setups restrict it).
     */
    fun logcatTail(lines: Int = 2000): String = runCatching {
        val pid = Process.myPid()
        // main+system+crash buffers, thread time format: the export must show
        // the whole picture (crashes live in their own buffer).
        val process = ProcessBuilder(
            "logcat", "-d", "-v", "threadtime",
            "-b", "main", "-b", "system", "-b", "crash",
            "--pid=$pid", "-t", lines.toString(),
        )
            .redirectErrorStream(true)
            .start()
        process.inputStream.bufferedReader().use { it.readText() }.trim()
    }.getOrDefault("").ifEmpty {
        runCatching {
            ProcessBuilder(
                "logcat", "-d", "-v", "threadtime",
                "-b", "main", "-b", "system", "-b", "crash", "-t", lines.toString(),
            )
                .redirectErrorStream(true)
                .start()
                .inputStream.bufferedReader().use { it.readText() }.trim()
        }.getOrDefault("")
    }

    /** Full export text: header with device info plus every buffered entry. */
    fun exportText(): String {
        val header = buildString {
            appendLine("NEW UI app log export")
            appendLine("Time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("PID: ${Process.myPid()}")
            appendLine()
        }
        val trail = snapshot().joinToString("") { entry ->
            val time = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date(entry.time))
            "$time ${entry.level.label} ${entry.tag}: ${entry.message}\n"
        }
        val logcat = logcatTail()
        val context = if (logcat.isEmpty()) "" else buildString {
            appendLine()
            appendLine("--- device logcat for this process (recent) ---")
            appendLine(logcat)
        }
        return header + trail + context
    }

    /** Writes the buffered log to [target] (or the default export folder). */
    fun export(target: File? = null): File? {
        val dir = target ?: directory ?: return null
        return runCatching {
            dir.mkdirs()
            val file = File(dir, exportFileName())
            file.writeText(exportText())
            file
        }.getOrNull()
    }

    /** Creates [name] with [content] inside the SAF tree [treeUri]. */
    fun exportToTree(context: Context, treeUri: Uri, name: String, content: String): Uri? =
        runCatching {
            val doc = DocumentsContract.createDocument(
                context.contentResolver, treeUri, "text/plain", name
            ) ?: return@runCatching null
            context.contentResolver.openOutputStream(doc)?.use { it.write(content.toByteArray()) }
            doc
        }.getOrNull()

    /**
     * Exports [content] as [name] under the configured directory: a SAF tree uri
     * (content://…) is written through the DocumentsProvider, anything else is a
     * filesystem path resolved by [resolveExportDir]. Returns the written location.
     */
    fun exportToConfigured(context: Context, configured: String, name: String, content: String): String? {
        val trimmed = configured.trim()
        if (trimmed.startsWith("content://")) {
            val uri = Uri.parse(trimmed)
            return exportToTree(context, uri, name, content)?.toString()
        }
        val dir = resolveExportDir(context, trimmed) ?: return null
        return runCatching {
            dir.mkdirs()
            val file = File(dir, name)
            file.writeText(content)
            file.absolutePath
        }.getOrNull()
    }
}

/**
 * Rolling breadcrumb of what the user actually did — settings changes,
 * navigation, explicit actions. Dumped into crash files so "it crashed but I
 * don't know when / what I did" becomes answerable, and recorded verbatim
 * while a repro session is running.
 */
object OpLog {
    private const val MaxOps = 300
    private val lock = Any()
    private val ring = ArrayDeque<String>()

    @Volatile
    private var reproFile: File? = null

    val reproActive: Boolean get() = reproFile != null

    fun record(operation: String) {
        val stamp = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
        val line = "$stamp $operation"
        synchronized(lock) {
            ring.addLast(line)
            while (ring.size > MaxOps) ring.removeFirst()
        }
        AppLog.d("ops", operation)
        reproFile?.let { file ->
            // Repro sessions keep everything, not only the last MaxOps.
            runCatching { file.appendText(line + "\n") }
        }
    }

    fun snapshot(): List<String> = synchronized(lock) { ring.toList() }

    fun dump(): String = snapshot().joinToString("\n")

    fun clear() = synchronized(lock) { ring.clear() }

    /** Starts a detailed recording session; returns the file being written. */
    fun startRepro(context: Context): File? {
        if (reproActive) return reproFile
        val dir = runCatching {
            (context.getExternalFilesDir("logs") ?: File(context.filesDir, "logs")).apply { mkdirs() }
        }.getOrNull() ?: return null
        val file = File(
            dir,
            "repro-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.log",
        )
        runCatching {
            file.writeText(
                "NEW UI repro session\n" +
                    "Start: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}\n" +
                    "Device: ${Build.MANUFACTURER} ${Build.MODEL} / SDK ${Build.VERSION.SDK_INT}\n" +
                    "\n--- operations ---\n",
            )
        }.getOrNull() ?: return null
        reproFile = file
        record("repro.start")
        return file
    }

    /** Stops the session; returns the finished file (or null when inactive). */
    fun stopRepro(): File? {
        val file = reproFile ?: return null
        record("repro.stop")
        runCatching {
            file.appendText("\n--- end ---\nStop: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}\n")
        }
        reproFile = null
        return file
    }
}

/** Crash-file helpers for the log viewer UI. */
object CrashStats {
    data class Summary(
        val count: Int,
        val lastTime: Long,
        val lastFile: File?,
        val lastHead: String?,
    )

    fun directory(context: Context): File? = runCatching {
        (context.getExternalFilesDir("logs") ?: File(context.filesDir, "logs")).apply { mkdirs() }
    }.getOrNull()

    fun summary(context: Context): Summary? {
        val dir = directory(context) ?: return null
        val files = dir.listFiles { f -> f.isFile && f.name.startsWith("crash_") }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
        val countFile = File(dir, "crash_count.txt")
        val storedCount = runCatching { countFile.readText().trim().toInt() }.getOrDefault(0)
        val count = maxOf(storedCount, files.size)
        val last = files.firstOrNull()
        val head = last?.let { f ->
            runCatching { f.readText().lineSequence().take(12).joinToString("\n") }.getOrNull()
        }
        return Summary(
            count = count,
            lastTime = last?.lastModified() ?: 0L,
            lastFile = last,
            lastHead = head,
        )
    }

    fun recordCrash(context: Context) {
        val dir = directory(context) ?: return
        runCatching {
            val countFile = File(dir, "crash_count.txt")
            val current = runCatching { countFile.readText().trim().toInt() }.getOrDefault(0)
            countFile.writeText((current + 1).toString())
        }
    }

    fun clear(context: Context) {
        val dir = directory(context) ?: return
        runCatching {
            dir.listFiles { f -> f.isFile && (f.name.startsWith("crash_") || f.name == "crash_count.txt") }
                ?.forEach { it.delete() }
        }
        AppLog.i("crash", "crash records cleared")
    }
}

/** Resolves the export folder: configured path, else the default logs folder. */
fun resolveExportDir(context: Context, configured: String): File? {
    val trimmed = configured.trim()
    if (trimmed.isNotEmpty()) {
        val custom = File(trimmed)
        val ok = runCatching { custom.exists() || custom.mkdirs() }.getOrDefault(false)
        if (ok && custom.isDirectory && custom.canWrite()) return custom
    }
    return CrashStats.directory(context)?.let { File(it, "export") }
}

/**
 * Names of [AppSettings] fields whose values differ between [old] and [new].
 * Plain Java reflection — data classes keep their backing fields, and this
 * avoids a kotlin-reflect dependency just to log a change.
 */
fun changedSettings(old: AppSettings, new: AppSettings): List<String> {
    if (old == new) return emptyList()
    return AppSettings::class.java.declaredFields.mapNotNull { field ->
        if (field.isSynthetic || java.lang.reflect.Modifier.isStatic(field.modifiers)) {
            return@mapNotNull null
        }
        runCatching {
            field.isAccessible = true
            val a = field.get(old)
            val b = field.get(new)
            if (a != b) "${field.name}: ${shortValue(a)} → ${shortValue(b)}" else null
        }.getOrNull()
    }
}

private fun shortValue(value: Any?): String = when (value) {
    null -> "null"
    is String -> if (value.length > 48) "\"${value.take(45)}…\"" else "\"$value\""
    else -> value.toString().take(64)
}
