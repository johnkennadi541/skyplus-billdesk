package com.skyplus.billdesk.data.db

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Holds the database passphrase, wrapped by an Android Keystore key.
 *
 * Why a passphrase at all, when SQLCipher could take a password the user types?
 * Because the till must open without asking anyone anything. So the passphrase is
 * generated once, random, 32 bytes, and stored **wrapped** — only the wrapped
 * bytes are on disk; the key that unwraps them lives in the Keystore and never
 * leaves the device.
 *
 * What that protects against: copying the database file off the phone, and a
 * backup of the app's data directory. What it does not protect against: a rooted
 * device or a running process — nothing on the device can.
 *
 * The Keystore key is not bound to user authentication on purpose: a till that
 * demands a fingerprint before it can read yesterday's bills is a till that stops
 * a dinner service. The app lock is a separate, visible gate.
 */
class DatabasePassphraseProvider(private val context: Context) {

  private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

  /** Returns the existing passphrase bytes, generating and storing one on first use. */
  fun passphrase(): ByteArray {
    val stored = prefs.getString(KEY_WRAPPED, null)
    if (stored != null) {
      return unwrap(Base64.decode(stored, Base64.NO_WRAP))
    }
    val fresh = ByteArray(PASSPHRASE_BYTES).also { java.security.SecureRandom().nextBytes(it) }
    prefs.edit().putString(KEY_WRAPPED, Base64.encodeToString(wrap(fresh), Base64.NO_WRAP)).apply()
    return fresh
  }

  private fun keyStore(): KeyStore =
    KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

  private fun orCreateKey(): SecretKey {
    val store = keyStore()
    (store.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }

    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
    generator.init(
      KeyGenParameterSpec.Builder(
        KEY_ALIAS,
        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
      )
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .build(),
    )
    return generator.generateKey()
  }

  private fun wrap(plain: ByteArray): ByteArray {
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, orCreateKey())
    val iv = cipher.iv
    val cipherText = cipher.doFinal(plain)
    return byteArrayOf(iv.size.toByte()) + iv + cipherText
  }

  private fun unwrap(wrapped: ByteArray): ByteArray {
    val ivLength = wrapped[0].toInt()
    val iv = wrapped.copyOfRange(1, 1 + ivLength)
    val cipherText = wrapped.copyOfRange(1 + ivLength, wrapped.size)
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.DECRYPT_MODE, orCreateKey(), GCMParameterSpec(TAG_BITS, iv))
    return cipher.doFinal(cipherText)
  }

  private companion object {
    const val ANDROID_KEYSTORE = "AndroidKeyStore"
    const val KEY_ALIAS = "skyplus_billdesk_db_key"
    const val TRANSFORMATION = "AES/GCM/NoPadding"
    const val TAG_BITS = 128
    const val PASSPHRASE_BYTES = 32
    const val PREFS = "skyplus_billdesk_db"
    const val KEY_WRAPPED = "wrapped_passphrase"
  }
}
