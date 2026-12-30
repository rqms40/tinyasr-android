package com.tinyasr.lab.engine

object TinyAsrNative {
    init {
        System.loadLibrary("tinyasr_jni")
    }

    external fun nativeVersion(): Int
    external fun nativePinToBigCores(): Int

    // ASR Models
    external fun nativeLoadModelsFile(asrPath: String, vadPath: String): Long
    external fun nativeSetParaFile(handle: Long, paraPath: String?): Boolean
    external fun nativeSetThreads(handle: Long, threads: Int)
    external fun nativeChunkMs(handle: Long): Int
    external fun nativeModelLangs(handle: Long): Array<String>
    external fun nativeFreeModels(handle: Long)

    // Live Streaming Session
    external fun nativeSessionNew(modelHandle: Long, lang: String, beam: Int, lowCpu: Boolean): Long
    external fun nativeSessionSetContext(
        sessionHandle: Long,
        title: String?,
        description: String?,
        caption: String?,
        score: Float
    )
    external fun nativeSessionPush(sessionHandle: Long, pcm: FloatArray, length: Int): String
    external fun nativeSessionFinish(sessionHandle: Long): String
    external fun nativeSessionLang(sessionHandle: Long): String
    external fun nativeSessionFree(sessionHandle: Long)

    // Offline File Transcription
    external fun nativeFileNew(modelHandle: Long, lang: String, beam: Int): Long
    external fun nativeFileSetContext(
        fileHandle: Long,
        title: String?,
        description: String?,
        caption: String?,
        score: Float
    )
    external fun nativeFilePush(fileHandle: Long, pcm: FloatArray, offset: Int, length: Int)
    external fun nativeFileFinish(fileHandle: Long)
    external fun nativeFileNext(fileHandle: Long): String?
    external fun nativeFileProgress(fileHandle: Long): Float
    external fun nativeFilePosition(fileHandle: Long): Float
    external fun nativeFileFree(fileHandle: Long)

    // TinyLID Spoken Language Identification
    external fun nativeLidLoadFile(lidPath: String, vadPath: String?): Long
    external fun nativeLidSetThreads(handle: Long, threads: Int)
    external fun nativeLidLanguages(handle: Long): Array<String>
    external fun nativeLidExtractSpeech(handle: Long, pcm: FloatArray): FloatArray
    external fun nativeLidPredict(
        handle: Long,
        pcm: FloatArray,
        sampleRate: Int,
        exact: Boolean,
        restrictLangs: String?
    ): FloatArray
    external fun nativeLidDetect(handle: Long, pcm: FloatArray, candidates: String?): String?
    external fun nativeLidFree(handle: Long)
}
