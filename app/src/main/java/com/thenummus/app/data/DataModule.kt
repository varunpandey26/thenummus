package com.thenummus.app.data

import android.content.Context
import com.thenummus.app.data.ai.AiRepository
import com.thenummus.app.data.ai.HttpGeminiApi
import com.thenummus.app.data.ai.KeystoreCipher
import com.thenummus.app.data.json.JsonFileStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import java.io.File
import java.time.Clock
import java.util.UUID
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {

    @Provides
    @Singleton
    fun clock(): Clock = Clock.systemDefaultZone()

    @Provides
    @Singleton
    fun jsonFileStore(@ApplicationContext context: Context) = JsonFileStore(File(context.filesDir, "data"))

    @Provides
    @Singleton
    fun financeRepository(store: JsonFileStore, clock: Clock) = FinanceRepository(
        store = store,
        clock = clock,
        io = Dispatchers.IO,
        idGenerator = { UUID.randomUUID().toString() },
    )

    @Provides
    @Singleton
    fun aiRepository(store: JsonFileStore, finance: FinanceRepository, clock: Clock) = AiRepository(
        store = store,
        cipher = KeystoreCipher(),
        api = HttpGeminiApi(),
        finance = finance,
        clock = clock,
        io = Dispatchers.IO,
    )
}