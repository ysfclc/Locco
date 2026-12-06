package com.locco.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SharedDocumentParserTest {
    @Test
    fun preservesTextAndHashesTheExactOriginalBytes() {
        val bytes = "Invoice total: 125 PLN\n".toByteArray(Charsets.UTF_8)
        val result = SharedDocumentParser.parse("invoice.txt", "text/plain; charset=UTF-8", bytes)
        assertEquals("invoice.txt", result.fileName)
        assertEquals("text/plain", result.mimeType)
        assertEquals("Invoice total: 125 PLN", result.text)
        assertEquals("ecd1d4c25130c21d28192de155251329fdf2ec389f65000009bfb3f39a5478e3", result.contentHash)
    }

    @Test
    fun rejectsUnsupportedMimeTypesAndMalformedUtf8() {
        assertThrows(IllegalArgumentException::class.java) {
            SharedDocumentParser.parse("photo.png", "image/png", byteArrayOf(1, 2, 3))
        }
        assertThrows(IllegalArgumentException::class.java) {
            SharedDocumentParser.parse("bad.txt", "text/plain", byteArrayOf(0xC3.toByte(), 0x28))
        }
    }

    @Test
    fun rejectsUnsafeNamesEmptyContentAndOversizedFiles() {
        assertThrows(IllegalArgumentException::class.java) {
            SharedDocumentParser.parse("../secret.txt", "text/plain", "x".toByteArray())
        }
        assertThrows(IllegalArgumentException::class.java) {
            SharedDocumentParser.parse("empty.txt", "text/plain", byteArrayOf())
        }
        assertThrows(IllegalArgumentException::class.java) {
            SharedDocumentParser.parse("large.txt", "text/plain",
                ByteArray(CaptureKernel.MAX_CONTENT_BYTES + 1) { 'x'.code.toByte() })
        }
    }
}
