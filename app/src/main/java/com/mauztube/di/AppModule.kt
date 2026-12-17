package com.mauztube.di

import android.content.Context
import androidx.room.Room
import com.mauztube.data.local.AppDatabase
import com.mauztube.data.local.PlaybackDao
import com.mauztube.data.local.SponsorSegmentDao
import com.mauztube.data.local.SubscriptionDao
import com.mauztube.data.local.VideoCacheDao
import com.mauztube.data.local.WatchLaterDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

/** Client HTTP per i dati audio/video (googlevideo.com), separato da quello delle API. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class MediaHttp

/** Database con i dati comuni a tutti gli account (download, SponsorBlock). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class SharedData

/** Scope che sopravvive ai ViewModel: usato per i salvataggi che non devono essere cancellati. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDns(): com.mauztube.data.net.CachingDns = com.mauztube.data.net.CachingDns()

    @Provides
    @Singleton
    fun provideOkHttpClient(dns: com.mauztube.data.net.CachingDns): OkHttpClient = OkHttpClient.Builder()
        // Connessioni riutilizzate più a lungo: meno handshake TLS ⇒ estrazione più rapida.
        // Al cambio di rete il pool viene svuotato (NetworkWatcher).
        .connectionPool(okhttp3.ConnectionPool(10, 5, TimeUnit.MINUTES))
        // Le immagini caricate da Coil (avatar dei commenti/canali su yt3.ggpht.com) non hanno uno
        // User-Agent: senza, ggpht risponde 403 e l'avatar resta vuoto (le miniature su i.ytimg.com
        // funzionano comunque). Le richieste di API/estrattore impostano già il proprio UA, quindi
        // questo intercettore tocca solo le immagini.
        .addInterceptor { chain ->
            val req = chain.request()
            chain.proceed(
                if (req.header("User-Agent") == null)
                    req.newBuilder()
                        .header("User-Agent", com.mauztube.data.extractor.NewPipeDownloader.USER_AGENT)
                        .header("Referer", "https://www.youtube.com/")
                        .build()
                else req
            )
        }
        .dns(dns)
        // Niente "gara" IPv6/IPv4 a ogni connessione: vedi CachingDns (URL legati all'IP).
        .fastFallback(false)
        // Una connessione bloccata non deve fermare tutto per 30 s (default precedente):
        // dopo 15 s senza dati la richiesta fallisce e chi la usa riprova su una connessione nuova.
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    /**
     * Connessioni ai server video: tenute aperte al massimo 30 s (una connessione inattiva più a
     * lungo può essere stata chiusa in silenzio dalla rete e bloccherebbe la richiesta fino al
     * timeout) e 8 s senza dati per dichiararla morta: ExoPlayer riprova subito su una nuova.
     */
    @Provides
    @Singleton
    @MediaHttp
    fun provideMediaHttpClient(base: OkHttpClient): OkHttpClient = base.newBuilder()
        .connectionPool(okhttp3.ConnectionPool(6, 30, TimeUnit.SECONDS))
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + com.mauztube.util.SafeHandler)

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context, slots: com.mauztube.data.account.AccountSlots): AppDatabase =
        openDatabase(context, "mauztube${slots.suffix}.db", slots)

    /**
     * Dati del telefono e non di un account: download e segmenti SponsorBlock. Stanno sempre nel
     * database principale, qualunque sia l'account in uso.
     */
    @Provides
    @Singleton
    @SharedData
    fun provideSharedDatabase(
        @ApplicationContext context: Context, slots: com.mauztube.data.account.AccountSlots, db: AppDatabase,
    ): AppDatabase = if (slots.active.isEmpty()) db else openDatabase(context, "mauztube.db", slots)

    private fun openDatabase(context: Context, name: String, slots: com.mauztube.data.account.AccountSlots): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, name)
            // Mai cancellare i dati negli aggiornamenti: solo in caso di downgrade.
            .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
            .apply {
                // Uscita dall'account principale: via i suoi dati, restano quelli del telefono.
                if (name == "mauztube.db" && slots.wipeMain) addCallback(object : androidx.room.RoomDatabase.Callback() {
                    override fun onOpen(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        ACCOUNT_TABLES.forEach { db.execSQL("DELETE FROM $it") }
                        slots.mainWiped()
                    }
                })
            }
            .build()

    /** Tabelle con i dati di un account (le altre sono del telefono). */
    internal val ACCOUNT_TABLES = listOf(
        "playback_state", "subscription", "watch_later", "cached_video", "playlist_item", "playlist",
        "rating", "search_history", "my_comment", "account_comment",
    )

    @Provides fun providePlaybackDao(db: AppDatabase): PlaybackDao = db.playbackDao()
    @Provides fun provideSponsorSegmentDao(@SharedData db: AppDatabase): SponsorSegmentDao = db.sponsorSegmentDao()
    @Provides fun provideSubscriptionDao(db: AppDatabase): SubscriptionDao = db.subscriptionDao()
    @Provides fun provideWatchLaterDao(db: AppDatabase): WatchLaterDao = db.watchLaterDao()
    @Provides fun provideVideoCacheDao(db: AppDatabase): VideoCacheDao = db.videoCacheDao()
    @Provides fun provideSearchHistoryDao(db: AppDatabase): com.mauztube.data.local.SearchHistoryDao = db.searchHistoryDao()
    @Provides fun provideAccountCommentDao(db: AppDatabase): com.mauztube.data.local.AccountCommentDao = db.accountCommentDao()
    @Provides fun provideMyCommentDao(db: AppDatabase): com.mauztube.data.local.MyCommentDao = db.myCommentDao()
    @Provides fun provideDownloadDao(@SharedData db: AppDatabase): com.mauztube.data.local.DownloadDao = db.downloadDao()
    @Provides fun provideRatingDao(db: AppDatabase): com.mauztube.data.local.RatingDao = db.ratingDao()
    @Provides fun providePlaylistDao(db: AppDatabase): com.mauztube.data.local.PlaylistDao = db.playlistDao()
}
