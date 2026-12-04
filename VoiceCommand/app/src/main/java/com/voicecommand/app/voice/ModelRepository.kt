package com.voicecommand.app.voice

import android.content.Context
import android.util.Log
import com.voicecommand.app.core.AppLanguage
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request

sealed interface ModelState {
    data object Missing : ModelState
    data class Downloading(val percent: Int) : ModelState
    data object Installing : ModelState
    data object Ready : ModelState
    data object Failed : ModelState
}

/** Small Apache-2.0 Vosk models used only for wake-word spotting. */
private enum class WakeModel(val language: AppLanguage, val folder: String) {
    ENGLISH(AppLanguage.ENGLISH, "vosk-model-small-en-us-0.15"),
    RUSSIAN(AppLanguage.RUSSIAN, "vosk-model-small-ru-0.22");

    val url: String get() = "https://alphacephei.com/vosk/models/$folder.zip"
}

class ModelRepository(context: Context, private val scope: CoroutineScope) {

    private val root = File(context.filesDir, "models")
    private val cache = context.cacheDir
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val mutableStates = MutableStateFlow(
        WakeModel.entries.associate { model ->
            model.language to if (isInstalled(model)) ModelState.Ready else ModelState.Missing
        },
    )
    val states: StateFlow<Map<AppLanguage, ModelState>> = mutableStates.asStateFlow()

    fun directory(language: AppLanguage): File? =
        WakeModel.entries.firstOrNull { it.language == language && isInstalled(it) }
            ?.let { File(root, it.folder) }

    /** Call from the main thread; repeated calls while a download runs are ignored. */
    fun install(language: AppLanguage) {
        val model = WakeModel.entries.firstOrNull { it.language == language } ?: return
        val current = mutableStates.value[language]
        if (current is ModelState.Downloading || current is ModelState.Installing ||
            current is ModelState.Ready
        ) {
            return
        }
        publish(language, ModelState.Downloading(0))
        scope.launch(Dispatchers.IO) {
            val archive = File(cache, "${model.folder}.zip")
            val staging = File(root, ".staging-${model.folder}")
            try {
                download(model, archive)
                publish(language, ModelState.Installing)
                staging.deleteRecursively()
                unzip(archive, staging)
                val unpacked = File(staging, model.folder)
                if (!File(unpacked, "am").isDirectory) throw IOException("Unexpected model layout")
                val target = File(root, model.folder)
                target.deleteRecursively()
                if (!unpacked.renameTo(target)) throw IOException("Could not move model into place")
                publish(language, ModelState.Ready)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Model install failed", e)
                publish(language, ModelState.Failed)
            } finally {
                archive.delete()
                staging.deleteRecursively()
            }
        }
    }

    private suspend fun download(model: WakeModel, target: File) {
        client.newCall(Request.Builder().url(model.url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val body = response.body
            val total = body.contentLength()
            var done = 0L
            var shown = 0
            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        done += read
                        if (done > MAX_BYTES) throw IOException("Download too large")
                        output.write(buffer, 0, read)
                        val percent = if (total > 0) (done * 100 / total).toInt() else 0
                        if (percent != shown) {
                            shown = percent
                            publish(model.language, ModelState.Downloading(percent))
                        }
                    }
                }
            }
        }
    }

    private fun unzip(archive: File, destination: File) {
        val base = destination.canonicalPath + File.separator
        var written = 0L
        ZipInputStream(archive.inputStream().buffered()).use { zip ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val entry = zip.nextEntry ?: break
                val out = File(destination, entry.name)
                // Reject entries that would escape the destination folder.
                if (!out.canonicalPath.startsWith(base)) throw IOException("Unsafe zip entry")
                if (entry.isDirectory) {
                    out.mkdirs()
                    continue
                }
                out.parentFile?.mkdirs()
                out.outputStream().use { sink ->
                    while (true) {
                        val read = zip.read(buffer)
                        if (read < 0) break
                        written += read
                        if (written > MAX_BYTES) throw IOException("Archive too large")
                        sink.write(buffer, 0, read)
                    }
                }
            }
        }
    }

    private fun isInstalled(model: WakeModel): Boolean = File(root, "${model.folder}/am").isDirectory

    private fun publish(language: AppLanguage, state: ModelState) {
        mutableStates.update { it + (language to state) }
    }

    private companion object {
        const val TAG = "ModelRepository"
        const val MAX_BYTES = 300L * 1024 * 1024
    }
}
