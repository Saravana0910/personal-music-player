package com.personal.saavnplayer

import com.personal.saavnplayer.data.provider.jiosaavn.SaavnCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

class SaavnCryptoTest {

    private fun encryptTestUrl(plainUrl: String): String {
        val keySpec = SecretKeySpec("38346591".toByteArray(Charsets.UTF_8), "DES")
        val cipher = Cipher.getInstance("DES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, keySpec)
        return Base64.getEncoder().encodeToString(cipher.doFinal(plainUrl.toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun decryptsAndBuildsVariantsWith320Enabled() {
        val plain = "https://aac.saavncdn.com/123/abc_96.mp4"
        val enc = encryptTestUrl(plain)
        val decrypted = SaavnCrypto.decryptMediaUrl(enc)
        assertEquals(plain, decrypted)

        val variants = SaavnCrypto.buildStreamVariants(enc, has320KbpsFlag = true)
        assertEquals(listOf(320, 160, 96, 48, 12), variants.map { it.bitrateKbps })
        assertTrue(variants.first().url.endsWith("_320.mp4"))
        assertTrue(variants.last().url.endsWith("_12.mp4"))
    }

    @Test
    fun omits320WhenFlagIsFalse() {
        val plain = "http://aac.saavncdn.com/456/xyz_96.mp4"
        val enc = encryptTestUrl(plain)
        val variants = SaavnCrypto.buildStreamVariants(enc, has320KbpsFlag = false)
        assertEquals(listOf(160, 96, 48, 12), variants.map { it.bitrateKbps })
        assertTrue(variants.all { it.url.startsWith("https://") })
    }

    @Test
    fun invalidCipherReturnsNullSafely() {
        assertNull(SaavnCrypto.decryptMediaUrl("not-valid-base64!!!"))
        assertNull(SaavnCrypto.decryptMediaUrl(""))
        assertNull(SaavnCrypto.decryptMediaUrl(null))
    }

    @Test
    fun upgradesArtworkSizesToHttps() {
        val (small, large) = SaavnCrypto.buildArtworkPair("http://c.saavncdn.com/789/cover-50x50.jpg")
        assertEquals("https://c.saavncdn.com/789/cover-150x150.jpg", small)
        assertEquals("https://c.saavncdn.com/789/cover-500x500.jpg", large)
    }

    @Test
    fun decodesHtmlEntities() {
        assertEquals("Rock & Roll's \"Best\" <1>", SaavnCrypto.decodeHtmlEntities("Rock &amp; Roll&#039;s &quot;Best&quot; &lt;1&gt;"))
    }
}
