package com.sanjeevmaharjan.gallery

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** One item stored in the private vault. */
data class VaultEntry(
    val id: String,
    val name: String,
    val mimeType: String,
    val isVideo: Boolean,
    val addedMillis: Long
)

/**
 * Private vault: copies of photos/videos encrypted with AES-256-GCM.
 * The key lives in the AndroidKeyStore (hardware-backed where available)
 * and never leaves it; each file is `iv (12 bytes) || ciphertext` in
 * app-private storage. The metadata index is encrypted the same way.
 * Access is gated by the PIN in [GalleryStore]. This is real encryption,
 * but note the PIN only gates the UI — the KeyStore key is what protects
 * the bytes at rest (biometric-bound keys are a possible future step).
 */
class Vault(context: Context) {
    private val dir = File(context.applicationContext.filesDir, "vault")
        .apply { mkdirs() }
    private val appContext = context.applicationContext

    fun entries(): List<VaultEntry> {
        val index = File(dir, INDEX_FILE)
        if (!index.exists()) return emptyList()
        val plain = runCatching { decrypt(index.readBytes()) }.getOrNull()
            ?: return emptyList()
        return plain.decodeToString().lines()
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val parts = line.split('\t')
                if (parts.size < 5) null else VaultEntry(
                    id = parts[0],
                    name = parts[1],
                    mimeType = parts[2],
                    isVideo = parts[3] == "1",
                    addedMillis = parts[4].toLongOrNull() ?: 0L
                )
            }
            .sortedByDescending { it.addedMillis }
    }

    /** Encrypt a copy of [item] into the vault. Original is untouched here;
     *  the caller asks the user to trash it afterwards. */
    fun add(item: MediaItem): Boolean {
        val bytes = runCatching {
            appContext.contentResolver.openInputStream(item.uri)?.use { it.readBytes() }
        }.getOrNull() ?: return false
        val id = UUID.randomUUID().toString()
        val ok = runCatching {
            File(dir, "$id.enc").writeBytes(encrypt(bytes))
            true
        }.getOrDefault(false)
        if (!ok) return false
        val entry = VaultEntry(
            id = id,
            // Tabs/newlines would break the index format.
            name = item.name.replace('\t', ' ').replace('\n', ' '),
            mimeType = item.mimeType,
            isVideo = item.isVideo,
            addedMillis = System.currentTimeMillis()
        )
        saveIndex(entries() + entry)
        return true
    }

    fun readBytes(entry: VaultEntry): ByteArray? = runCatching {
        decrypt(File(dir, "${entry.id}.enc").readBytes())
    }.getOrNull()

    fun remove(entry: VaultEntry) {
        runCatching { File(dir, "${entry.id}.enc").delete() }
        saveIndex(entries().filter { it.id != entry.id })
    }

    private fun saveIndex(entries: List<VaultEntry>) {
        val text = entries.joinToString("\n") { e ->
            listOf(
                e.id, e.name, e.mimeType,
                if (e.isVideo) "1" else "0", e.addedMillis.toString()
            ).joinToString("\t")
        }
        runCatching {
            File(dir, INDEX_FILE).writeBytes(encrypt(text.encodeToByteArray()))
        }
    }

    private fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        return cipher.iv + cipher.doFinal(plain)
    }

    private fun decrypt(blob: ByteArray): ByteArray {
        require(blob.size > IV_BYTES) { "vault blob too short" }
        val iv = blob.copyOfRange(0, IV_BYTES)
        val cipherText = blob.copyOfRange(IV_BYTES, blob.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv)
        )
        return cipher.doFinal(cipherText)
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)
            ?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore"
        )
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val KEY_ALIAS = "gallery_vault_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val INDEX_FILE = "index.enc"
    }
}
