package org.tvtorrentplayer.tv

import android.app.Activity
import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.Rect
import android.os.Bundle
import android.view.FocusFinder
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ScrollView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.commit
import androidx.fragment.app.commitNow
import androidx.core.os.bundleOf
import androidx.leanback.widget.BrowseFrameLayout
import org.tvtorrentplayer.tv.BuildConfig
import org.tvtorrentplayer.tv.databinding.ActivityMainBinding
import org.tvtorrentplayer.tv.reachability.TvSearchFaultStore
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.tvtorrentplayer.tv.data.FilmSearchResult
import org.tvtorrentplayer.tv.ui.browse.MainHeadersFragment
import org.tvtorrentplayer.tv.ui.browse.SidebarFocus
import org.tvtorrentplayer.tv.ui.details.EpisodeListView
import org.tvtorrentplayer.tv.ui.details.ReleaseDetailsFragment
import org.tvtorrentplayer.tv.ui.downloads.DownloadsFragment
import org.tvtorrentplayer.tv.ui.error.ErrorStateFragment
import org.tvtorrentplayer.tv.ui.playback.PlaybackActivity
import org.tvtorrentplayer.tv.ui.search.TvSearchFragment
import org.tvtorrentplayer.tv.ui.settings.KeyEntryChoiceFragment
import org.tvtorrentplayer.tv.ui.settings.PhoneKeyFragment
import org.tvtorrentplayer.tv.cloudflare.CloudflareClearanceActivity
import org.tvtorrentplayer.tv.ui.auth.SignInGuidedFragment
import org.tvtorrentplayer.tv.vpn.RuTrackerPath
import org.tvtorrentplayer.tv.ui.UiLocale
import org.tvtorrentplayer.tv.vpn.TunnelOrchestrator

class MainActivity : FragmentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(UiLocale.wrap(newBase))
    }

    private lateinit var binding: ActivityMainBinding

    private var pane: SidebarFocus.Pane = SidebarFocus.Pane.Sidebar

    private var titleFocusToken: Int = 0

    private var findAnotherCleanTitle: String? = null
    private var findAnotherYear: Int? = null
    private var findAnotherSearchQuery: String? = null
    private var findAnotherErrorListenerReady = false
    private var debugPlaybackLaunch = false

    private val consentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        TunnelOrchestrator.onConsentResult(result.resultCode == Activity.RESULT_OK)
    }

    private val clearanceLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val gate = TvApplication.from(this).playbackGate
        if (result.resultCode == Activity.RESULT_OK) {
            gate.onAuthFinished()
        } else {
            gate.onAuthCancelled()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        org.tvtorrentplayer.tv.update.UpdatePrompts(this).bind()
        installSidebarFocus()
        maybeStartDebugPlayback(intent)
        maybeShowTransportPreview(intent)
        maybeRunDebugTopicProbe(intent)
        maybeRunDebugMeasure(intent)
        maybeApplyTvSearchFault(intent)
        maybeApplyDebugSearchSettings(intent)
        maybeApplyDebugAuthExtras(intent)

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (binding.overlayFrame.visibility == View.VISIBLE) {
                        popOverlay(notifyDismiss = true)
                        return
                    }
                    val settingsChild = supportFragmentManager.findFragmentById(R.id.content_frame)
                    if ((settingsChild as? TvSearchFragment)?.cancelNodeRetry() == true) return
                    if ((settingsChild as? TvSearchFragment)?.collapseKeyboard() == true) return
                    if (settingsChild?.childFragmentManager?.backStackEntryCount ?: 0 > 0) {
                        settingsChild?.childFragmentManager?.popBackStack()
                        return
                    }
                    if (supportFragmentManager.backStackEntryCount > 0) {
                        val top = supportFragmentManager.getBackStackEntryAt(
                            supportFragmentManager.backStackEntryCount - 1,
                        )
                        val leavingTitle = top.name == TITLE_BACK_STACK
                        supportFragmentManager.popBackStack()
                        if (leavingTitle) scheduleReturnFromTitle()
                        return
                    }
                    val headers = supportFragmentManager.findFragmentById(R.id.headers_container)
                        as? MainHeadersFragment
                    val contentFocused = binding.contentFrame.hasFocus() ||
                        supportFragmentManager.findFragmentById(R.id.content_frame)
                            ?.view?.hasFocus() == true
                    if (headers != null && contentFocused) {
                        leaveToSidebar()
                        return
                    }
                    finish()
                }
            },
        )

        intent.getStringExtra(EXTRA_PENDING_SEARCH_QUERY)?.let { q ->
            if (q.isNotBlank()) TvSearchFragment.setPendingQuery(q.trim())
        }
        when (intent.getStringExtra(EXTRA_PENDING_SECTION)) {
            "new_films" -> org.tvtorrentplayer.tv.ui.newfilms.NewFilmsFragment.requestOpenOnStart()
            "bookmarks" -> org.tvtorrentplayer.tv.ui.bookmarks.BookmarksFragment.requestOpenOnStart()
            "gemini_phone" -> openPhoneKeyAfterHeaders(PhoneKeyFragment.TARGET_GEMINI)
            "openai_phone" -> openPhoneKeyAfterHeaders(PhoneKeyFragment.TARGET_OPENAI)
            "key_choice" -> openKeyChoiceAfterHeaders()
        }
        if (savedInstanceState == null) {

            supportFragmentManager.commitNow {
                replace(R.id.headers_container, MainHeadersFragment())
            }
        }
        binding.headersContainer.post {
            if (pane == SidebarFocus.Pane.Sidebar) focusSidebar()
        }
        ensureFindAnotherErrorListener()
        handleRoutingExtras(intent)
        maybeOpenDetailsFromPlayback(intent)
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        TvApplication.from(this).updates.userInput()
    }

    override fun onResume() {
        super.onResume()
        val app = TvApplication.from(this)
        app.applicationScope.launch(kotlinx.coroutines.Dispatchers.IO) { app.localLibrary.resumeIfTimedOut() }
        TunnelOrchestrator.attachConsentLauncher { intent ->
            consentLauncher.launch(intent)
        }
    }

    override fun onPause() {
        super.onPause()
        TunnelOrchestrator.onActivityPaused()
    }

    override fun onDestroy() {
        if (::binding.isInitialized) {
            TvApplication.from(this).playbackGate.onHostDestroyed()
        }
        super.onDestroy()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        maybeApplyTvSearchFault(intent)
        maybeApplyDebugSearchSettings(intent)
        maybeApplyDebugAuthExtras(intent)
        handleRoutingExtras(intent)
        maybeOpenDetailsFromPlayback(intent)
        maybeStartDebugPlayback(intent)
        maybeShowTransportPreview(intent)
        maybeRunDebugTopicProbe(intent)
        maybeRunDebugMeasure(intent)
    }

    private fun maybeApplyDebugAuthExtras(source: android.content.Intent) {
        if (!BuildConfig.DEBUG) return
        fun decode(raw: String?): String? {
            if (raw.isNullOrBlank()) return raw
            return runCatching {
                String(android.util.Base64.decode(raw, android.util.Base64.DEFAULT), Charsets.UTF_8)
            }.getOrDefault(raw)
        }
        val bb = decode(source.getStringExtra("dbg_bb_session") ?: source.getStringExtra("dbg_bb_session_b64"))
        val cf = decode(source.getStringExtra("dbg_cf_clearance") ?: source.getStringExtra("dbg_cf_clearance_b64"))
        val ua = decode(source.getStringExtra("dbg_user_agent") ?: source.getStringExtra("dbg_user_agent_b64"))
        if (bb == null && cf == null && ua == null) return
        source.removeExtra("dbg_bb_session")
        source.removeExtra("dbg_cf_clearance")
        source.removeExtra("dbg_user_agent")
        source.removeExtra("dbg_bb_session_b64")
        source.removeExtra("dbg_cf_clearance_b64")
        source.removeExtra("dbg_user_agent_b64")
        runBlocking {
            val app = TvApplication.from(this@MainActivity)
            bb?.takeIf { it.isNotBlank() }?.let { token ->
                app.ruTrackerSessionStore.saveToken(token, Long.MAX_VALUE)
            }
            cf?.takeIf { it.isNotBlank() }?.let { token ->
                val exp = System.currentTimeMillis() / 1000 + 30L * 24 * 60 * 60
                val uaEffective = ua?.takeIf { it.isNotBlank() }
                    ?: "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
                app.cfClearanceStore.save(token, uaEffective, exp)
            }
        }
    }

    private fun maybeApplyTvSearchFault(source: android.content.Intent) {
        if (!BuildConfig.DEBUG) return
        if (!source.hasExtra("tvsearch_fault")) return
        val fault = source.getStringExtra("tvsearch_fault")
        source.removeExtra("tvsearch_fault")
        when (fault) {
            "timeout", "reset", "dns_block", "cloudflare" -> TvSearchFaultStore.set(this, fault)
            "none", null -> TvSearchFaultStore.set(this, null)
            else -> TvSearchFaultStore.set(this, null)
        }
    }

    private fun maybeApplyDebugSearchSettings(source: android.content.Intent) {
        if (!BuildConfig.DEBUG) return
        val home = source.getStringExtra("dbg_search_via_home_node")
        val proxy = source.getStringExtra("dbg_official_proxy")
        if (home == null && proxy == null) return
        source.removeExtra("dbg_search_via_home_node")
        source.removeExtra("dbg_official_proxy")
        runBlocking {
            val repo = TvApplication.from(this@MainActivity).settingsRepository
            home?.let { repo.setSearchViaHomeNode(it == "1" || it.equals("on", ignoreCase = true)) }
            proxy?.let { repo.setOfficialProxyEnabled(it == "1" || it.equals("on", ignoreCase = true)) }
        }
    }

    private fun maybeShowTransportPreview(source: android.content.Intent) {
        if (!BuildConfig.DEBUG) return
        if (source.getStringExtra(PlaybackActivity.EXTRA_TRANSPORT_PREVIEW) != "1") return
        source.removeExtra(PlaybackActivity.EXTRA_TRANSPORT_PREVIEW)
        val playback = android.content.Intent(this, PlaybackActivity::class.java)
        playback.putExtra(PlaybackActivity.EXTRA_TRANSPORT_PREVIEW, "1")
        source.getStringExtra(PlaybackActivity.EXTRA_TITLE)?.let { title ->
            playback.putExtra(PlaybackActivity.EXTRA_TITLE, title)
        }
        startActivity(playback)
    }

    private fun maybeStartDebugPlayback(source: android.content.Intent) {
        debugPlaybackLaunch = false
        if ((applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) == 0) return
        val localFile = source.getStringExtra("debug_local_file")
        if (!localFile.isNullOrBlank()) {
            debugPlaybackLaunch = true
            val playback = android.content.Intent(this, PlaybackActivity::class.java)
            playback.putExtra("debug_local_file", localFile)
            source.getStringExtra(PlaybackActivity.EXTRA_AUDIO_LANGUAGE)?.let {
                playback.putExtra(PlaybackActivity.EXTRA_AUDIO_LANGUAGE, it)
            }
            source.getStringExtra(PlaybackActivity.EXTRA_AUDIO_KIND)?.let {
                playback.putExtra(PlaybackActivity.EXTRA_AUDIO_KIND, it)
            }
            startActivity(playback)
            source.removeExtra("debug_local_file")
            return
        }
        val magnet = source.getStringExtra(PlaybackActivity.EXTRA_MAGNET)
        val members = source.getStringExtra(PlaybackActivity.EXTRA_MEMBERS_JSON)
        if (magnet.isNullOrBlank() || members.isNullOrBlank()) return
        debugPlaybackLaunch = true
        val playback = android.content.Intent(this, PlaybackActivity::class.java)
        playback.putExtra(PlaybackActivity.EXTRA_MAGNET, magnet)
        playback.putExtra(PlaybackActivity.EXTRA_MEMBERS_JSON, members)
        if (source.hasExtra(PlaybackActivity.EXTRA_TITLE)) {
            playback.putExtra(PlaybackActivity.EXTRA_TITLE, source.getStringExtra(PlaybackActivity.EXTRA_TITLE))
        }
        if (source.hasExtra(PlaybackActivity.EXTRA_SELECTED_INDEX)) {
            playback.putExtra(
                PlaybackActivity.EXTRA_SELECTED_INDEX,
                source.getIntExtra(PlaybackActivity.EXTRA_SELECTED_INDEX, 0),
            )
        }
        if (source.getStringExtra("measure_playback") == "1") {
            playback.putExtra("measure_playback", "1")
        }
        startActivity(playback)
        source.removeExtra(PlaybackActivity.EXTRA_MAGNET)
        source.removeExtra(PlaybackActivity.EXTRA_MEMBERS_JSON)
        source.removeExtra("measure_playback")
    }

    private fun maybeRunDebugMeasure(source: android.content.Intent) {
        if ((applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) == 0) return
        val magnet = source.getStringExtra(PlaybackActivity.EXTRA_MAGNET)
        val members = source.getStringExtra(PlaybackActivity.EXTRA_MEMBERS_JSON)
        if (debugPlaybackLaunch || (!magnet.isNullOrBlank() && !members.isNullOrBlank())) return
        val batch = source.getStringExtra("measure_batch")
        if (batch == null) return
        source.removeExtra("measure_batch")
        if (batch != "10") return
        TunnelOrchestrator.runMeasureBatch()
    }

    private fun maybeRunDebugTopicProbe(source: android.content.Intent) {
        if ((applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) == 0) return
        val magnet = source.getStringExtra(PlaybackActivity.EXTRA_MAGNET)
        val members = source.getStringExtra(PlaybackActivity.EXTRA_MEMBERS_JSON)
        if (debugPlaybackLaunch || (!magnet.isNullOrBlank() && !members.isNullOrBlank())) return
        val topicPath = source.getStringExtra("topic_path")
        val topicProbe = source.getStringExtra("topic_probe")
        val topicMaterial = source.getStringExtra("topic_material").orEmpty()
        val topicTrace = source.getStringExtra("topic_trace")
        source.removeExtra("topic_path")
        source.removeExtra("topic_probe")
        source.removeExtra("topic_material")
        source.removeExtra("topic_trace")
        val path = when (topicPath) {
            "home_node" -> RuTrackerPath.HOME_NODE
            "tun2socks" -> RuTrackerPath.TUN2SOCKS
            "proxy" -> RuTrackerPath.PROXY
            else -> null
        }
        if (path != null) {
            lifecycleScope.launch {
                TvApplication.from(this@MainActivity).settingsRepository.setRuTrackerPath(path)
            }
            return
        }
        val probeArm = when (topicProbe) {
            "plain", "cookie" -> topicProbe
            else -> null
        }
        val trace = topicTrace == "1"
        if (probeArm != null && trace) return
        if (probeArm != null) {
            TunnelOrchestrator.runTopicProbe(probeArm, topicMaterial)
            return
        }
        if (trace) {
            TunnelOrchestrator.runTopicTrace(topicMaterial)
        }
    }

    private fun handleRoutingExtras(intent: android.content.Intent) {
        intent.getStringExtra(EXTRA_PENDING_SEARCH_QUERY)?.let { query ->
            intent.removeExtra(EXTRA_PENDING_SEARCH_QUERY)
            openSearchWithQuery(query)
        }
        val errMsg = intent.getStringExtra(EXTRA_FIND_ANOTHER_ERROR_MSG) ?: return
        val action = intent.getStringExtra(EXTRA_FIND_ANOTHER_ERROR_ACTION).orEmpty()
        val retry = intent.getBooleanExtra(EXTRA_FIND_ANOTHER_ERROR_RETRY, true)
        val findQuery = intent.getStringExtra(EXTRA_FIND_ANOTHER_QUERY)
        val cleanTitle = intent.getStringExtra(EXTRA_FIND_ANOTHER_CLEAN_TITLE)
        val year = if (intent.hasExtra(EXTRA_FIND_ANOTHER_YEAR)) {
            intent.getIntExtra(EXTRA_FIND_ANOTHER_YEAR, 0)
        } else {
            null
        }
        intent.removeExtra(EXTRA_FIND_ANOTHER_ERROR_MSG)
        intent.removeExtra(EXTRA_FIND_ANOTHER_ERROR_ACTION)
        intent.removeExtra(EXTRA_FIND_ANOTHER_ERROR_RETRY)
        intent.removeExtra(EXTRA_FIND_ANOTHER_QUERY)
        intent.removeExtra(EXTRA_FIND_ANOTHER_CLEAN_TITLE)
        intent.removeExtra(EXTRA_FIND_ANOTHER_YEAR)

        findAnotherCleanTitle = cleanTitle
        findAnotherYear = year
        findAnotherSearchQuery = findQuery
        showErrorOverlay(
            ErrorStateFragment.newInstance(errMsg, action, retry),
            "find_another_err",
        )
    }

    private fun ensureFindAnotherErrorListener() {
        if (findAnotherErrorListenerReady) return
        findAnotherErrorListenerReady = true
        supportFragmentManager.setFragmentResultListener(ErrorStateFragment.REQUEST_KEY, this) { _, bundle ->
            val overlay = supportFragmentManager.findFragmentById(R.id.overlay_frame)
            if (overlay?.tag != "find_another_err") return@setFragmentResultListener
            if (!bundle.getBoolean(ErrorStateFragment.RESULT_ACTION)) return@setFragmentResultListener
            val doRetry = bundle.getBoolean(ErrorStateFragment.RESULT_PRIMARY_RETRIES, true)
            if (doRetry) {
                val title = findAnotherCleanTitle ?: return@setFragmentResultListener
                lifecycleScope.launch {
                    retryFindAnother(title, findAnotherYear)
                }
            } else {
                val query = findAnotherSearchQuery ?: return@setFragmentResultListener
                openSearchWithQuery(query)
                popOverlay()
            }
        }
    }

    private suspend fun retryFindAnother(cleanTitle: String, year: Int?) {
        val app = TvApplication.from(this)
        if (app.settingsRepository.settings.first().searchViaHomeNode) app.nodeRepository.refreshHealth().join()
        when (val result = app.searchRepository.findFilmForContinueWatching(cleanTitle, year)) {
            is FilmSearchResult.Success -> {
                popOverlay()
                val index = result.tile.members.indexOfFirst { it.url.isNotBlank() }.coerceAtLeast(0)
                openReleaseDetails(result.tile.members, index, result.tile.posterUrl)
            }
            FilmSearchResult.NodeDown -> showErrorOverlay(
                ErrorStateFragment.newInstance(
                    getString(R.string.error_node_unavailable),
                    getString(R.string.action_retry),
                    true,
                ),
                "find_another_err",
            )
            FilmSearchResult.NothingFound -> showErrorOverlay(
                ErrorStateFragment.newInstance(
                    getString(R.string.error_nothing_found),
                    getString(R.string.action_search_again),
                    false,
                ),
                "find_another_err",
            )
            is FilmSearchResult.UpstreamError -> showErrorOverlay(
                ErrorStateFragment.newInstance(
                    getString(R.string.error_playback_generic),
                    getString(if (result.retryable) R.string.action_retry else R.string.action_back),
                    result.retryable,
                ),
                "find_another_err",
            )
        }
    }

    private fun maybeOpenDetailsFromPlayback(intent: android.content.Intent) {
        val membersJson = intent.getStringExtra(org.tvtorrentplayer.tv.ui.playback.PlaybackActivity.EXTRA_OPEN_DETAILS_MEMBERS)
            ?: return
        intent.removeExtra(org.tvtorrentplayer.tv.ui.playback.PlaybackActivity.EXTRA_OPEN_DETAILS_MEMBERS)
        val index = intent.getIntExtra(
            org.tvtorrentplayer.tv.ui.playback.PlaybackActivity.EXTRA_OPEN_DETAILS_INDEX,
            0,
        )
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val members = try {
            json.decodeFromString(
                kotlinx.serialization.builtins.ListSerializer(org.tvtorrentplayer.tv.search.ReleaseMember.serializer()),
                membersJson,
            )
        } catch (_: Exception) {
            return
        }
        val poster = intent.getStringExtra(org.tvtorrentplayer.tv.ui.playback.PlaybackActivity.EXTRA_OPEN_DETAILS_POSTER)
        val title = intent.getStringExtra(org.tvtorrentplayer.tv.ui.playback.PlaybackActivity.EXTRA_OPEN_DETAILS_TITLE)
        val year = if (intent.hasExtra(org.tvtorrentplayer.tv.ui.playback.PlaybackActivity.EXTRA_OPEN_DETAILS_YEAR)) {
            intent.getIntExtra(org.tvtorrentplayer.tv.ui.playback.PlaybackActivity.EXTRA_OPEN_DETAILS_YEAR, 0)
        } else {
            null
        }
        intent.removeExtra(org.tvtorrentplayer.tv.ui.playback.PlaybackActivity.EXTRA_OPEN_DETAILS_POSTER)
        intent.removeExtra(org.tvtorrentplayer.tv.ui.playback.PlaybackActivity.EXTRA_OPEN_DETAILS_TITLE)
        intent.removeExtra(org.tvtorrentplayer.tv.ui.playback.PlaybackActivity.EXTRA_OPEN_DETAILS_YEAR)
        openReleaseDetails(members, index, poster, title, year)
    }

    fun showingDetailsFor(releaseUrl: String): Boolean {
        val details = supportFragmentManager.findFragmentByTag(TITLE_BACK_STACK) as? ReleaseDetailsFragment
            ?: return false
        return details.isCurrentRelease(releaseUrl)
    }

    fun openReleaseDetails(
        members: List<org.tvtorrentplayer.tv.search.ReleaseMember>,
        index: Int,
        posterUrl: String? = null,
        displayTitle: String? = null,
        year: Int? = null,
    ) {
        val headers = supportFragmentManager.findFragmentById(R.id.headers_container) as? MainHeadersFragment
        headers?.showTab(MainHeadersFragment.TAB_SEARCH)
        allowMainPane()
        supportFragmentManager.commit {
            setReorderingAllowed(true)
            replace(
                R.id.content_frame,
                org.tvtorrentplayer.tv.ui.details.ReleaseDetailsFragment.newInstance(
                    members,
                    index,
                    posterUrl,
                    displayTitle,
                    year,
                ),
                "release_details",
            )
            addToBackStack("release_details")
        }
    }

    fun showErrorOverlay(fragment: ErrorStateFragment, tag: String) {
        binding.overlayFrame.visibility = View.VISIBLE
        supportFragmentManager.commit {
            replace(R.id.overlay_frame, fragment, tag)
        }
    }

    fun openSearchWithQuery(query: String) {
        val trimmed = query.trim()
        if (trimmed.isNotEmpty()) {
            TvSearchFragment.setPendingQuery(trimmed)
        }
        openSearchTab()
    }

    fun openRuTrackerSignIn() {
        if (supportFragmentManager.isStateSaved || isFinishing) return
        if (binding.overlayFrame.visibility == View.VISIBLE) popOverlay()
        allowMainPane()
        if (supportFragmentManager.findFragmentById(R.id.content_frame) is SignInGuidedFragment) return
        supportFragmentManager.beginTransaction()
            .replace(R.id.content_frame, SignInGuidedFragment.newInstance())
            .addToBackStack("sign_in")
            .commit()
    }

    fun startCloudflareClearance() {
        clearanceLauncher.launch(CloudflareClearanceActivity.intent(this))
    }

    private fun openKeyChoiceAfterHeaders() {
        window.decorView.post {
            window.decorView.post {
                lifecycleScope.launch {
                    val settings = TvApplication.from(this@MainActivity).settingsRepository.settings.first()
                    if (isFinishing) return@launch
                    allowMainPane()
                    supportFragmentManager.commit {
                        replace(
                            R.id.content_frame,
                            KeyEntryChoiceFragment.gemini(
                                settings.geminiApiKey,
                                settings.geminiModelId,
                                getString(R.string.settings_parse_gemini),
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun openPhoneKeyAfterHeaders(target: String) {
        window.decorView.post {
            window.decorView.post {
                lifecycleScope.launch {
                    val settings = TvApplication.from(this@MainActivity).settingsRepository.settings.first()
                    if (isFinishing) return@launch
                    val page = if (target == PhoneKeyFragment.TARGET_OPENAI) {
                        PhoneKeyFragment.newInstance(
                            modelId = settings.openAiModel,
                            target = PhoneKeyFragment.TARGET_OPENAI,
                            baseUrl = settings.openAiBaseUrl,
                            title = getString(R.string.phone_key_title_openai),
                        )
                    } else {
                        PhoneKeyFragment.newInstance(
                            settings.geminiModelId,
                            title = getString(R.string.phone_key_title),
                        )
                    }
                    allowMainPane()
                    supportFragmentManager.commit {
                        replace(R.id.content_frame, page)
                    }
                }
            }
        }
    }

    fun openSearchTab() {
        val headers = supportFragmentManager.findFragmentById(R.id.headers_container) as? MainHeadersFragment
        if (headers != null) {
            headers.showTab(MainHeadersFragment.TAB_SEARCH)
        } else {
            binding.root.post {
                val h = supportFragmentManager.findFragmentById(R.id.headers_container) as? MainHeadersFragment
                h?.showTab(MainHeadersFragment.TAB_SEARCH)
            }
        }
    }

    fun openSettingsTab() {
        val headers = supportFragmentManager.findFragmentById(R.id.headers_container) as? MainHeadersFragment
        headers?.showTab(MainHeadersFragment.TAB_SETTINGS)
            ?: binding.root.post {
                (supportFragmentManager.findFragmentById(R.id.headers_container) as? MainHeadersFragment)
                    ?.showTab(MainHeadersFragment.TAB_SETTINGS)
            }
    }

    fun isMainPaneOpen(): Boolean = SidebarFocus.allowsContentFocus(pane)

    fun enterMainFromSidebar() {
        focusMainEntry()
    }

    private fun installSidebarFocus() {
        blockMainPane()
        supportFragmentManager.registerFragmentLifecycleCallbacks(
            object : FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentViewCreated(
                    fm: FragmentManager,
                    f: Fragment,
                    v: View,
                    savedInstanceState: Bundle?,
                ) {
                    if (f is ReleaseDetailsFragment) {
                        showTitlePage(v)
                        return
                    }
                    if (f.id != R.id.content_frame) return
                    if (SidebarFocus.allowsContentFocus(pane)) return
                    setSearchFieldFocusable(false)
                    v.post {
                        if (SidebarFocus.allowsContentFocus(pane)) return@post
                        if (openTitlePage() != null) return@post
                        binding.contentFrame.clearFocus()
                        focusSidebar()
                    }
                }
            },
            false,
        )
        binding.browseFrame.setOnFocusSearchListener { focused, direction ->
            if (focused == null) return@setOnFocusSearchListener null
            val key = SidebarFocus.keyForFocusDirection(direction) ?: return@setOnFocusSearchListener null
            when {

                isUnder(binding.headersContainer, focused) -> focused
                isUnder(binding.contentFrame, focused) ->
                    mainFocusSearch(focused, direction, key)
                else -> null
            }
        }
        binding.browseFrame.setOnChildFocusListener(object : BrowseFrameLayout.OnChildFocusListener {
            override fun onRequestFocusInDescendants(
                direction: Int,
                previouslyFocusedRect: Rect?,
            ): Boolean = false

            override fun onRequestChildFocus(child: View, focused: View) {

                if (child === binding.headersContainer) {
                    if (pane == SidebarFocus.Pane.Main) blockMainPane()
                    return
                }
                if (pane != SidebarFocus.Pane.Sidebar) return
                if (!isUnder(binding.contentFrame, focused)) return
                if (openTitlePage() != null) return
                binding.contentFrame.post {
                    if (pane != SidebarFocus.Pane.Sidebar) return@post
                    if (openTitlePage() != null) return@post
                    setSearchFieldFocusable(false)
                    binding.contentFrame.clearFocus()
                    focusSidebar()
                }
            }
        })

        binding.browseFrame.setOnDispatchKeyListener { _, _, event ->
            if (event.action != KeyEvent.ACTION_DOWN) return@setOnDispatchKeyListener false
            if (pullFocusIntoOpenTitle(event.keyCode)) return@setOnDispatchKeyListener true
            val key = SidebarFocus.keyForKeyCode(event.keyCode) ?: return@setOnDispatchKeyListener false
            val focused = binding.browseFrame.findFocus() ?: return@setOnDispatchKeyListener false
            if (!isUnder(binding.headersContainer, focused)) return@setOnDispatchKeyListener false
            when (key) {
                SidebarFocus.Key.Up -> stepSidebar(-1)
                SidebarFocus.Key.Down -> stepSidebar(1)
                SidebarFocus.Key.Left -> false
                SidebarFocus.Key.Right, SidebarFocus.Key.Select -> {
                    if (SidebarFocus.nextPane(SidebarFocus.Pane.Sidebar, key) == SidebarFocus.Pane.Main) {
                        focusMainEntry()
                    }
                    true
                }
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {

        if (event.action == KeyEvent.ACTION_DOWN) TvApplication.from(this).updates.userInput()
        val overlay = binding.overlayFrame
        val remoteKey = SidebarFocus.keyForKeyCode(event.keyCode)

        if (overlay.visibility == View.VISIBLE && remoteKey != null) {
            if (!overlay.hasFocus()) overlay.findViewById<View>(R.id.error_primary_action)?.requestFocus()
            if (remoteKey == SidebarFocus.Key.Select) {
                overlay.dispatchKeyEvent(event)
            } else if (event.action == KeyEvent.ACTION_DOWN) {
                val direction = when (remoteKey) {
                    SidebarFocus.Key.Left -> View.FOCUS_LEFT
                    SidebarFocus.Key.Right -> View.FOCUS_RIGHT
                    SidebarFocus.Key.Up -> View.FOCUS_UP
                    else -> View.FOCUS_DOWN
                }
                android.view.FocusFinder.getInstance()
                    .findNextFocus(overlay, overlay.findFocus(), direction)?.requestFocus()
            }
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN && pullFocusIntoOpenTitle(event.keyCode)) {
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN && remoteKey == SidebarFocus.Key.Left &&
            isOuterSearchShortcut(binding.contentFrame.findFocus())
        ) {
            leaveToSidebar()
            return true
        }
        if (event.action != KeyEvent.ACTION_DOWN || pane != SidebarFocus.Pane.Sidebar) {
            return super.dispatchKeyEvent(event)
        }
        val key = SidebarFocus.keyForKeyCode(event.keyCode) ?: return super.dispatchKeyEvent(event)
        val focused = currentFocus
        if (focused != null && isUnder(binding.contentFrame, focused)) {
            return super.dispatchKeyEvent(event)
        }

        return when (key) {
            SidebarFocus.Key.Up -> stepSidebar(-1)
            SidebarFocus.Key.Down -> stepSidebar(1)
            SidebarFocus.Key.Left -> super.dispatchKeyEvent(event)
            SidebarFocus.Key.Right, SidebarFocus.Key.Select -> {
                if (SidebarFocus.nextPane(SidebarFocus.Pane.Sidebar, key) == SidebarFocus.Pane.Main) {
                    focusMainEntry()
                }
                true
            }
        }
    }

    private fun stepSidebar(delta: Int): Boolean {
        val headers = supportFragmentManager.findFragmentById(R.id.headers_container) as? MainHeadersFragment
            ?: return false
        return headers.step(delta)
    }

    private fun keyboardFocus(focused: View, direction: Int, key: SidebarFocus.Key): View? {
        val keyboard = binding.contentFrame.findViewById<ViewGroup>(R.id.search_keyboard) ?: return null
        if (!keyboard.isShown || !isUnder(keyboard, focused)) return null
        val inside = FocusFinder.getInstance().findNextFocus(keyboard, focused, direction)
        if (inside != null && inside !== focused && isUnder(keyboard, inside)) return inside
        return when (key) {
            SidebarFocus.Key.Up -> searchEditor()?.takeIf { it.isFocusable } ?: focused
            SidebarFocus.Key.Down -> resultsList()?.takeIf { it.isShown } ?: focused
            SidebarFocus.Key.Left -> selectedHeaderView() ?: binding.headersContainer
            SidebarFocus.Key.Right, SidebarFocus.Key.Select -> focused
        }
    }

    private fun isSearchEditor(focused: View): Boolean {
        return focused === searchEditor()
    }

    private fun searchEditor(): EditText? {
        return binding.contentFrame.findViewById(androidx.leanback.R.id.lb_search_text_editor)
    }

    private fun resultsList(): View? {
        return binding.contentFrame.findViewById(androidx.leanback.R.id.container_list)
    }

    private fun isOuterSearchShortcut(focused: View?): Boolean = when (focused?.id) {
        R.id.search_voice -> true
        R.id.search_qr_shortcut -> !isFocusTarget(binding.contentFrame.findViewById(R.id.search_voice))
        else -> false
    }

    private fun mainFocusSearch(focused: View, direction: Int, key: SidebarFocus.Key): View {
        keyboardFocus(focused, direction, key)?.let { return it }
        if (key == SidebarFocus.Key.Left) {
            if (isOuterSearchShortcut(focused)) return selectedHeaderView() ?: binding.headersContainer
            if (focused.id == R.id.search_qr_shortcut) {
                return binding.contentFrame.findViewById(R.id.search_voice)
            }
        }
        if (key == SidebarFocus.Key.Down && isSearchEditor(focused)) {
            val english = binding.contentFrame.findViewById<View>(R.id.search_lang_en)
            if (english != null && english.isShown && english.isFocusable) return english
        }
        val next = SidebarFocus.nextPane(SidebarFocus.Pane.Main, key)
        val inside = FocusFinder.getInstance().findNextFocus(binding.contentFrame, focused, direction)
        if (next != SidebarFocus.Pane.Sidebar) {
            return if (inside != null && inside !== focused && isUnder(binding.contentFrame, inside)) {
                inside
            } else {
                focused
            }
        }
        if (inside != null && inside !== focused && isUnder(binding.contentFrame, inside)) return inside
        return selectedHeaderView() ?: binding.headersContainer
    }

    private fun allowMainPane() {
        pane = SidebarFocus.Pane.Main
        binding.contentFrame.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        setSearchFieldFocusable(true)
    }

    fun pullFocusIntoOpenTitle(keyCode: Int): Boolean {
        if (binding.overlayFrame.visibility == View.VISIBLE) return false
        when (SidebarFocus.keyForKeyCode(keyCode)) {
            SidebarFocus.Key.Up,
            SidebarFocus.Key.Down,
            SidebarFocus.Key.Right,
            SidebarFocus.Key.Select,
            -> Unit
            SidebarFocus.Key.Left, null -> return false
        }
        val page = openTitlePage() ?: return false
        val focused = currentFocus
        if (focused != null && isUnder(page, focused)) return false
        if (SidebarFocus.paneAfter(SidebarFocus.Arrival.TitleOpened) == SidebarFocus.Pane.Main) {
            allowMainPane()
        }
        if (!focusTitleControl(page)) {
            val token = titleFocusToken
            page.post {
                if (token != titleFocusToken || !page.isShown) return@post
                focusTitleControl(page)
            }
        }
        return true
    }

    fun restoreTitleFocus(page: View) {
        val token = titleFocusToken
        page.post {
            if (token != titleFocusToken || !page.isShown) return@post
            if (page.findFocus() != null) return@post
            if (SidebarFocus.paneAfter(SidebarFocus.Arrival.TitleOpened) == SidebarFocus.Pane.Main) {
                allowMainPane()
            }
            focusTitleControl(page)
        }
    }

    private fun showTitlePage(page: View) {
        if (SidebarFocus.paneAfter(SidebarFocus.Arrival.TitleOpened) != SidebarFocus.Pane.Main) return
        allowMainPane()
        val token = ++titleFocusToken
        page.post {
            if (token != titleFocusToken || !page.isAttachedToWindow || !page.isShown) return@post
            if (!focusTitleControl(page)) {
                page.post {
                    if (token != titleFocusToken || !page.isShown) return@post
                    focusTitleControl(page)
                }
            }
        }
    }

    private fun scheduleReturnFromTitle() {
        val token = ++titleFocusToken
        binding.browseFrame.post {
            if (token != titleFocusToken) return@post
            if (openTitlePage() != null) return@post
            val search = supportFragmentManager.findFragmentById(R.id.content_frame) as? TvSearchFragment
            if (search != null && !search.isHidden) {
                allowMainPane()
                if (search.focusResults()) return@post
            }
            if (SidebarFocus.paneAfter(SidebarFocus.Arrival.TitleClosed) == SidebarFocus.Pane.Sidebar) {
                leaveToSidebar()
            }
        }
    }

    private fun openTitlePage(): View? {
        val details = supportFragmentManager.findFragmentByTag(TITLE_BACK_STACK) as? ReleaseDetailsFragment
            ?: return null
        val page = details.view ?: return null
        if (!details.isAdded || details.isHidden || !page.isShown) return null
        return page
    }

    private fun focusTitleControl(page: View): Boolean {
        val target = preferredTitleControl(page) ?: return false
        val focused = target.requestFocus()
        if (focused) revealOnScreen(target)
        return focused
    }

    fun revealTitleFocus(page: View) {
        val token = titleFocusToken
        page.post {
            if (token != titleFocusToken || !page.isShown) return@post
            val focused = page.findFocus()
            if (focused == null) {
                if (SidebarFocus.paneAfter(SidebarFocus.Arrival.TitleOpened) == SidebarFocus.Pane.Main) {
                    allowMainPane()
                }
                focusTitleControl(page)
                return@post
            }
            revealOnScreen(focused)
        }
    }

    private fun revealOnScreen(target: View) {
        val token = titleFocusToken
        val scroll = scrollParent(target) ?: return
        val observer = scroll.viewTreeObserver
        val listener = object : ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                if (observer.isAlive) observer.removeOnGlobalLayoutListener(this)
                if (token != titleFocusToken || !target.isShown) return
                val desired = (offsetWithin(target, scroll) - scroll.height / 5).coerceAtLeast(0)
                if (scroll.scrollY != desired) scroll.scrollTo(0, desired)
            }
        }
        observer.addOnGlobalLayoutListener(listener)
        scroll.requestLayout()
    }

    private fun scrollParent(view: View): ScrollView? {
        var parent = view.parent
        while (parent is View) {
            if (parent is ScrollView) return parent
            parent = parent.parent
        }
        return null
    }

    private fun offsetWithin(child: View, ancestor: View): Int {
        var y = 0
        var current = child
        while (current !== ancestor) {
            y += current.top
            val parent = current.parent
            if (parent !is View) break
            current = parent
        }
        return y
    }

    private fun preferredTitleControl(page: View): View? {
        val play = page.findViewById<View>(R.id.details_play)
        val trailer = page.findViewById<View>(R.id.details_trailer)
        val audio = page.findViewById<ViewGroup>(R.id.details_audio_choices)
        val episodes = page.findViewById<ViewGroup>(R.id.details_episodes)
        val episode = firstEpisodePlay(episodes) ?: firstFocusable(episodes)
        return when (
            SidebarFocus.titleControl(
                playShown = isFocusTarget(play),
                trailerShown = isFocusTarget(trailer),
                audioShown = firstFocusable(audio) != null,
                episodeShown = episode != null,
            )
        ) {
            SidebarFocus.TitleControl.Play -> play
            SidebarFocus.TitleControl.Episode -> episode
            SidebarFocus.TitleControl.Trailer -> trailer
            SidebarFocus.TitleControl.Audio -> firstFocusable(audio)
            null -> firstFocusable(page)
        }
    }

    private fun isFocusTarget(view: View?): Boolean {
        return view != null && view.isShown && view.isFocusable && view.isEnabled
    }

    private fun firstEpisodePlay(root: View?): View? {
        if (root == null) return null
        if (EpisodeListView.isEpisodePlay(root) && isFocusTarget(root)) return root
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                firstEpisodePlay(root.getChildAt(index))?.let { return it }
            }
        }
        return null
    }

    private fun firstFocusable(root: View?): View? {
        if (root == null || root.visibility != View.VISIBLE) return null
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                firstFocusable(root.getChildAt(index))?.let { return it }
            }
        }
        return if (isFocusTarget(root)) root else null
    }

    private fun blockMainPane() {
        pane = SidebarFocus.Pane.Sidebar
        binding.contentFrame.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        setSearchFieldFocusable(false)
    }

    private fun focusMainEntry(): Boolean {
        allowMainPane()
        val content = supportFragmentManager.findFragmentById(R.id.content_frame)
        if (content is DownloadsFragment && content.focusList()) return true
        val editor = binding.contentFrame.findViewById<EditText>(
            androidx.leanback.R.id.lb_search_text_editor,
        )
        val tookEditor = editor != null && editor.isEnabled && editor.requestFocus()
        if (!tookEditor) binding.contentFrame.requestFocus()
        if (!binding.contentFrame.hasFocus()) {
            blockMainPane()
            focusSidebar()
            return false
        }
        if (tookEditor && editor?.isFocused == true) {
            editor.showSoftInputOnFocus = false
            val imm = getSystemService(InputMethodManager::class.java)
            editor.post { imm?.hideSoftInputFromWindow(editor.windowToken, 0) }
        }
        return true
    }

    internal fun leaveToSidebar() {
        blockMainPane()
        binding.contentFrame.clearFocus()
        focusSidebar()
    }

    internal fun focusSidebar() {
        if (binding.overlayFrame.visibility == View.VISIBLE) return
        val headers = supportFragmentManager.findFragmentById(R.id.headers_container) as? MainHeadersFragment
        if (headers?.focusSelectedHeader() == true) return
        binding.headersContainer.requestFocus()
    }

    private fun selectedHeaderView(): View? {
        val headers = supportFragmentManager.findFragmentById(R.id.headers_container) as? MainHeadersFragment
        return headers?.selectedHeaderView()
    }

    private fun setSearchFieldFocusable(allow: Boolean) {
        val root = binding.contentFrame
        root.findViewById<View>(androidx.leanback.R.id.lb_search_bar)?.apply {
            isFocusable = false
            isFocusableInTouchMode = false
        }
        root.findViewById<View>(androidx.leanback.R.id.lb_search_bar_speech_orb)?.apply {
            isFocusable = false
            isFocusableInTouchMode = false
            clearFocus()
        }
        root.findViewById<EditText>(androidx.leanback.R.id.lb_search_text_editor)?.apply {
            isFocusable = allow
            isFocusableInTouchMode = allow
            if (!allow) clearFocus()
        }
    }

    private fun isUnder(parent: View, child: View): Boolean {
        var current: View? = child
        while (current != null) {
            if (current === parent) return true
            current = current.parent as? View
        }
        return false
    }

    fun popOverlay(notifyDismiss: Boolean = false) {
        val frag = supportFragmentManager.findFragmentById(R.id.overlay_frame)
        val hadError = frag is ErrorStateFragment
        val requestKey = (frag as? ErrorStateFragment)?.resultRequestKey() ?: ErrorStateFragment.REQUEST_KEY
        frag?.let {
            supportFragmentManager.commit { remove(it) }
        }
        binding.overlayFrame.visibility = View.GONE
        if (notifyDismiss && hadError) {
            supportFragmentManager.setFragmentResult(
                requestKey,
                bundleOf(ErrorStateFragment.RESULT_DISMISSED to true),
            )
        }
    }

    companion object {
        const val EXTRA_PENDING_SEARCH_QUERY = "pending_search_query"
        const val EXTRA_PENDING_SECTION = "pending_section"
        const val EXTRA_FIND_ANOTHER_ERROR_MSG = "find_another_err_msg"
        const val EXTRA_FIND_ANOTHER_ERROR_ACTION = "find_another_err_action"
        const val EXTRA_FIND_ANOTHER_ERROR_RETRY = "find_another_err_retry"
        const val EXTRA_FIND_ANOTHER_QUERY = "find_another_query"
        const val EXTRA_FIND_ANOTHER_CLEAN_TITLE = "find_another_clean_title"
        const val EXTRA_FIND_ANOTHER_YEAR = "find_another_year"
        private const val TITLE_BACK_STACK = "release_details"
    }
}
