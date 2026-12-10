package com.thenummus.app.data

import android.content.Context
import android.os.SystemClock
import com.thenummus.app.data.ai.AiRepository
import com.thenummus.app.data.ai.HttpGeminiApi
import com.thenummus.app.data.ai.KeystoreCipher
import com.thenummus.app.BuildConfig
import com.thenummus.app.data.json.FileNames
import com.thenummus.app.data.json.JsonFileStore
import com.thenummus.app.data.device.DeviceSettings
import com.thenummus.app.data.lock.AppLock
import com.thenummus.app.data.sync.DriveAccess
import com.thenummus.app.data.sync.GoogleAuth
import com.thenummus.app.data.sync.HttpDriveApi
import com.thenummus.app.data.sync.ProfilePhoto
import com.thenummus.app.data.sync.SyncEngine
import com.thenummus.app.data.sync.SyncManager
import com.thenummus.app.data.sync.TokenSource
import com.thenummus.app.work.SyncWorker
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import com.thenummus.app.data.importer.SheetImporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
    fun ratesRepository(store: JsonFileStore, clock: Clock) = com.thenummus.app.data.rates.RatesRepository(
        store = store,
        api = com.thenummus.app.data.rates.HttpRatesApi(),
        clock = clock,
        io = Dispatchers.IO,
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

    @Provides
    @Singleton
    fun sheetImporter(ai: AiRepository, finance: FinanceRepository, store: JsonFileStore, clock: Clock) = SheetImporter(
        ai = ai,
        finance = finance,
        store = store,
        clock = clock,
        io = Dispatchers.IO,
        pause = { delay(it) },
    )

    @Provides
    @Singleton
    fun googleAuth(@ApplicationContext context: Context) = GoogleAuth(context, BuildConfig.GOOGLE_WEB_CLIENT_ID)

    /** The Google account photo, kept in private storage outside the data folder so it never syncs. */
    @Provides
    @Singleton
    fun profilePhoto(@ApplicationContext context: Context) = ProfilePhoto(context.filesDir, HttpDriveApi())

    @Provides
    @Singleton
    fun syncManager(
        @ApplicationContext context: Context,
        store: JsonFileStore,
        finance: FinanceRepository,
        ai: AiRepository,
        auth: GoogleAuth,
        clock: Clock,
        photo: ProfilePhoto,
    ) = SyncManager(
        store = store,
        engine = SyncEngine(store, HttpDriveApi(), mapOf(FileNames.SECRETS to ai.syncTransform)),
        finance = finance,
        ai = ai,
        tokens = TokenSource { email -> (auth.driveAccess(email) as? DriveAccess.Granted)?.token },
        clock = clock,
        io = Dispatchers.IO,
        onToken = photo::refresh,
        onSignedOut = photo::clear,
        scheduleRetry = { SyncWorker.enqueue(context) },
    )

    @Provides
    @Singleton
    fun deviceSettings(store: JsonFileStore) = DeviceSettings(store)

    @Provides
    @Singleton
    fun appLock(settings: DeviceSettings) = AppLock(settings) { SystemClock.elapsedRealtime() }

    @Provides
    @Singleton
    fun updateRepository(store: JsonFileStore, clock: Clock) = com.thenummus.app.data.update.UpdateRepository(
        store = store,
        api = com.thenummus.app.data.update.GitHubReleaseApi(),
        clock = clock,
        io = Dispatchers.IO,
        currentVersion = com.thenummus.app.BuildConfig.VERSION_NAME,
    )

    @Provides
    fun countrySource(detector: com.thenummus.app.data.location.CountryDetector): com.thenummus.app.data.location.CountrySource = detector
}
