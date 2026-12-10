// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.model

import android.content.Context
import android.net.ConnectivityManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

data class ModelDownloadState(
    val isDownloading: Boolean = false,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val isReady: Boolean = false,
)

/**
 * Manages resumable HTTPS download, SHA-256 verification, and deletion of
 * GGUF model weights in noBackupFilesDir (§6.4).
 */
class ModelStore(
    private val context: Context,
    private val client: OkHttpClient = OkHttpClient(),
) {
    private val modelsDir = File(context.noBackupFilesDir, "models").apply { mkdirs() }
    val modelFile = File(modelsDir, MODEL_FILENAME)
    private val partialFile = File(modelsDir, "$MODEL_FILENAME.part")

    private val _state = MutableStateFlow(ModelDownloadState(isReady = isModelReady()))
    val state: StateFlow<ModelDownloadState> = _state.asStateFlow()

    fun isModelReady(): Boolean = modelFile.exists() && modelFile.length() > 0L

    fun isNetworkMetered(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        return cm.isActiveNetworkMetered
    }

    suspend fun downloadModel(
        downloadUrl: String,
        expectedSha256: String?,
    ) = withContext(Dispatchers.IO) {
        _state.value = ModelDownloadState(isDownloading = true, bytesDownloaded = partialFile.length(), totalBytes = EXPECTED_SIZE_BYTES)
        try {
            val existingBytes = if (partialFile.exists()) partialFile.length() else 0L
            val request = Request.Builder()
                .url(downloadUrl)
                .apply {
                    if (existingBytes > 0L) header("Range", "bytes=$existingBytes-")
                }
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful && response.code != 206) {
                    throw IllegalStateException("Model download failed: HTTP ${response.code}")
                }
                val body = response.body ?: throw IllegalStateException("Empty model response body")
                val append = response.code == 206 && existingBytes > 0L
                val total = if (append) existingBytes + body.contentLength().coerceAtLeast(0L) else body.contentLength().coerceAtLeast(EXPECTED_SIZE_BYTES)

                body.byteStream().use { input ->
                    FileOutputStream(partialFile, append).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var downloaded = if (append) existingBytes else 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            _state.value = ModelDownloadState(
                                isDownloading = true,
                                bytesDownloaded = downloaded,
                                totalBytes = total,
                                isReady = false,
                            )
                        }
                    }
                }
            }

            if (!expectedSha256.isNullOrBlank() && expectedSha256 != "PENDING_FASE_4") {
                val actual = sha256(partialFile)
                if (!actual.equals(expectedSha256, ignoreCase = true)) {
                    partialFile.delete()
                    throw SecurityException("SHA-256 mismatch for downloaded model.")
                }
            }

            if (modelFile.exists()) modelFile.delete()
            check(partialFile.renameTo(modelFile)) { "Failed to finalize model file." }
            _state.value = ModelDownloadState(isDownloading = false, isReady = true)
        } catch (t: Throwable) {
            _state.value = ModelDownloadState(isDownloading = false, isReady = isModelReady())
            throw t
        }
    }

    fun deleteModel() {
        partialFile.delete()
        modelFile.delete()
        _state.value = ModelDownloadState(isDownloading = false, isReady = false)
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val MODEL_FILENAME = "qwen3-1.7b-q4_k_m.gguf"
        const val EXPECTED_SIZE_BYTES = 1_150_000_000L
        const val DEFAULT_MODEL_URL =
            "https://huggingface.co/Qwen/Qwen3-1.7B-GGUF/resolve/main/Qwen3-1.7B-Q4_K_M.gguf"
    }
}
