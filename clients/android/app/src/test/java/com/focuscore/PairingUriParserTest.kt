package com.focuscore

import com.focuscore.data.PairingParseResult
import com.focuscore.data.PairingPayload
import com.focuscore.data.PairingUriParser
import com.focuscore.ui.QrCodeDecoder
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingUriParserTest {

    @Test
    fun parsesValidV1PayloadWithPercentEncodedFields() {
        val raw = "focuscore://pair?v=1&url=http%3A%2F%2F192.168.1.42%3A5123&token=0123456789abcdef0123456789abcdef"
        val result = PairingUriParser.parse(raw)
        assertEquals(
            PairingParseResult.Success(
                PairingPayload(
                    serverUrl = "http://192.168.1.42:5123",
                    token = "0123456789abcdef0123456789abcdef",
                )
            ),
            result,
        )
    }

    @Test
    fun parsesValidPayloadWhenVersionIsAbsentAndTrimsTrailingSlash() {
        val raw = "focuscore://pair?url=https%3A%2F%2Ffocus.tailnet.ts.net%2F&token=token%2Bwith%2Fspecial%3Dchars123"
        val result = PairingUriParser.parse(raw)
        assertEquals(
            PairingParseResult.Success(
                PairingPayload(
                    serverUrl = "https://focus.tailnet.ts.net",
                    token = "token+with/special=chars123",
                )
            ),
            result,
        )
    }

    @Test
    fun acceptsPathBasedPairTarget() {
        val raw = "focuscore:///pair?v=1&url=http%3A%2F%2F10.0.0.5%3A5123&token=abcdef0123456789"
        val result = PairingUriParser.parse(raw)
        assertEquals(
            PairingParseResult.Success(
                PairingPayload(
                    serverUrl = "http://10.0.0.5:5123",
                    token = "abcdef0123456789",
                )
            ),
            result,
        )
    }

    @Test
    fun rejectsWrongSchemeAndWrongAction() {
        val wrongScheme = PairingUriParser.parse("https://example.com/pair?v=1&url=http%3A%2F%2F1.2.3.4%3A5123&token=0123456789abcdef")
        assertTrue(wrongScheme is PairingParseResult.Error)
        assertTrue((wrongScheme as PairingParseResult.Error).message.contains("focuscore://pair"))

        val wrongHost = PairingUriParser.parse("focuscore://sync?v=1&url=http%3A%2F%2F1.2.3.4%3A5123&token=0123456789abcdef")
        assertTrue(wrongHost is PairingParseResult.Error)

        val extraPath = PairingUriParser.parse("focuscore://pair/extra?v=1&url=http%3A%2F%2F1.2.3.4%3A5123&token=0123456789abcdef")
        assertTrue(extraPath is PairingParseResult.Error)
    }

    @Test
    fun rejectsMalformedPayloadsAndBadPercentEncoding() {
        for (bad in listOf(
            null,
            "",
            "   ",
            "not a uri at all",
            "focuscore:pair?v=1&url=http://1.2.3.4:5123&token=0123456789abcdef",
            "focuscore://pair?v=1&url=http%ZZ&token=0123456789abcdef",
            "focuscore://pair?v=2&url=http%3A%2F%2F1.2.3.4%3A5123&token=0123456789abcdef",
            "focuscore://pair?v=&url=http%3A%2F%2F1.2.3.4%3A5123&token=0123456789abcdef",
        )) {
            val res = PairingUriParser.parse(bad)
            assertTrue("Expected error for $bad, got $res", res is PairingParseResult.Error)
        }
    }

    @Test
    fun rejectsMissingOrInvalidUrlAndTokenFields() {
        val missingQuery = PairingUriParser.parse("focuscore://pair")
        assertTrue(missingQuery is PairingParseResult.Error)

        val missingUrl = PairingUriParser.parse("focuscore://pair?v=1&token=0123456789abcdef")
        assertTrue(missingUrl is PairingParseResult.Error)
        assertTrue((missingUrl as PairingParseResult.Error).message.contains("server URL"))

        val ftpUrl = PairingUriParser.parse("focuscore://pair?v=1&url=ftp%3A%2F%2F192.168.1.2%3A5123&token=0123456789abcdef")
        assertTrue(ftpUrl is PairingParseResult.Error)
        assertTrue((ftpUrl as PairingParseResult.Error).message.contains("http:// or https://"))

        val emptyHostUrl = PairingUriParser.parse("focuscore://pair?v=1&url=http%3A%2F%2F&token=0123456789abcdef")
        assertTrue(emptyHostUrl is PairingParseResult.Error)

        val missingToken = PairingUriParser.parse("focuscore://pair?v=1&url=http%3A%2F%2F192.168.1.2%3A5123")
        assertTrue(missingToken is PairingParseResult.Error)
        assertTrue((missingToken as PairingParseResult.Error).message.contains("auth token"))

        val shortToken = PairingUriParser.parse("focuscore://pair?v=1&url=http%3A%2F%2F192.168.1.2%3A5123&token=short123")
        assertTrue(shortToken is PairingParseResult.Error)
        assertTrue((shortToken as PairingParseResult.Error).message.contains("at least 16"))

        val whitespaceToken = PairingUriParser.parse("focuscore://pair?v=1&url=http%3A%2F%2F192.168.1.2%3A5123&token=01234567%2089abcdef")
        assertTrue(whitespaceToken is PairingParseResult.Error)
    }

    @Test
    fun decodesNormalAndInvertedQrLuminanceBitmaps() {
        val payload = "focuscore://pair?v=1&url=http%3A%2F%2F192.168.1.42%3A5123&token=0123456789abcdef0123456789abcdef"
        val size = 256
        val matrix = QRCodeWriter().encode(
            payload,
            BarcodeFormat.QR_CODE,
            size,
            size,
            mapOf(EncodeHintType.MARGIN to 4),
        )

        val normalY = ByteArray(size * size)
        val invertedY = ByteArray(size * size)
        for (y in 0 until size) {
            for (x in 0 until size) {
                val black = matrix.get(x, y)
                normalY[y * size + x] = if (black) 16.toByte() else 240.toByte()
                invertedY[y * size + x] = if (black) 240.toByte() else 16.toByte()
            }
        }

        val decodedNormal = QrCodeDecoder.decodeLuminance(normalY, size, size)
        assertEquals(payload, decodedNormal)
        assertTrue(PairingUriParser.parse(decodedNormal) is PairingParseResult.Success)

        val decodedInverted = QrCodeDecoder.decodeLuminance(invertedY, size, size)
        assertEquals(payload, decodedInverted)
        assertTrue(PairingUriParser.parse(decodedInverted) is PairingParseResult.Success)
    }
}
