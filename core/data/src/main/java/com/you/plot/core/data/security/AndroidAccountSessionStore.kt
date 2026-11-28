package com.you.plot.core.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.you.plot.core.domain.entity.AccountProfile
import com.you.plot.core.domain.entity.AccountSession
import com.you.plot.core.domain.repos.AccountSessionStore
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

// Encrypts the Supabase account session using an Android Keystore AES-GCM key.
@Singleton
class AndroidAccountSessionStore @Inject constructor(
    @ApplicationContext context: Context,
) : AccountSessionStore {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    init {
        context.getSharedPreferences(LEGACY_BEACON_PREFERENCES, Context.MODE_PRIVATE)
            .edit().clear().apply()
    }

    override suspend fun get(): AccountSession? = withContext(Dispatchers.IO) {
        val encoded = preferences.getString(SESSION_KEY, null) ?: return@withContext null
        val stored = Base64.decode(encoded, Base64.NO_WRAP)
        val buffer = ByteBuffer.wrap(stored)
        val ivSize = buffer.get().toInt() and 0xff
        require(ivSize in MIN_IV_SIZE..MAX_IV_SIZE && buffer.remaining() > ivSize)
        val iv = ByteArray(ivSize).also(buffer::get)
        val encrypted = ByteArray(buffer.remaining()).also(buffer::get)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, encryptionKey(), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(SESSION_KEY.toByteArray(Charsets.UTF_8))
        decodeSession(cipher.doFinal(encrypted))
    }

    override suspend fun save(session: AccountSession) = withContext(Dispatchers.IO) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, encryptionKey())
        cipher.updateAAD(SESSION_KEY.toByteArray(Charsets.UTF_8))
        val encrypted = cipher.doFinal(session.toBytes())
        val iv = cipher.iv ?: error("Android Keystore did not return an initialization vector.")
        val encoded = Base64.encodeToString(
            ByteBuffer.allocate(1 + iv.size + encrypted.size).put(iv.size.toByte()).put(iv)
                .put(encrypted).array(),
            Base64.NO_WRAP,
        )
        check(preferences.edit().putString(SESSION_KEY, encoded).commit())
    }

    override suspend fun clear() = withContext(Dispatchers.IO) {
        check(preferences.edit().remove(SESSION_KEY).commit())
    }

    @Synchronized
    private fun encryptionKey(): SecretKey {
        val store = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(KEY_SIZE_BITS)
                    .build(),
            )
            generateKey()
        }
    }

    private companion object {
        const val PREFERENCES_NAME = "account_session"
        const val SESSION_KEY = "encrypted_session"
        const val LEGACY_BEACON_PREFERENCES = "beacon_tokens"
        const val KEY_ALIAS = "youplot_account_session"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_SIZE_BITS = 256
        const val TAG_BITS = 128
        const val MIN_IV_SIZE = 12
        const val MAX_IV_SIZE = 16
    }
}

private fun AccountSession.toBytes(): ByteArray = ByteArrayOutputStream().use { output ->
    DataOutputStream(output).use { stream ->
        stream.writeUTF(accessToken)
        stream.writeUTF(refreshToken)
        stream.writeLong(expiresAtMillis)
        stream.writeUTF(profile.userId)
        stream.writeUTF(profile.email)
        stream.writeUTF(profile.displayName)
    }
    output.toByteArray()
}

private fun decodeSession(bytes: ByteArray): AccountSession = DataInputStream(ByteArrayInputStream(bytes)).use { stream ->
    AccountSession(
        accessToken = stream.readUTF(),
        refreshToken = stream.readUTF(),
        expiresAtMillis = stream.readLong(),
        profile = AccountProfile(stream.readUTF(), stream.readUTF(), stream.readUTF()),
    ).also { require(stream.available() == 0) }
}
