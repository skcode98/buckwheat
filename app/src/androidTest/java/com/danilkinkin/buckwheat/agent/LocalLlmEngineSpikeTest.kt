package com.danilkinkin.buckwheat.agent

import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.danilkinkin.buckwheat.agent.engine.AgentBackend
import com.danilkinkin.buckwheat.agent.engine.EngineState
import com.danilkinkin.buckwheat.agent.engine.LocalLlmEngine
import com.danilkinkin.buckwheat.agent.model.ModelCatalog
import com.danilkinkin.buckwheat.agent.model.ModelStore
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

// M0 feasibility spike: load the real model and stream one answer, so the plan can quote
// measured load time and decode speed instead of published numbers. Requires the model file
// to be pushed to the app's external files dir first:
//   adb push Qwen3.5-0.8B_mixed48_h1024.litertlm \
//     /sdcard/Android/data/com.danilkinkin.buckwheat/files/models/
@RunWith(AndroidJUnit4::class)
class LocalLlmEngineSpikeTest {
    @Test
    fun loadAndGenerateOneAnswer() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val model = ModelCatalog.qwen
        val external = File(context.getExternalFilesDir(null), "models/${model.fileName}")
        assumeTrue("Model not pushed to ${external.absolutePath}", external.isFile)

        val store = ModelStore(context)
        if (!store.isInstalled(model)) {
            val target = store.fileFor(model)
            target.parentFile?.mkdirs()
            external.copyTo(target, overwrite = true)
        }

        val engine = LocalLlmEngine(context, store)
        val started = System.currentTimeMillis()
        val state = engine.load(model, AgentBackend.CPU)
        val loadMs = System.currentTimeMillis() - started
        Log.i(TAG, "state=$state loadMs=$loadMs")
        assertTrue("Engine did not become ready: $state", state is EngineState.Ready)

        var firstTokenMs = -1L
        var answer = ""
        val genStarted = System.currentTimeMillis()
        engine.generate(
            question = "In one short sentence, what is a budget?",
            systemInstruction = "You are a concise assistant. Answer in one sentence.",
            maxOutputTokens = 96,
        ).collect { chunk ->
            if (firstTokenMs < 0) {
                firstTokenMs = System.currentTimeMillis() - genStarted
                Log.i(TAG, "first token after ${firstTokenMs}ms")
            }
            answer = chunk.full
        }
        val genMs = System.currentTimeMillis() - genStarted
        Log.i(TAG, "generateMs=$genMs firstTokenMs=$firstTokenMs chars=${answer.length}")
        Log.i(TAG, "answer=$answer")

        engine.unload()
        assertTrue("Empty answer", answer.isNotBlank())
    }

    private companion object {
        const val TAG = "LocalLlmSpike"
    }
}
