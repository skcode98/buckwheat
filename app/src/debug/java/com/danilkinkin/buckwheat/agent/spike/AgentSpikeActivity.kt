package com.danilkinkin.buckwheat.agent.spike

import android.app.Activity
import android.os.Bundle
import android.util.Log
import android.widget.ScrollView
import android.widget.TextView
import com.danilkinkin.buckwheat.agent.engine.AgentBackend
import com.danilkinkin.buckwheat.agent.engine.LocalLlmEngine
import com.danilkinkin.buckwheat.agent.model.ModelCatalog
import com.danilkinkin.buckwheat.agent.model.ModelStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import java.io.File

// Debug-only M0 spike. Loads the real model with the production engine wrapper and streams one
// answer so we can quote measured load time, first-token latency and decode speed. Not part of
// the release build; launched with:
//   adb shell am start -n com.danilkinkin.buckwheat/.agent.spike.AgentSpikeActivity
class AgentSpikeActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var output: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        output = TextView(this).apply {
            textSize = 13f
            setPadding(32, 64, 32, 32)
        }
        setContentView(ScrollView(this).apply { addView(output) })

        scope.launch { runSpike() }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun runSpike() {
        val model = ModelCatalog.qwen
        val store = ModelStore(applicationContext)
        val external = File(getExternalFilesDir(null), "models/${model.fileName}")

        append("model=${model.fileName}\nexternal=${external.absolutePath} exists=${external.isFile}")

        if (!store.isInstalled(model)) {
            if (!external.isFile) {
                append("RESULT: model file missing, push it first")
                return
            }
            append("copying model into private storage...")
            val copied = runCatching {
                store.fileFor(model).parentFile?.mkdirs()
                external.copyTo(store.fileFor(model), overwrite = true)
                true
            }.getOrElse { error ->
                append("copy failed: $error")
                false
            }
            if (!copied) return
            runCatching { external.delete() }
        }

        val engine = LocalLlmEngine(applicationContext, store)
        val startedAt = System.currentTimeMillis()
        val state = engine.load(model, AgentBackend.CPU)
        val loadMs = System.currentTimeMillis() - startedAt
        Log.i(TAG, "load state=$state loadMs=$loadMs")
        append("\nload=${state}\nloadMs=$loadMs")

        if (state !is com.danilkinkin.buckwheat.agent.engine.EngineState.Ready) {
            append("RESULT: engine not ready")
            return
        }

        var firstTokenMs = -1L
        var answer = ""
        val genStartedAt = System.currentTimeMillis()
        engine.generate(
            question = "In one short sentence, what is a budget?",
            systemInstruction = "You are a concise assistant. Answer in one short sentence.",
            maxOutputTokens = 96,
        ).collect { chunk ->
            if (firstTokenMs < 0) {
                firstTokenMs = System.currentTimeMillis() - genStartedAt
                Log.i(TAG, "firstTokenMs=$firstTokenMs")
                append("\nfirstTokenMs=$firstTokenMs")
            }
            answer = chunk.full
            output.text = "${output.text}\n\n[streaming]\n$answer"
        }
        val genMs = System.currentTimeMillis() - genStartedAt

        val metrics = buildString {
            append("\n\ngenerateMs=$genMs firstTokenMs=$firstTokenMs chars=${answer.length}")
            append("\npeakRssKb=${peakRssKb()}")
            append("\nanswer=$answer")
        }
        Log.i(TAG, metrics.trim())
        append(metrics)

        engine.unload()
        Log.i(TAG, "RESULT: ok")
        append("\n\nRESULT: ok")
    }

    private fun append(text: String) {
        Log.i(TAG, text)
        output.text = "${output.text}\n$text"
    }

    // VmHWM is the high-water mark of the whole process, which includes the native model arena.
    private fun peakRssKb(): String = runCatching {
        File("/proc/self/status").readLines()
            .firstOrNull { it.startsWith("VmHWM") }
            ?.substringAfter(":")
            ?.trim()
            ?: "unknown"
    }.getOrDefault("unknown")

    private companion object {
        const val TAG = "AgentSpike"
    }
}
