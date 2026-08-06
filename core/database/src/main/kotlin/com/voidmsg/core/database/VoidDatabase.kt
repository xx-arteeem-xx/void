package com.voidmsg.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.voidmsg.core.database.dao.ChatDao
import com.voidmsg.core.database.dao.ChatPeerDao
import com.voidmsg.core.database.dao.DeviceConfigDao
import com.voidmsg.core.database.dao.MessageDao
import com.voidmsg.core.database.dao.PendingCommandDao
import com.voidmsg.core.database.entity.ChatEntity
import com.voidmsg.core.database.entity.ChatPeerEntity
import com.voidmsg.core.database.entity.DeviceConfigEntity
import com.voidmsg.core.database.entity.MessageEntity
import com.voidmsg.core.database.entity.PendingCommandEntity
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        DeviceConfigEntity::class,
        ChatEntity::class,
        ChatPeerEntity::class,
        MessageEntity::class,
        PendingCommandEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class VoidDatabase : RoomDatabase() {
    abstract fun deviceConfigDao(): DeviceConfigDao
    abstract fun chatDao(): ChatDao
    abstract fun chatPeerDao(): ChatPeerDao
    abstract fun messageDao(): MessageDao
    abstract fun pendingCommandDao(): PendingCommandDao

    companion object {
        private const val DB_NAME = "void.db"

        /** v1→v2: unread-message counter per chat (chat-list badge). */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chats ADD COLUMN unread_count INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * Open the SQLCipher-encrypted database. [passphrase] comes from the
         * Keystore (KeystoreManager). SupportOpenHelperFactory zeroes the passphrase
         * after the first open (clearPassphrase = true by default). secure_delete is
         * enabled so DELETEs overwrite pages (05 §VACUUM). No destructive migration.
         */
        fun create(context: Context, passphrase: ByteArray): VoidDatabase {
            System.loadLibrary("sqlcipher")
            val factory = SupportOpenHelperFactory(passphrase)
            return Room.databaseBuilder(context, VoidDatabase::class.java, DB_NAME)
                .openHelperFactory(factory)
                .addMigrations(MIGRATION_1_2)
                .addCallback(object : Callback() {
                    override fun onOpen(db: SupportSQLiteDatabase) {
                        // net.zetetic:sqlcipher-android rejects execSQL for any PRAGMA
                        // that returns a result row (secure_delete, journal_mode) — use query.
                        db.execSQL("PRAGMA foreign_keys = ON")
                        db.query("PRAGMA secure_delete = ON").close()
                        db.query("PRAGMA journal_mode = WAL").close()
                    }
                })
                .build()
        }
    }
}
