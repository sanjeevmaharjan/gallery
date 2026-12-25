package com.sanjeevmaharjan.gallery

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Local-only persistence (SharedPreferences): favorite URIs, hidden folder
 * ids, user settings, and the vault PIN verifier (PBKDF2 hash + salt —
 * never the PIN).
 * Nothing here leaves the device.
 */
class GalleryStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("gallery", Context.MODE_PRIVATE)

    var favorites: Set<String>
        get() = prefs.getStringSet(KEY_FAVORITES, emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_FAVORITES, value).apply()

    var hiddenBucketIds: Set<Long>
        get() = (prefs.getStringSet(KEY_HIDDEN, emptySet()) ?: emptySet())
            .mapNotNull { it.toLongOrNull() }.toSet()
        set(value) = prefs.edit()
            .putStringSet(KEY_HIDDEN, value.map { it.toString() }.toSet()).apply()

    /** User settings (see GallerySettings); defaults when unset. */
    var settings: GallerySettings
        get() = GallerySettings.fromMap(
            GallerySettings.ALL_KEYS.associateWith { prefs.getString(it, null) }
        )
        set(value) {
            // The map consent dialog writes through GalleryStore directly
            // (MapScreen gets no settings callback), so GalleryApp's
            // in-memory copy can be stale about the consent choice. Never
            // let a stale copy (consent "not asked") silently undo an
            // answered consent; explicit changes always carry
            // onlineMapConsentAsked = true, and resetSettings() removes
            // the keys outright, so both still work.
            val stored = settings
            val effective = if (
                stored.onlineMapConsentAsked && !value.onlineMapConsentAsked
            ) {
                value.copy(
                    onlineMapTiles = stored.onlineMapTiles,
                    onlineMapConsentAsked = true
                )
            } else value
            val editor = prefs.edit()
            effective.toMap().forEach { (key, v) -> editor.putString(key, v) }
            editor.apply()
        }

    fun resetSettings() {
        val editor = prefs.edit()
        GallerySettings.ALL_KEYS.forEach { editor.remove(it) }
        editor.apply()
    }

    val hasVaultPin: Boolean get() = prefs.contains(KEY_PIN_HASH)

    fun setVaultPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.edit()
            .putString(KEY_PIN_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(
                KEY_PIN_HASH,
                Base64.encodeToString(hashPin(pin, salt), Base64.NO_WRAP)
            )
            .apply()
    }

    fun verifyVaultPin(pin: String): Boolean {
        val salt = prefs.getString(KEY_PIN_SALT, null)?.let {
            Base64.decode(it, Base64.NO_WRAP)
        } ?: return false
        val expected = prefs.getString(KEY_PIN_HASH, null)?.let {
            Base64.decode(it, Base64.NO_WRAP)
        } ?: return false
        return MessageDigest.isEqual(expected, hashPin(pin, salt))
    }

    private fun hashPin(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(spec).encoded
    }

    private companion object {
        const val KEY_FAVORITES = "favorites"
        const val KEY_HIDDEN = "hidden_bucket_ids"
        const val KEY_PIN_SALT = "vault_pin_salt"
        const val KEY_PIN_HASH = "vault_pin_hash"
    }
}
