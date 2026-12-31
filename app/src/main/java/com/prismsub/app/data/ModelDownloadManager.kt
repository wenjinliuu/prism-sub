package com.prismsub.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.prismsub.app.model.AppSettings
import com.prismsub.app.model.AsrModelSpec
import com.prismsub.app.model.DownloadStatus
import com.prismsub.app.model.MirrorMode
import com.prismsub.app.model.ModelCatalog
import com.prismsub.app.model.MtModelSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class ModelDownloadManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val _statuses = MutableStateFlow<Map<String, DownloadStatus>>(emptyMap())
    val statuses: StateFlow<Map<String, DownloadStatus>> = _statuses.asStateFlow()

    val modelsRootDir: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "models").apply { mkdirs() }

    val asrRootDir: File
        get() = File(modelsRootDir, "asr").apply { mkdirs() }

    val mtRootDir: File
        get() = File(modelsRootDir, "mt").apply { mkdirs() }

    init {
        refreshInstalledStates()
    }

    fun asrModelDir(spec: AsrModelSpec): File = File(asrRootDir, spec.extractedDirName)

    fun mtModelFile(spec: MtModelSpec): File =
        if (spec.isCustomLocal && !spec.customAbsolutePath.isNullOrBlank()) {
            File(spec.customAbsolutePath)
        } else {
            File(mtRootDir, spec.fileName)
        }

    fun isAsrInstalled(spec: AsrModelSpec): Boolean {
        val dir = asrModelDir(spec)
        if (!dir.isDirectory) return false
        val files = dir.listFiles()?.map { it.name }?.toSet() ?: emptySet()
        return files.any { it.endsWith(".onnx") }
    }

    fun isMtInstalled(spec: MtModelSpec): Boolean {
        val file = mtModelFile(spec)
        if (!file.isFile) return false
        val minExpected = if (spec.sizeBytes > 0) (spec.sizeBytes * 0.85).toLong() else 20L * 1024 * 1024
        return file.length() >= minExpected
    }

    fun refreshInstalledStates() {
        val next = mutableMapOf<String, DownloadStatus>()
        for (spec in ModelCatalog.asrModels) {
            if (activeJobs.containsKey(spec.id)) {
                _statuses.value[spec.id]?.let { next[spec.id] = it }
            } else {
                val dir = asrModelDir(spec)
                next[spec.id] = if (isAsrInstalled(spec)) {
                    DownloadStatus.Ready(directorySize(dir))
                } else {
                    DownloadStatus.NotInstalled
                }
            }
        }
        for (spec in ModelCatalog.mtModels) {
            if (activeJobs.containsKey(spec.id)) {
                _statuses.value[spec.id]?.let { next[spec.id] = it }
            } else {
                val file = mtModelFile(spec)
                next[spec.id] = if (isMtInstalled(spec)) {
                    DownloadStatus.Ready(file.length())
                } else {
                    DownloadStatus.NotInstalled
                }
            }
        }
        _statuses.value = next
    }

    fun resolveMirrorUrl(rawUrl: String, settings: AppSettings): String {
        return when (settings.mirrorMode) {
            MirrorMode.OFFICIAL -> rawUrl
            MirrorMode.CN_MIRROR -> when {
                rawUrl.startsWith("https://huggingface.co/") ->
                    rawUrl.replaceFirst("https://huggingface.co", "https://hf-mirror.com")
                rawUrl.startsWith("https://github.com/") ->
                    "https://gh-proxy.com/$rawUrl"
                else -> rawUrl
            }
            MirrorMode.CUSTOM -> when {
                rawUrl.startsWith("https://huggingface.co/") && settings.customHfBase.isNotBlank() ->
                    rawUrl.replaceFirst("https://huggingface.co", settings.customHfBase.trimEnd('/'))
                rawUrl.startsWith("https://github.com/") && settings.customGhPrefix.isNotBlank() ->
                    "${settings.customGhPrefix}$rawUrl"
                else -> rawUrl
            }
        }
    }

    fun downloadAsr(spec: AsrModelSpec, settings: AppSettings) {
        if (activeJobs.containsKey(spec.id)) return
        val job = scope.launch {
            val archivePart = File(asrRootDir, "${spec.archiveFileName}.part")
            val archiveFinal = File(asrRootDir, spec.archiveFileName)
            try {
                val url = resolveMirrorUrl(spec.downloadUrl, settings)
                downloadFileResumable(spec.id, url, archivePart, spec.sizeBytes)
                if (archiveFinal.exists()) archiveFinal.delete()
                archivePart.renameTo(archiveFinal)

                setStatus(spec.id, DownloadStatus.Extracting("正在解压听写模型…"))
                extractTarBz2(archiveFinal, asrRootDir) { entryName ->
                    setStatus(spec.id, DownloadStatus.Extracting("解压中：$entryName"))
                }
                archiveFinal.delete()

                val targetDir = asrModelDir(spec)
                if (!isAsrInstalled(spec)) {
                    throw IllegalStateException("解压完成但未找到 .onnx 模型文件")
                }
                setStatus(spec.id, DownloadStatus.Ready(directorySize(targetDir)))
            } catch (_: CancellationException) {
                setStatus(spec.id, DownloadStatus.NotInstalled)
            } catch (e: Exception) {
                setStatus(spec.id, DownloadStatus.Failed(e.message ?: "下载或解压失败"))
            } finally {
                activeJobs.remove(spec.id)
            }
        }
        activeJobs[spec.id] = job
    }

    fun downloadMt(spec: MtModelSpec, settings: AppSettings) {
        if (activeJobs.containsKey(spec.id)) return
        val job = scope.launch {
            val partFile = File(mtRootDir, "${spec.fileName}.part")
            val finalFile = mtModelFile(spec)
            try {
                val url = resolveMirrorUrl(spec.downloadUrl, settings)
                downloadFileResumable(spec.id, url, partFile, spec.sizeBytes)
                if (finalFile.exists()) finalFile.delete()
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }
                setStatus(spec.id, DownloadStatus.Ready(finalFile.length()))
            } catch (_: CancellationException) {
                setStatus(spec.id, DownloadStatus.NotInstalled)
            } catch (e: Exception) {
                setStatus(spec.id, DownloadStatus.Failed(e.message ?: "下载失败"))
            } finally {
                activeJobs.remove(spec.id)
            }
        }
        activeJobs[spec.id] = job
    }

    fun cancelDownload(id: String) {
        activeJobs.remove(id)?.cancel()
        setStatus(id, DownloadStatus.NotInstalled)
    }

    fun deleteAsr(spec: AsrModelSpec) {
        cancelDownload(spec.id)
        asrModelDir(spec).deleteRecursively()
        File(asrRootDir, "${spec.archiveFileName}.part").delete()
        File(asrRootDir, spec.archiveFileName).delete()
        setStatus(spec.id, DownloadStatus.NotInstalled)
    }

    fun deleteMt(spec: MtModelSpec) {
        cancelDownload(spec.id)
        mtModelFile(spec).delete()
        File(mtRootDir, "${spec.fileName}.part").delete()
        setStatus(spec.id, DownloadStatus.NotInstalled)
    }

    suspend fun importLocalGguf(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val displayName = resolveDisplayName(uri) ?: "imported-${System.currentTimeMillis()}.gguf"
            val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val finalName = if (safeName.endsWith(".gguf", ignoreCase = true)) safeName else "$safeName.gguf"
            val dest = File(mtRootDir, finalName)
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output ->
                    val buffer = ByteArray(256 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                }
            } ?: throw IllegalStateException("无法读取所选文件")
            if (dest.length() < 10 * 1024 * 1024) {
                dest.delete()
                throw IllegalArgumentException("文件过小，不像有效的 GGUF 模型")
            }
            dest.absolutePath
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }

    private fun downloadFileResumable(
        id: String,
        url: String,
        partFile: File,
        expectedSize: Long,
    ) {
        val existingBytes = if (partFile.exists()) partFile.length() else 0L
        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", "PrismSub-Android/0.1")
        if (existingBytes > 0L) {
            reqBuilder.header("Range", "bytes=$existingBytes-")
        }

        client.newCall(reqBuilder.build()).execute().use { response ->
            if (!response.isSuccessful && response.code != 206) {
                throw IllegalStateException("HTTP ${response.code}：请检查网络或切换镜像源")
            }
            val body = response.body ?: throw IllegalStateException("服务器响应体为空")
            val isResumed = response.code == 206
            val startOffset = if (isResumed) existingBytes else 0L
            val contentLen = body.contentLength()
            val totalBytes = when {
                contentLen > 0 -> startOffset + contentLen
                expectedSize > 0 -> expectedSize
                else -> -1L
            }

            RandomAccessFile(partFile, "rw").use { raf ->
                if (isResumed) {
                    raf.seek(startOffset)
                } else {
                    raf.setLength(0L)
                }

                val buffer = ByteArray(128 * 1024)
                var downloaded = startOffset
                var lastReportTime = System.currentTimeMillis()
                var lastReportBytes = downloaded

                setStatus(id, DownloadStatus.Downloading(downloaded, totalBytes, 0L))

                body.byteStream().use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        raf.write(buffer, 0, read)
                        downloaded += read

                        val now = System.currentTimeMillis()
                        if (now - lastReportTime >= 350L) {
                            val deltaMs = (now - lastReportTime).coerceAtLeast(1L)
                            val speed = ((downloaded - lastReportBytes) * 1000L) / deltaMs
                            setStatus(id, DownloadStatus.Downloading(downloaded, totalBytes, speed))
                            lastReportTime = now
                            lastReportBytes = downloaded
                        }
                    }
                }
            }
        }
    }

    private fun extractTarBz2(archive: File, destRoot: File, onEntry: (String) -> Unit) {
        val canonicalDest = destRoot.canonicalFile
        FileInputStream(archive).use { fis ->
            BufferedInputStream(fis, 64 * 1024).use { bis ->
                BZip2CompressorInputStream(bis).use { bzIn ->
                    TarArchiveInputStream(bzIn).use { tarIn ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val entry = tarIn.nextEntry ?: break
                            val outFile = File(destRoot, entry.name).canonicalFile
                            if (!outFile.path.startsWith(canonicalDest.path + File.separator)) {
                                continue
                            }
                            if (entry.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                outFile.parentFile?.mkdirs()
                                onEntry(outFile.name)
                                FileOutputStream(outFile).use { fos ->
                                    while (true) {
                                        val read = tarIn.read(buffer)
                                        if (read <= 0) break
                                        fos.write(buffer, 0, read)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun directorySize(dir: File): Long =
        dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    private fun setStatus(id: String, status: DownloadStatus) {
        _statuses.update { current -> current + (id to status) }
    }
}
