package com.locco.app

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/** Text extracted from an explicitly shared document. The original binary is not persisted. */
internal data class SharedDocumentContent(
    val fileName: String,
    val mimeType: String,
    val contentHash: String,
    val text: String
)

internal object SharedDocumentParser {
    private val supportedMimeTypes = setOf(
        "text/plain", "text/markdown", "text/csv", "text/tab-separated-values",
        "text/xml", "application/json", "application/xml"
    )

    fun parse(fileName: String, mimeType: String, bytes: ByteArray): SharedDocumentContent {
        require(bytes.isNotEmpty()) { "The shared document is empty." }
        require(bytes.size <= CaptureKernel.MAX_CONTENT_BYTES) {
            "This document exceeds Locco's 64 KiB text-import limit."
        }
        val normalizedMime = mimeType.substringBefore(';').trim().lowercase()
        require(normalizedMime in supportedMimeTypes) {
            "This file format is not supported yet. Share a UTF-8 text, Markdown, CSV, JSON or XML file."
        }
        require(fileName.isNotBlank() && fileName == fileName.trim()) { "The document filename is unavailable." }
        require(fileName != "." && fileName != ".." && '/' !in fileName && '\\' !in fileName) {
            "The shared document filename is not a safe filename."
        }
        require(fileName.toByteArray(StandardCharsets.UTF_8).size <= 255) {
            "The shared document filename is longer than 255 bytes."
        }
        require(fileName.none(Char::isISOControl)) { "The shared document filename contains control characters." }

        val decoded = try {
            StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (_: CharacterCodingException) {
            throw IllegalArgumentException("This document is not valid UTF-8 text.")
        }
        val text = decoded.trim()
        require(text.isNotEmpty()) { "The shared document contains no readable text." }
        require(text.none { it == '\u0000' || (Character.isISOControl(it) && it != '\n' && it != '\r' && it != '\t') }) {
            "The shared document contains unsupported control characters."
        }
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
        return SharedDocumentContent(fileName, normalizedMime, hash, text)
    }
}

internal object SharedDocumentReader {
    fun read(contentResolver: ContentResolver, uri: Uri, intentMimeType: String?, token: String): SharedCapture =
        runCatching {
            val mimeType = contentResolver.getType(uri) ?: intentMimeType
                ?: throw IllegalArgumentException("Android did not provide this document's MIME type.")
            val fileName = contentResolver.query(
                uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0)?.trim()?.takeIf(String::isNotEmpty) else null
            } ?: "shared-document"
            val bytes = contentResolver.openInputStream(uri)?.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= CaptureKernel.MAX_CONTENT_BYTES) {
                        "This document exceeds Locco's 64 KiB text-import limit."
                    }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            } ?: throw IllegalArgumentException("Android could not open the shared document.")
            val document = SharedDocumentParser.parse(fileName, mimeType, bytes)
            SharedCapture(token, document.text, document.fileName, document = document)
        }.getOrElse { failure ->
            SharedCapture(token, "", null, failure.message ?: "Locco could not read this shared document.")
        }
}
