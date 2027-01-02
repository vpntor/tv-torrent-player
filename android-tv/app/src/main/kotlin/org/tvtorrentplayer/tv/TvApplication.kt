package org.tvtorrentplayer.tv

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.time.LocalDate
import org.tvtorrentplayer.tv.codec.CodecCapabilitiesStore
import org.tvtorrentplayer.tv.data.NodeRepository
import org.tvtorrentplayer.tv.data.RecentSearchesRepository
import org.tvtorrentplayer.tv.auth.RuTrackerAuthHeadersProvider
import org.tvtorrentplayer.tv.auth.RuTrackerSessionStore
import org.tvtorrentplayer.tv.auth.RuTrackerSignInClient
import org.tvtorrentplayer.tv.auth.RuTrackerSignInInteractor
import org.tvtorrentplayer.tv.cloudflare.CfClearanceStore
import org.tvtorrentplayer.tv.data.SearchRepository
import org.tvtorrentplayer.tv.data.SettingsRepository
import org.tvtorrentplayer.tv.data.TitleAudioMemory
import org.tvtorrentplayer.tv.data.bookmarks.BookmarkRepository
import org.tvtorrentplayer.tv.data.bookmarks.BookmarkStore
import org.tvtorrentplayer.tv.data.continuewatching.ContinueWatchingRepository
import org.tvtorrentplayer.tv.network.NodeApi
import org.tvtorrentplayer.tv.network.NodeUrlBuilder
import org.tvtorrentplayer.tv.parse.ModelKeySync
import org.tvtorrentplayer.tv.parse.KnowledgeSwarm
import org.tvtorrentplayer.tv.download.LocalSeedLibrary
import org.tvtorrentplayer.tv.playback.PersistentPlaybackSessionStore
import org.tvtorrentplayer.tv.playback.PlaybackGate
import org.tvtorrentplayer.tv.playback.PlaybackSessionStore
import org.tvtorrentplayer.tv.playback.RealPlaybackGate
import org.tvtorrentplayer.tv.series.EpisodeProgressStore
import org.tvtorrentplayer.tv.playback.tracks.TrackPreferenceStore
import org.tvtorrentplayer.tv.ui.ActivityTracker
import org.tvtorrentplayer.tv.ui.UiLocale
import org.tvtorrentplayer.tv.rutracker.MenuSectionForum
import org.tvtorrentplayer.tv.ui.browse.FilmsYearMenu
import org.tvtorrentplayer.tv.vpn.TunnelOrchestrator
import org.tvtorrentplayer.tv.poster.PosterCache
import org.tvtorrentplayer.tv.poster.PosterResolver
import org.tvtorrentplayer.tv.ui.PosterBinding
import org.tvtorrentplayer.tv.poster.TopicPosterLoader
import org.tvtorrentplayer.tv.trailer.TrailerCache
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

class TvApplication : Application() {

    lateinit var settingsRepository: SettingsRepository
        private set

    lateinit var nodeRepository: NodeRepository
        private set

    lateinit var recentSearchesRepository: RecentSearchesRepository
        private set

    lateinit var continueWatchingRepository: ContinueWatchingRepository
        private set

    lateinit var bookmarkRepository: BookmarkRepository
        private set

    lateinit var searchRepository: SearchRepository
        private set

    lateinit var ruTrackerSessionStore: RuTrackerSessionStore
        private set

    lateinit var cfClearanceStore: CfClearanceStore
        private set

    lateinit var ruTrackerAuthHeadersProvider: RuTrackerAuthHeadersProvider
        private set

    lateinit var signInInteractor: RuTrackerSignInInteractor
        private set

    lateinit var posterCache: PosterCache
        private set

    internal lateinit var posterResolver: PosterResolver
        private set

    lateinit var topicPosters: TopicPosterLoader
        private set

    val trailerCache = TrailerCache()

    lateinit var codecCapabilitiesStore: CodecCapabilitiesStore
        private set

    lateinit var playbackGate: PlaybackGate
        private set

    lateinit var knowledgeSwarm: KnowledgeSwarm
        private set

    lateinit var playbackSessionStore: PlaybackSessionStore
        private set

    lateinit var episodeProgress: EpisodeProgressStore
        private set

    val volumeRevision = kotlinx.coroutines.flow.MutableStateFlow(0)
    @Volatile var storageChoice = ""
        private set

    lateinit var localLibrary: LocalSeedLibrary
        private set

    lateinit var trackPreferenceStore: TrackPreferenceStore
        private set

    lateinit var titleAudioMemory: TitleAudioMemory
        private set

    val activityTracker = ActivityTracker()

    val playbackInProgress = AtomicBoolean(false)

    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    internal val transferQueue = org.tvtorrentplayer.tv.download.TransferQueue(applicationScope)
    internal val phoneDownloads by lazy { org.tvtorrentplayer.tv.download.PhoneDownloads(this) }
    internal val updates by lazy { org.tvtorrentplayer.tv.update.UpdateController(this) }

    internal fun busyForUpdate() = playbackInProgress.get() || playbackCleanup?.isActive == true ||
        transferQueue.pending.value.isNotEmpty() || localLibrary.busyForUpdate()

    @Volatile private var playbackCleanup: kotlinx.coroutines.Job? = null
    fun finishPlayback(task: () -> Unit) {
        val prior = playbackCleanup
        playbackCleanup = applicationScope.launch(Dispatchers.IO) {
            prior?.join()
            runCatching { task() }.onFailure {
                diagnostic { android.util.Log.w("Playback", "Cleanup failed: ${it.javaClass.simpleName}") }
            }
        }
    }
    suspend fun awaitPlaybackCleanup() { playbackCleanup?.join() }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(UiLocale.wrap(base))
    }

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(activityTracker)
        settingsRepository = SettingsRepository(this)
        runBlocking {
            settingsRepository.seedBuildConfigDefaultsIfNeeded()
            val settings = settingsRepository.settings.first()
            storageChoice = settings.saveTargetRaw
            val tag = settings.uiLanguageTag
            UiLocale.persist(this@TvApplication, tag)
            UiLocale.applyToResources(this@TvApplication, tag)
        }
        trackPreferenceStore = TrackPreferenceStore(this)
        titleAudioMemory = TitleAudioMemory(this)
        recentSearchesRepository = RecentSearchesRepository(this)
        continueWatchingRepository = ContinueWatchingRepository(this)
        bookmarkRepository = BookmarkRepository(BookmarkStore(File(filesDir, "bookmarks.json")))
        playbackSessionStore = PersistentPlaybackSessionStore(continueWatchingRepository)
        episodeProgress = EpisodeProgressStore(File(filesDir, "episode-progress.json"))
        localLibrary = LocalSeedLibrary(this, applicationScope)
        applicationScope.launch {
            settingsRepository.settings.collect { storageChoice = it.saveTargetRaw }
        }
        getSystemService(android.os.storage.StorageManager::class.java)?.registerStorageVolumeCallback(
            mainExecutor,
            object : android.os.storage.StorageManager.StorageVolumeCallback() {
                private var update: kotlinx.coroutines.Job? = null
                override fun onStateChanged(volume: android.os.storage.StorageVolume) {
                    if (!volume.isRemovable) return
                    update?.cancel()
                    update = applicationScope.launch {

                        kotlinx.coroutines.delay(350)
                        kotlinx.coroutines.withContext(Dispatchers.IO) {
                            runCatching { localLibrary.volumeChanged() }
                        }
                        volumeRevision.value += 1
                    }
                }
            },
        )
        codecCapabilitiesStore = CodecCapabilitiesStore(this)
        posterCache = PosterCache(this)
        applicationScope.launch(Dispatchers.IO) { posterCache.maintain() }
        val nodeApi = NodeApi()
        nodeRepository = NodeRepository(settingsRepository, nodeApi)
        ruTrackerSessionStore = RuTrackerSessionStore(this)
        cfClearanceStore = CfClearanceStore(this)
        ruTrackerAuthHeadersProvider =
            RuTrackerAuthHeadersProvider(ruTrackerSessionStore, cfClearanceStore)
        topicPosters = TopicPosterLoader(this, ruTrackerAuthHeadersProvider, settingsRepository)
        posterResolver = PosterResolver(topicPosters, posterCache)
        applicationScope.launch(Dispatchers.IO) {
            runCatching { PosterBinding.warmHistory(this@TvApplication) }
            topicPosters.maintain()
        }
        signInInteractor =
            RuTrackerSignInInteractor(

                RuTrackerSignInClient(),
                ruTrackerSessionStore,
                ruTrackerAuthHeadersProvider,
                settingsRepository,
                applicationContext,
            )
        searchRepository = SearchRepository(
            applicationContext,
            nodeRepository,
            settingsRepository,
            recentSearchesRepository,
            nodeApi,
            codecCapabilitiesStore,
            ruTrackerAuthHeadersProvider,
            cfClearanceStore,
        )
        playbackGate = RealPlaybackGate(
            application = this,
            nodeRepository = nodeRepository,
            nodeApi = nodeApi,
            codecStore = codecCapabilitiesStore,
            activityTracker = activityTracker,
            sessionStore = playbackSessionStore,
            continueWatchingRepository = continueWatchingRepository,
        )
        nodeRepository.start()
        knowledgeSwarm = KnowledgeSwarm(this, settingsRepository, applicationScope)
        knowledgeSwarm.start()
        TunnelOrchestrator.install(this)
        applicationScope.launch {
            codecCapabilitiesStore.getOrProbe()
        }
        applicationScope.launch(Dispatchers.IO) {
            val years = FilmsYearMenu.years(LocalDate.now())
            runCatching {
                searchRepository.warmCachedYearFilms(listOf(years.current, years.previous))
                searchRepository.warmCachedMenuSections(MenuSectionForum.Section.entries)
            }
        }
        applicationScope.launch(Dispatchers.IO) {
            runCatching { org.tvtorrentplayer.tv.playback.TorrentEngine.cleanAbandonedCache(this@TvApplication) }
            if (localLibrary.needsLinks()) runCatching {
                val history = continueWatchingRepository.listAll().map { it.release_url to it.magnet_uri }
                localLibrary.linkHistory(history)
            }
            runCatching { localLibrary.resumeSaved() }
        }
        applicationScope.launch {
            pullModelKeys(nodeApi)
        }
    }

    private suspend fun pullModelKeys(nodeApi: NodeApi) {
        val settings = settingsRepository.settings.first()
        if (!settings.searchViaHomeNode && settings.parseModelProvider != org.tvtorrentplayer.tv.parse.ParseModelProvider.CURSOR_SDK) return
        val base = NodeUrlBuilder.buildBaseUrl(settings.homeNodeAddressRaw) ?: return
        val keys = nodeApi.modelKeys(base) ?: return
        val gemini = ModelKeySync.incoming(settings.geminiApiKey, keys.geminiApiKey)
        if (gemini != null) {
            settingsRepository.setGemini(gemini, settings.geminiModelId)
            diagnostic { Log.i(TAG, "Gemini key stored") }
        }
        val openAi = ModelKeySync.incoming(settings.openAiApiKey, keys.openAiApiKey)
        if (openAi != null) {
            val baseUrl = keys.openAiBaseUrl.trim().ifBlank { settings.openAiBaseUrl }
            settingsRepository.setOpenAi(baseUrl, openAi, settings.openAiModel)
            diagnostic { Log.i(TAG, "OpenAI key stored") }
        }
    }

    fun applyLocale(tag: String) {
        val normalized = org.tvtorrentplayer.tv.ui.UiLanguageTags.normalize(tag)
        UiLocale.persist(this, normalized)
        UiLocale.applyToResources(this, normalized)
        val current = AppCompatDelegate.getApplicationLocales().toLanguageTags()
            .substringBefore(',')
            .substringBefore('-')
        if (current != normalized) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(normalized))
        }
    }

    companion object {
        private const val TAG = "ModelKeySync"

        fun from(context: Context): TvApplication =
            context.applicationContext as TvApplication
    }
}
