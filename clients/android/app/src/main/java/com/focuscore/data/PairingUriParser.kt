package com.focuscore.data

import java.net.URI
import java.net.URLDecoder
import java.util.Locale

data class PairingPayload(
    val serverUrl: String,
    val token: String,
)

sealed interface PairingParseResult {
    data class Success(val payload: PairingPayload) : PairingParseResult
    data class Error(val message: String) : PairingParseResult
}

object PairingUriParser {
    const val SCHEME = "focuscore"
    const val ACTION = "pair"
    const val SUPPORTED_VERSION = "1"
    const val MIN_TOKEN_LENGTH = 16

    fun parse(raw: String?): PairingParseResult {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) {
            return PairingParseResult.Error("Pairing QR code is empty.")
        }

        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return PairingParseResult.Error("Not a valid FocusCore pairing link.")
        }

        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != SCHEME) {
            return PairingParseResult.Error("Not a FocusCore QR code (expected focuscore://pair link).")
        }

        if (uri.isOpaque) {
            return PairingParseResult.Error("Malformed FocusCore pairing link (expected focuscore://pair).")
        }

        val host = uri.host?.lowercase(Locale.ROOT)
        val path = uri.path?.trim('/')?.lowercase(Locale.ROOT).orEmpty()
        val validTarget = (host == ACTION && path.isEmpty()) || (host.isNullOrEmpty() && path == ACTION)
        if (!validTarget) {
            return PairingParseResult.Error("Unsupported FocusCore link action (expected focuscore://pair).")
        }

        val rawQuery = uri.rawQuery
        if (rawQuery.isNullOrBlank()) {
            return PairingParseResult.Error("Pairing link is missing server URL and auth token.")
        }

        val params = linkedMapOf<String, String>()
        for (entry in rawQuery.split('&')) {
            if (entry.isEmpty()) continue
            val eq = entry.indexOf('=')
            val rawKey = if (eq >= 0) entry.substring(0, eq) else entry
            val rawVal = if (eq >= 0) entry.substring(eq + 1) else ""
            val key = try {
                URLDecoder.decode(rawKey, "UTF-8")
            } catch (_: IllegalArgumentException) {
                return PairingParseResult.Error("Pairing link contains malformed percent-encoding.")
            }
            val value = try {
                URLDecoder.decode(rawVal, "UTF-8")
            } catch (_: IllegalArgumentException) {
                return PairingParseResult.Error("Pairing link contains malformed percent-encoding.")
            }
            if (key.isNotEmpty() && !params.containsKey(key)) {
                params[key] = value
            }
        }

        if (params.containsKey("v")) {
            val version = params["v"]?.trim().orEmpty()
            if (version != SUPPORTED_VERSION) {
                return PairingParseResult.Error("Unsupported pairing version \"$version\" (expected v=1).")
            }
        }

        val rawUrl = params["url"]?.trim().orEmpty()
        if (rawUrl.isEmpty()) {
            return PairingParseResult.Error("Pairing link is missing the server URL.")
        }
        val lowerUrl = rawUrl.lowercase(Locale.ROOT)
        if (!lowerUrl.startsWith("http://") && !lowerUrl.startsWith("https://")) {
            return PairingParseResult.Error("Server URL must start with http:// or https://.")
        }

        val parsedServer = try {
            URI(rawUrl)
        } catch (_: Exception) {
            return PairingParseResult.Error("Server URL in pairing link is malformed.")
        }
        if (parsedServer.host.isNullOrBlank()) {
            return PairingParseResult.Error("Server URL in pairing link is missing a hostname.")
        }

        val normalizedUrl = when {
            lowerUrl.startsWith("http://") -> "http://" + rawUrl.substring(7)
            else -> "https://" + rawUrl.substring(8)
        }.trimEnd('/')

        val token = params["token"]?.trim().orEmpty()
        if (token.isEmpty()) {
            return PairingParseResult.Error("Pairing link is missing the auth token.")
        }
        if (token.length < MIN_TOKEN_LENGTH) {
            return PairingParseResult.Error(
                "Auth token in pairing link is too short (must be at least $MIN_TOKEN_LENGTH characters)."
            )
        }
        if (token.any { it.isWhitespace() || it.isISOControl() }) {
            return PairingParseResult.Error("Auth token in pairing link contains invalid whitespace.")
        }

        return PairingParseResult.Success(
            PairingPayload(
                serverUrl = normalizedUrl,
                token = token,
            )
        )
    }
}
