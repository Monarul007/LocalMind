package com.example.agent

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import com.example.data.local.ChatRepository
import com.example.data.local.LocalNoteEntity
import com.example.data.local.LocalTaskEntity
import com.example.data.model.AgentToolStep
import com.example.rag.LocalKnowledgeTrainer
import com.google.ai.edge.litertlm.Tool
import com.google.ai.edge.litertlm.ToolParam
import com.google.ai.edge.litertlm.ToolSet
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.pow
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

class LocalAgentTools(
    private val context: Context,
    private val repository: ChatRepository,
    private val knowledgeTrainer: LocalKnowledgeTrainer,
    private val activePackIdProvider: () -> String?,
    private val onStepRecorded: (AgentToolStep) -> Unit
) : ToolSet {

    private fun <T> tracked(
        toolName: String,
        argsSummary: String,
        block: () -> Pair<String, T>
    ): String {
        val start = System.currentTimeMillis()
        return try {
            val (summary, result) = block()
            onStepRecorded(
                AgentToolStep(
                    toolName = toolName,
                    argumentsSummary = argsSummary,
                    resultSummary = summary,
                    durationMs = System.currentTimeMillis() - start,
                    success = true
                )
            )
            result.toString()
        } catch (e: Exception) {
            val msg = "Tool error: ${e.message ?: "unknown failure"}"
            onStepRecorded(
                AgentToolStep(
                    toolName = toolName,
                    argumentsSummary = argsSummary,
                    resultSummary = msg,
                    durationMs = System.currentTimeMillis() - start,
                    success = false
                )
            )
            msg
        }
    }

    @Tool(description = "Search the user's locally trained Knowledge Vault documents and files for relevant information.")
    fun searchKnowledgeVault(
        @ToolParam(description = "Search query keywords or question") query: String
    ): String = tracked("search_knowledge_vault", "query=\"$query\"") {
        val results = runBlocking(Dispatchers.IO) {
            knowledgeTrainer.retrieveRelevant(activePackIdProvider(), query, topK = 4)
        }
        if (results.isEmpty()) {
            "No matching chunks found" to "No matching excerpts found in the local Knowledge Vault."
        } else {
            val formatted = results.joinToString("\n\n") { src ->
                "[${src.docName} #${src.chunkIndex + 1}] ${src.snippet}"
            }
            "Found ${results.size} relevant excerpt(s)" to formatted
        }
    }

    @Tool(description = "Create and save a persistent local task or reminder in the device database.")
    fun createLocalTask(
        @ToolParam(description = "Short title of the task") title: String,
        @ToolParam(description = "Optional details or action notes") details: String,
        @ToolParam(description = "Priority level: High, Normal, or Low") priority: String,
        @ToolParam(description = "Due date label, e.g. Today, Tomorrow, Friday, or Anytime") dueDate: String
    ): String = tracked("create_local_task", "title=\"$title\", priority=$priority") {
        val cleanPriority = when (priority.lowercase()) {
            "high" -> "High"
            "low" -> "Low"
            else -> "Normal"
        }
        val task = LocalTaskEntity(
            id = UUID.randomUUID().toString(),
            title = title.trim(),
            details = details.trim(),
            priority = cleanPriority,
            dueDateLabel = dueDate.ifBlank { "Anytime" },
            isCompleted = false,
            createdByAgent = true
        )
        runBlocking(Dispatchers.IO) { repository.upsertTask(task) }
        "Created task '${task.title}'" to "Saved local task '${task.title}' (Priority: $cleanPriority, Due: ${task.dueDateLabel})."
    }

    @Tool(description = "List all pending and completed local tasks saved on the device.")
    fun listLocalTasks(): String = tracked("list_local_tasks", "all") {
        val tasks = runBlocking(Dispatchers.IO) { repository.getTasksOnce() }
        if (tasks.isEmpty()) {
            "0 tasks" to "There are currently no local tasks."
        } else {
            val formatted = tasks.joinToString("\n") { t ->
                val box = if (t.isCompleted) "[DONE]" else "[TODO]"
                "$box ${t.title} (Priority: ${t.priority}, Due: ${t.dueDateLabel})${if (t.details.isNotBlank()) " - ${t.details}" else ""}"
            }
            "Listed ${tasks.size} task(s)" to formatted
        }
    }

    @Tool(description = "Mark a local task as completed by matching its title.")
    fun completeLocalTask(
        @ToolParam(description = "Part of the task title to mark complete") titleQuery: String
    ): String = tracked("complete_local_task", "query=\"$titleQuery\"") {
        val result = runBlocking(Dispatchers.IO) {
            val tasks = repository.getTasksOnce()
            val match = tasks.firstOrNull { !it.isCompleted && it.title.contains(titleQuery, ignoreCase = true) }
            if (match != null) {
                repository.upsertTask(match.copy(isCompleted = true))
                "Completed '${match.title}'" to "Marked task '${match.title}' as completed."
            } else {
                "No pending task matched" to "No pending task matched '$titleQuery'."
            }
        }
        result
    }

    @Tool(description = "Create a persistent local note stored privately on the device.")
    fun createLocalNote(
        @ToolParam(description = "Title of the note") title: String,
        @ToolParam(description = "Body text of the note") content: String,
        @ToolParam(description = "Comma-separated tags, e.g. work, summary") tags: String
    ): String = tracked("create_local_note", "title=\"$title\"") {
        val note = LocalNoteEntity(
            id = UUID.randomUUID().toString(),
            title = title.trim(),
            content = content.trim(),
            tags = tags.trim(),
            createdByAgent = true
        )
        runBlocking(Dispatchers.IO) { repository.upsertNote(note) }
        "Saved note '${note.title}'" to "Saved local note '${note.title}'."
    }

    @Tool(description = "List all saved local notes from the device workspace.")
    fun listLocalNotes(): String = tracked("list_local_notes", "all") {
        val notes = runBlocking(Dispatchers.IO) { repository.getNotesOnce() }
        if (notes.isEmpty()) {
            "0 notes" to "No local notes saved yet."
        } else {
            val text = notes.take(10).joinToString("\n\n") { n ->
                "Title: ${n.title}\nTags: ${n.tags}\nContent: ${n.content.take(300)}"
            }
            "Listed ${notes.size} note(s)" to text
        }
    }

    @Tool(description = "Inspect real Android device telemetry: battery level, free storage, connectivity status, and hardware info.")
    fun getDeviceTelemetry(): String = tracked("get_device_telemetry", "system") {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) (level * 100) / scale else -1

        val stat = StatFs(Environment.getDataDirectory().path)
        val freeMb = (stat.availableBytes / (1024L * 1024L))
        val totalMb = (stat.totalBytes / (1024L * 1024L))

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val netCaps = cm?.getNetworkCapabilities(cm.activeNetwork)
        val online = netCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

        val summary = "Battery $batteryPct%, Free ${freeMb}MB, Online=$online"
        val details = "Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}), " +
            "Battery: ${batteryPct}%, Free Storage: ${freeMb} MB / ${totalMb} MB, " +
            "Network Connected: $online (Inference runs 100% offline locally)."
        summary to details
    }

    @Tool(description = "Get the current local date, time, and timezone on the device.")
    fun getCurrentDateTime(): String = tracked("get_current_datetime", "now") {
        val fmt = SimpleDateFormat("EEEE, MMM d, yyyy 'at' HH:mm:ss z", Locale.getDefault())
        val formatted = fmt.format(Date())
        formatted to formatted
    }

    @Tool(description = "Evaluate a mathematical arithmetic expression safely, supporting +, -, *, /, ^, parentheses, and sqrt().")
    fun evaluateMath(
        @ToolParam(description = "Arithmetic expression such as (45 * 1.18) + sqrt(144)") expression: String
    ): String = tracked("evaluate_math", expression) {
        val value = SafeMathEvaluator.evaluate(expression)
        val formatted = if (value % 1.0 == 0.0) value.toLong().toString() else "%.6f".format(Locale.US, value).trimEnd('0').trimEnd('.')
        "= $formatted" to "Result: $formatted"
    }
}

internal object SafeMathEvaluator {
    fun evaluate(expr: String): Double {
        val clean = expr.replace(" ", "").lowercase(Locale.US)
        var pos = -1
        var ch = 0

        fun nextChar() {
            pos++
            ch = if (pos < clean.length) clean[pos].code else -1
        }

        fun eat(charToEat: Int): Boolean {
            while (ch == ' '.code) nextChar()
            if (ch == charToEat) {
                nextChar()
                return true
            }
            return false
        }

        lateinit var parseExpression: () -> Double
        lateinit var parseTerm: () -> Double
        lateinit var parseFactor: () -> Double

        parseFactor = {
            if (eat('+'.code)) {
                parseFactor()
            } else if (eat('-'.code)) {
                -parseFactor()
            } else {
                var x: Double
                val startPos = pos
                if (eat('('.code)) {
                    x = parseExpression()
                    if (!eat(')'.code)) throw IllegalArgumentException("Missing ')'")
                } else if ((ch in '0'.code..'9'.code) || ch == '.'.code) {
                    while ((ch in '0'.code..'9'.code) || ch == '.'.code) nextChar()
                    x = clean.substring(startPos, pos).toDouble()
                } else if (ch in 'a'.code..'z'.code) {
                    while (ch in 'a'.code..'z'.code) nextChar()
                    val func = clean.substring(startPos, pos)
                    if (!eat('('.code)) throw IllegalArgumentException("Expected '(' after $func")
                    val arg = parseExpression()
                    if (!eat(')'.code)) throw IllegalArgumentException("Missing ')' after $func")
                    x = when (func) {
                        "sqrt" -> sqrt(arg)
                        else -> throw IllegalArgumentException("Unknown function: $func")
                    }
                } else {
                    throw IllegalArgumentException("Unexpected char at $pos")
                }
                if (eat('^'.code)) x = x.pow(parseFactor())
                x
            }
        }

        parseTerm = {
            var x = parseFactor()
            var loop = true
            while (loop) {
                when {
                    eat('*'.code) -> x *= parseFactor()
                    eat('/'.code) -> {
                        val d = parseFactor()
                        if (d == 0.0) throw ArithmeticException("Division by zero")
                        x /= d
                    }
                    else -> loop = false
                }
            }
            x
        }

        parseExpression = {
            var x = parseTerm()
            var loop = true
            while (loop) {
                when {
                    eat('+'.code) -> x += parseTerm()
                    eat('-'.code) -> x -= parseTerm()
                    else -> loop = false
                }
            }
            x
        }

        nextChar()
        val result = parseExpression()
        if (pos < clean.length) throw IllegalArgumentException("Unexpected trailing character")
        return result
    }
}
