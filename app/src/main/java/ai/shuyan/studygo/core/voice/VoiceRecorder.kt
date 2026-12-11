package ai.shuyan.studygo.core.voice

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/**
 * 录音（Ogg/Opus，DeepSeek ASR 直接吃这种格式）与 WAV 播放。
 * 全部落缓存目录，用完即删。
 */
class VoiceRecorder(private val context: Context) {

    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var player: MediaPlayer? = null

    fun start(): Boolean = runCatching {
        stopInternal()
        val file = File.createTempFile("sg_rec_", ".ogg", context.cacheDir)
        outputFile = file
        val created = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        created.apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.OGG)
            setAudioEncoder(MediaRecorder.AudioEncoder.OPUS)
            setAudioSamplingRate(16000)
            setAudioChannels(1)
            setOutputFile(file.absolutePath)
            prepare()
            start()
        }
        recorder = created
        true
    }.getOrElse { false }

    fun stop(): ByteArray? = runCatching {
        recorder?.stop()
        recorder?.release()
        recorder = null
        val bytes = outputFile?.readBytes()
        outputFile?.delete()
        outputFile = null
        bytes
    }.getOrElse {
        stopInternal()
        null
    }

    fun playWav(bytes: ByteArray) {
        runCatching {
            player?.release()
            val file = File.createTempFile("sg_tts_", ".wav", context.cacheDir)
            file.writeBytes(bytes)
            player = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener {
                    it.release()
                    file.delete()
                }
                prepare()
                start()
            }
        }
    }

    fun release() {
        stopInternal()
        player?.release()
        player = null
    }

    private fun stopInternal() {
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null
        runCatching { outputFile?.delete() }
        outputFile = null
    }
}
