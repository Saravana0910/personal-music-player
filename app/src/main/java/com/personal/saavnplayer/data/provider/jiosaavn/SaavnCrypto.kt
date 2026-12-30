package com.personal.saavnplayer.data.provider.jiosaavn

import com.personal.saavnplayer.domain.model.StreamVariant
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-JVM helpers ported from upstream `link.helper.ts` conventions:
 * - DES/ECB/PKCS5Padding decryption using JioSaavn's standard 8-byte key `38346591`
 * - Stream variant URL derivation across 12/48/96/160/320 kbps
 * - Artwork URL HTTPS upgrade (`50x50` / `150x150` / `500x500`)
 * - Fast HTML entity decoding without Android framework dependencies
 */
object SaavnCrypto {
    private const val DES_KEY = "38346591"
    private val QUALITY_REGEX = Regex("_(12|48|96|160|320)(\\.[a-zA-Z0-9]+)")
    private val IMAGE_SIZE_REGEX = Regex("(50x50|150x150|500x500)")

    private val BITRATES = listOf(
        12 to "12 kbps",
        48 to "48 kbps",
        96 to "96 kbps",
        160 to "160 kbps",
        320 to "320 kbps"
    )

    fun decryptMediaUrl(encryptedBase64: String?): String? {
        val cleaned = encryptedBase64?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching {
            val keySpec = SecretKeySpec(DES_KEY.toByteArray(Charsets.UTF_8), "DES")
            val cipher = Cipher.getInstance("DES/ECB/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, keySpec)
            val decoded = Base64.getDecoder().decode(cleaned)
            val decrypted = String(cipher.doFinal(decoded), Charsets.UTF_8).trim()
            ensureHttps(decrypted)?.takeIf { it.startsWith("https://") }
        }.getOrNull()
    }

    /**
     * Generates candidate stream variants from a decrypted media URL.
     * Note: A derived 320 kbps URL is NOT guaranteed available unless the upstream
     * file exists; callers must support fallback down to 160 / 96 / 48 kbps on HTTP error.
     */
    fun buildStreamVariants(
        encryptedMediaUrl: String?,
        has320KbpsFlag: Boolean
    ): List<StreamVariant> {
        val decrypted = decryptMediaUrl(encryptedMediaUrl) ?: return emptyList()
        val match = QUALITY_REGEX.find(decrypted)
            ?: return listOf(StreamVariant(qualityLabel = "Standard", bitrateKbps = 96, url = decrypted))

        val extension = match.groupValues[2]
        return BITRATES
            .filter { (kbps, _) -> kbps < 320 || has320KbpsFlag }
            .map { (kbps, label) ->
                val url = decrypted.replaceRange(match.range, "_${kbps}${extension}")
                StreamVariant(qualityLabel = label, bitrateKbps = kbps, url = url)
            }
            .sortedByDescending { it.bitrateKbps }
    }

    fun buildArtworkPair(rawUrl: String?): Pair<String?, String?> {
        val https = ensureHttps(rawUrl) ?: return null to null
        val small = if (IMAGE_SIZE_REGEX.containsMatchIn(https)) {
            IMAGE_SIZE_REGEX.replace(https, "150x150")
        } else https
        val large = if (IMAGE_SIZE_REGEX.containsMatchIn(https)) {
            IMAGE_SIZE_REGEX.replace(https, "500x500")
        } else https
        return small to large
    }

    fun ensureHttps(url: String?): String? {
        val cleaned = url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return when {
            cleaned.startsWith("https://") -> cleaned
            cleaned.startsWith("http://") -> "https://" + cleaned.removePrefix("http://")
            cleaned.startsWith("//") -> "https:$cleaned"
            else -> cleaned
        }
    }

    fun decodeHtmlEntities(input: String?): String {
        if (input.isNullOrEmpty()) return ""
        return input
            .replace("&quot;", "\"")
            .replace("&amp;", "&")
            .replace("&#039;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&#x27;", "'")
            .replace("&#34;", "\"")
            .replace("&#38;", "&")
            .trim()
    }
}
