package com.voidmsg.di

import com.voidmsg.core.common.DefaultDispatcherProvider
import com.voidmsg.core.common.DispatcherProvider
import com.voidmsg.core.domain.repository.ChatRepository
import com.voidmsg.core.domain.repository.ConnectionRepository
import com.voidmsg.core.domain.repository.MessageRepository
import com.voidmsg.core.domain.repository.SessionRepository
import com.voidmsg.core.domain.repository.SettingsRepository
import com.voidmsg.core.domain.repository.NetworkRepository
import com.voidmsg.core.data.network.NetworkRepositoryImpl
import com.voidmsg.core.domain.repository.TorRepository
import com.voidmsg.core.data.repository.ChatRepositoryImpl
import com.voidmsg.core.data.repository.ConnectionRepositoryImpl
import com.voidmsg.core.data.repository.MessageRepositoryImpl
import com.voidmsg.core.data.repository.SessionRepositoryImpl
import com.voidmsg.core.data.repository.SettingsRepositoryImpl
import com.voidmsg.core.data.repository.TorRepositoryImpl
import com.voidmsg.core.data.network.HsKeyStoreImpl
import com.voidmsg.core.tor.HsKeyStore
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.security.SecureRandom
import javax.inject.Singleton

/** Provides base singletons (architecture 09 AppModule + CryptoModule). */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun secureRandom(): SecureRandom = SecureRandom()
}

/**
 * Interface↔implementation bindings (architecture 09 RepositoryModule + DispatcherProvider).
 * This is the only place `app` connects domain interfaces to core:data impls (D3);
 * declaring these forces Hilt to validate every repository's full dependency chain.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class BindingsModule {
    @Binds
    @Singleton
    abstract fun dispatcherProvider(impl: DefaultDispatcherProvider): DispatcherProvider

    @Binds
    @Singleton
    abstract fun sessionRepository(impl: SessionRepositoryImpl): SessionRepository

    @Binds
    @Singleton
    abstract fun chatRepository(impl: ChatRepositoryImpl): ChatRepository

    @Binds
    @Singleton
    abstract fun messageRepository(impl: MessageRepositoryImpl): MessageRepository

    @Binds
    @Singleton
    abstract fun connectionRepository(impl: ConnectionRepositoryImpl): ConnectionRepository

    @Binds
    @Singleton
    abstract fun torRepository(impl: TorRepositoryImpl): TorRepository

    @Binds
    @Singleton
    abstract fun settingsRepository(impl: SettingsRepositoryImpl): SettingsRepository

    @Binds
    @Singleton
    abstract fun hsKeyStore(impl: HsKeyStoreImpl): HsKeyStore

    @Binds
    @Singleton
    abstract fun networkRepository(impl: NetworkRepositoryImpl): NetworkRepository
}
