package com.skyplus.billdesk.data.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Base64
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.skyplus.billdesk.data.local.KitchenPosDatabase
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypted app-private Room database snapshots. Restore preserves the database byte-for-byte. */
class LocalBackupManager(private val context: Context) {
    private val appContext = context.applicationContext
    private val backupDir = File(appContext.filesDir, BACKUP_DIRECTORY).apply { mkdirs() }

    data class BackupInfo(val file: File, val createdAtMillis: Long, val sizeBytes: Long)

    fun listBackups(): List<BackupInfo> = backupDir.listFiles { file -> file.extension == BACKUP_EXTENSION }
        .orEmpty().mapNotNull { file ->
            runCatching {
                val envelope = decrypt(file.readBytes())
                val manifest = readManifest(envelope)
                BackupInfo(file, manifest.getLong("createdAtMillis"), file.length())
            }.getOrNull()
        }.sortedByDescending { it.createdAtMillis }

    /** WAL checkpoint + Room close ensures the main SQLite file contains a consistent snapshot. */
    @Synchronized
    fun createBackup(): BackupInfo {
        val database = KitchenPosDatabase.getInstance(appContext)
        val source = appContext.getDatabasePath(DATABASE_NAME)
        val staging = File(backupDir, "snapshot-${UUID.randomUUID()}.sqlite")
        val archive = File(backupDir, "snapshot-${UUID.randomUUID()}.zip")
        try {
            checkpoint(database.openHelper.writableDatabase)
            KitchenPosDatabase.closeInstanceForMaintenance()
            check(source.isFile) { "Room database file does not exist" }
            source.copyTo(staging, overwrite = true)
            validateSqlite(staging)
            val hash = sha256(staging)
            val createdAt = System.currentTimeMillis()
            val zipBytes = createArchive(staging, JSONObject()
                .put("formatVersion", FORMAT_VERSION)
                .put("databaseName", DATABASE_NAME)
                .put("createdAtMillis", createdAt)
                .put("sha256", hash)
                .put("eventLogAppendOnly", true)
                .put("cancellationPriority", 100))
            archive.writeBytes(zipBytes)
            val encrypted = encrypt(zipBytes)
            val output = File(backupDir, "billdesk-${createdAt}.$BACKUP_EXTENSION")
            FileOutputStream(output).use { it.write(encrypted); it.fd.sync() }
            return BackupInfo(output, createdAt, output.length())
        } finally {
            staging.delete()
            archive.delete()
            // Reopen Room after file operations, including failures, so normal app use resumes.
            KitchenPosDatabase.getInstance(appContext)
        }
    }

    /** Validates authentication, archive checksum, SQLite integrity and cancellation invariants before replacement. */
    @Synchronized
    fun restoreBackup(backup: File): BackupInfo {
        require(backup.canonicalFile.parentFile == backupDir.canonicalFile) { "Backup must be in the app backup directory" }
        require(backup.isFile && backup.length() <= MAX_ENCRYPTED_BACKUP_BYTES) { "Backup file missing or too large" }
        val decryptedZip = decrypt(backup.readBytes())
        val extracted = extractArchive(decryptedZip)
        val tempDb = File(backupDir, "restore-${UUID.randomUUID()}.sqlite")
        try {
            val manifest = extracted.second
            require(manifest.optInt("formatVersion") == FORMAT_VERSION) { "Unsupported backup format" }
            require(manifest.optString("databaseName") == DATABASE_NAME) { "Backup database mismatch" }
            require(manifest.optBoolean("eventLogAppendOnly")) { "Backup event log integrity marker missing" }
            require(manifest.optInt("cancellationPriority") == 100) { "Cancellation priority marker mismatch" }
            extracted.first.copyTo(tempDb, overwrite = true)
            require(sha256(tempDb) == manifest.getString("sha256")) { "Backup checksum mismatch" }
            validateSqlite(tempDb)

            val liveDb = appContext.getDatabasePath(DATABASE_NAME)
            KitchenPosDatabase.closeInstanceForMaintenance()
            deleteSqliteSidecars(liveDb)
            val replacement = File(liveDb.parentFile, "${liveDb.name}.restore")
            tempDb.copyTo(replacement, overwrite = true)
            check(replacement.renameTo(liveDb)) { "Could not atomically install restored database" }
            return BackupInfo(backup, manifest.getLong("createdAtMillis"), backup.length())
        } finally {
            tempDb.delete()
            KitchenPosDatabase.getInstance(appContext)
        }
    }

    private fun checkpoint(db: SupportSQLiteDatabase) {
        db.query("PRAGMA wal_checkpoint(FULL)").use { cursor ->
            if (cursor.moveToFirst()) check(cursor.getInt(0) == 0) { "WAL checkpoint is busy; retry backup" }
        }
    }

    private fun validateSqlite(file: File) {
        val sqlite = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        try {
            sqlite.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                check(cursor.moveToFirst() && cursor.getString(0) == "ok") { "SQLite integrity check failed" }
            }
            sqlite.rawQuery("SELECT eventType, priority FROM event_log WHERE eventType IN ('ORDER_CANCELLED','ITEM_CANCELLED')", null).use { cursor ->
                while (cursor.moveToNext()) check(cursor.getInt(1) == 100) {
                    "Cancellation event must retain priority 100"
                }
            }
        } finally { sqlite.close() }
    }

    private fun createArchive(database: File, manifest: JSONObject): ByteArray = ByteArrayOutputStream().use { bytes ->
        ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(ZipEntry(DATABASE_ENTRY))
            FileInputStream(database).use { it.copyTo(zip) }
            zip.closeEntry()
            zip.putNextEntry(ZipEntry(MANIFEST_ENTRY))
            zip.write(manifest.toString().toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        bytes.toByteArray()
    }

    private fun extractArchive(bytes: ByteArray): Pair<File, JSONObject> {
        val databaseBytes = ByteArrayOutputStream()
        var manifest: JSONObject? = null
        var totalBytes = 0L
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                require(!entry.isDirectory && entry.name in setOf(DATABASE_ENTRY, MANIFEST_ENTRY)) { "Unexpected backup archive entry" }
                val output = if (entry.name == DATABASE_ENTRY) databaseBytes else ByteArrayOutputStream()
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val count = zip.read(buffer)
                    if (count < 0) break
                    totalBytes += count
                    require(totalBytes <= MAX_DATABASE_BYTES + MAX_MANIFEST_BYTES) { "Backup contents too large" }
                    output.write(buffer, 0, count)
                }
                if (entry.name == MANIFEST_ENTRY) manifest = JSONObject(output.toString(Charsets.UTF_8.name()))
                zip.closeEntry()
            }
        }
        val databaseFile = File(backupDir, "restore-extract-${UUID.randomUUID()}.sqlite")
        databaseFile.writeBytes(databaseBytes.toByteArray())
        // Caller deletes extracted file after copying into its own validation temp file.
        val foundManifest = requireNotNull(manifest) { "Backup manifest missing" }
        return databaseFile to foundManifest
    }

    private fun readManifest(zipBytes: ByteArray): JSONObject {
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name == MANIFEST_ENTRY) return JSONObject(zip.readBytes().toString(Charsets.UTF_8))
            }
        }
        error("Backup manifest missing")
    }

    private fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, backupKey())
        val encrypted = cipher.doFinal(plain)
        return MAGIC + byteArrayOf(cipher.iv.size.toByte()) + cipher.iv + encrypted
    }

    private fun decrypt(envelope: ByteArray): ByteArray {
        require(envelope.size > MAGIC.size + 1 + GCM_TAG_BYTES && envelope.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) {
            "Invalid or unsupported backup file"
        }
        val ivLength = envelope[MAGIC.size].toInt() and 0xff
        require(ivLength == GCM_IV_BYTES && envelope.size > MAGIC.size + 1 + ivLength)
        val ivStart = MAGIC.size + 1
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, backupKey(), GCMParameterSpec(128, envelope.copyOfRange(ivStart, ivStart + ivLength)))
        return cipher.doFinal(envelope.copyOfRange(ivStart + ivLength, envelope.size))
    }

    private fun backupKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance("AES", "AndroidKeyStore")
        generator.init(android.security.keystore.KeyGenParameterSpec.Builder(
            KEY_ALIAS, android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT
        ).setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }

    private fun deleteSqliteSidecars(database: File) {
        listOf("-wal", "-shm", "-journal").forEach { suffix -> File(database.parentFile, database.name + suffix).delete() }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) { val count = input.read(buffer); if (count < 0) break; digest.update(buffer, 0, count) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val DATABASE_NAME = "kitchen_pos.db"
        private const val BACKUP_DIRECTORY = "local-backups"
        private const val BACKUP_EXTENSION = "spbackup"
        private const val FORMAT_VERSION = 1
        private const val DATABASE_ENTRY = "kitchen_pos.db"
        private const val MANIFEST_ENTRY = "manifest.json"
        private const val KEY_ALIAS = "skyplus_billdesk_backup_aes_v1"
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BYTES = 16
        private const val MAX_DATABASE_BYTES = 512L * 1024 * 1024
        private const val MAX_MANIFEST_BYTES = 64L * 1024
        private const val MAX_ENCRYPTED_BACKUP_BYTES = MAX_DATABASE_BYTES + 16L * 1024 * 1024
        private val MAGIC = "SPBK1".toByteArray(Charsets.US_ASCII)
    }
}
