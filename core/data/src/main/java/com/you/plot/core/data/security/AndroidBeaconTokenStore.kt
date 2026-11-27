package com.you.plot.core.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.you.plot.core.domain.entity.BeaconCredentials
import com.you.plot.core.domain.repos.BeaconTokenStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Encrypts each beacon capability record with an Android Keystore AES-GCM key.
@Singleton
class AndroidBeaconTokenStore @Inject constructor(
    @ApplicationContext context: Context,
) : BeaconTokenStore {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    // Encrypts and writes the credential record for one activity.
    override suspend fun save(activityId: Long, credentials: BeaconCredentials) = withContext(Dispatchers.IO) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, encryptionKey())
        cipher.updateAAD(activityId.toString().toByteArray(Charsets.UTF_8))
        val encrypted = cipher.doFinal(credentials.toBytes())
        val iv = cipher.iv ?: error("Android Keystore did not return an initialization vector.")
        val storedValue = ByteBuffer.allocate(1 + iv.size + encrypted.size)
            .put(iv.size.toByte())
            .put(iv)
            .put(encrypted)
            .array()
        val encoded = Base64.encodeToString(storedValue, Base64.NO_WRAP)
        check(preferences.edit().putString(activityId.toString(), encoded).commit())
    }

    // Loads and decrypts the credential record for one activity.
    override suspend fun get(activityId: Long): BeaconCredentials? = withContext(Dispatchers.IO) {
        val encoded = preferences.getString(activityId.toString(), null) ?: return@withContext null
        val storedValue = Base64.decode(encoded, Base64.NO_WRAP)
        require(storedValue.isNotEmpty()) { "Stored beacon credentials are invalid." }
        val buffer = ByteBuffer.wrap(storedValue)
        val ivLength = buffer.get().toInt() and 0xff
        require(ivLength in MIN_IV_LENGTH..MAX_IV_LENGTH && buffer.remaining() > ivLength) {
            "Stored beacon credentials are invalid."
        }
        val iv = ByteArray(ivLength).also(buffer::get)
        val ciphertext = ByteArray(buffer.remaining()).also(buffer::get)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, encryptionKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(activityId.toString().toByteArray(Charsets.UTF_8))
        decodeCredentials(cipher.doFinal(ciphertext))
    }

    // Deletes credentials and leaves unrelated beacon records intact.
    override suspend fun delete(activityId: Long) = withContext(Dispatchers.IO) {
        check(preferences.edit().remove(activityId.toString()).commit())
    }

    // Gets or generates the non-exportable AES key stored by Android Keystore.
    @Synchronized
    private fun encryptionKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(KEY_SIZE_BITS)
                    .build(),
            )
            generateKey()
        }
    }

    private companion object {
        const val PREFERENCES_NAME = "beacon_tokens"
        const val KEY_ALIAS = "youplot_beacon_credentials"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_SIZE_BITS = 256
        const val GCM_TAG_BITS = 128
        const val MIN_IV_LENGTH = 12
        const val MAX_IV_LENGTH = 16
    }
}

// Encodes the private credential fields into a compact binary record.
private fun BeaconCredentials.toBytes(): ByteArray = ByteArrayOutputStream().use { output ->
    DataOutputStream(output).use { stream ->
        stream.writeUTF(remoteId)
        stream.writeUTF(slug)
        stream.writeUTF(shareUrl)
        stream.writeUTF(publishToken)
        stream.writeLong(expiresAtMillis)
    }
    output.toByteArray()
}

// Decodes a credential record and rejects trailing or incomplete data.
private fun decodeCredentials(bytes: ByteArray): BeaconCredentials =
    DataInputStream(ByteArrayInputStream(bytes)).use { stream ->
        val credentials = BeaconCredentials(
            remoteId = stream.readUTF(),
            slug = stream.readUTF(),
            shareUrl = stream.readUTF(),
            publishToken = stream.readUTF(),
            expiresAtMillis = stream.readLong(),
        )
        require(stream.available() == 0) { "Stored beacon credentials are invalid." }
        credentials
    }
