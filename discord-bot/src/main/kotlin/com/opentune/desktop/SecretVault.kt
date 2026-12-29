package com.opentune.desktop

import java.io.File

object SecretVault {
    fun read(file: File): String? = if (file.isFile) runCatching { file.readText() }.getOrNull() else null

    fun write(file: File, text: String) {
        file.parentFile?.mkdirs()
        file.writeText(text)
    }
}
