package com.voidmsg.di

import android.content.Context
import com.voidmsg.core.database.VoidDatabase
import com.voidmsg.core.database.dao.ChatDao
import com.voidmsg.core.database.dao.ChatPeerDao
import com.voidmsg.core.database.dao.DeviceConfigDao
import com.voidmsg.core.database.dao.MessageDao
import com.voidmsg.core.database.dao.PendingCommandDao
import com.voidmsg.core.keystore.KeystoreManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Room + SQLCipher database and DAOs (architecture 09 DatabaseModule). */
@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun voidDatabase(
        @ApplicationContext context: Context,
        keystore: KeystoreManager,
    ): VoidDatabase {
        // Passphrase is wiped by SupportOpenHelperFactory after the first open.
        val passphrase = keystore.getOrCreateDbPassphrase()
        return VoidDatabase.create(context, passphrase)
    }

    @Provides fun deviceConfigDao(db: VoidDatabase): DeviceConfigDao = db.deviceConfigDao()
    @Provides fun chatDao(db: VoidDatabase): ChatDao = db.chatDao()
    @Provides fun chatPeerDao(db: VoidDatabase): ChatPeerDao = db.chatPeerDao()
    @Provides fun messageDao(db: VoidDatabase): MessageDao = db.messageDao()
    @Provides fun pendingCommandDao(db: VoidDatabase): PendingCommandDao = db.pendingCommandDao()
}
