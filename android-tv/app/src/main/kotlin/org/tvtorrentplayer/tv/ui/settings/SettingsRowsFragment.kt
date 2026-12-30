package org.tvtorrentplayer.tv.ui.settings

import android.os.Bundle
import android.view.View
import androidx.leanback.app.RowsSupportFragment
import androidx.leanback.widget.ArrayObjectAdapter
import androidx.leanback.widget.HeaderItem
import androidx.leanback.widget.ListRow
import androidx.leanback.widget.ListRowPresenter
import androidx.leanback.widget.OnItemViewClickedListener
import androidx.leanback.widget.Presenter
import androidx.leanback.widget.PresenterSelector
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.tvtorrentplayer.tv.BuildConfig
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.data.AppSettings
import org.tvtorrentplayer.tv.data.ReleaseQualityMode
import org.tvtorrentplayer.tv.download.DeviceVolumes
import org.tvtorrentplayer.tv.download.NodeDownloadClient
import org.tvtorrentplayer.tv.download.LocalSpace
import org.tvtorrentplayer.tv.download.SaveTarget
import org.tvtorrentplayer.tv.download.SaveTargetChoice
import org.tvtorrentplayer.tv.download.StorageLine
import org.tvtorrentplayer.tv.parse.GeminiAlias
import org.tvtorrentplayer.tv.parse.ParseModelProvider
import org.tvtorrentplayer.tv.model.NodeStatus
import org.tvtorrentplayer.tv.vpn.ProbeResult
import org.tvtorrentplayer.tv.vpn.RuTrackerPath
import org.tvtorrentplayer.tv.vpn.TunnelOrchestrator
import org.tvtorrentplayer.tv.vpn.TunnelStatus
import org.tvtorrentplayer.tv.cloudflare.CloudflareClearanceActivity
import org.tvtorrentplayer.tv.MainActivity
import org.tvtorrentplayer.tv.ui.search.AudioFilterHeading
import org.tvtorrentplayer.tv.vpn.prepareIntent

class SettingsRowsFragment : RowsSupportFragment() {

    private var currentSettings: AppSettings? = null
    private var sessionLimitDays = 0
    private var space: LocalSpace? = null
    private var probeResult: ProbeResult? = null
    private var probedDeviceMimes: Collection<String>? = null
    private var deviceCodecJob: Job? = null
    private var nodeFreeBytes: Long? = null
    private var nodeFreeFor: String? = null
    private var nodeFreeJob: Job? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        adapter = ArrayObjectAdapter(ListRowPresenter())

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                val app = TvApplication.from(requireContext())
                launch {
                    app.ruTrackerSessionStore.limitDays.collect { days ->
                        if (days != sessionLimitDays) {
                            sessionLimitDays = days
                            currentSettings?.let { rebuildRows(it, app.nodeRepository.status.value) }
                        }
                    }
                }
                launch {
                    app.volumeRevision.collect {
                        space = DeviceVolumes.space(app)
                        currentSettings?.let { rebuildRows(it, app.nodeRepository.status.value) }
                    }
                }
                launch {
                    app.settingsRepository.settings.collect { settings ->
                        currentSettings = settings
                        rebuildRows(settings, app.nodeRepository.status.value)
                    }
                }
                launch {
                    app.nodeRepository.status.collect { status ->
                        currentSettings?.let { rebuildRows(it, status) }
                    }
                }
            }
        }

        onItemViewClickedListener = OnItemViewClickedListener { _, item, _, _ ->
            val action = item as? SettingAction ?: return@OnItemViewClickedListener
            val settings = currentSettings ?: return@OnItemViewClickedListener
            when (action.id) {
                ID_UPDATES -> open(UpdatesFragment())
                ID_RUTRACKER_SIGN_IN -> (activity as? MainActivity)?.openRuTrackerSignIn()
                ID_SESSION_LIMIT -> requireActivity().supportFragmentManager.beginTransaction()
                    .replace(R.id.content_frame, SessionLimitFragment.newInstance(sessionLimitDays))
                    .addToBackStack(null)
                    .commit()
                ID_CLOUDFLARE -> startActivity(CloudflareClearanceActivity.intent(requireContext()))
                ID_OFFICIAL_PROXY -> requireActivity().supportFragmentManager.beginTransaction()
                    .replace(
                        R.id.content_frame,
                        BooleanToggleGuidedFragment.newInstance(
                            BooleanToggleGuidedFragment.SETTING_OFFICIAL_PROXY,
                            getString(R.string.settings_official_proxy),
                            getString(R.string.settings_official_proxy_desc),
                            settings.officialProxyEnabled,
                        ),
                    )
                    .addToBackStack(null)
                    .commit()
                ID_SEARCH_VIA_HOME_NODE -> requireActivity().supportFragmentManager.beginTransaction()
                    .replace(
                        R.id.content_frame,
                        BooleanToggleGuidedFragment.newInstance(
                            BooleanToggleGuidedFragment.SETTING_SEARCH_VIA_HOME_NODE,
                            getString(R.string.settings_search_via_home_node),
                            getString(R.string.settings_search_via_home_node_desc),
                            settings.searchViaHomeNode,
                        ),
                    )
                    .addToBackStack(null)
                    .commit()
                ID_MIN_SEEDERS -> requireActivity().supportFragmentManager.beginTransaction()
                    .replace(R.id.content_frame, MinSeedersGuidedFragment.newInstance(settings.minSeeders))
                    .addToBackStack(null)
                    .commit()
                ID_MAX_SIZE -> requireActivity().supportFragmentManager.beginTransaction()
                    .replace(
                        R.id.content_frame,
                        ReleaseQualityGuidedFragment.newInstance(settings.releaseQuality.name),
                    )
                    .addToBackStack(null)
                    .commit()
                ID_AUDIO -> requireActivity().supportFragmentManager.beginTransaction()
                    .replace(R.id.content_frame, AudioLanguagesFragment.newInstance(settings.audioLanguageCodes))
                    .addToBackStack(null)
                    .commit()
                ID_HOME_NODE -> requireActivity().supportFragmentManager.beginTransaction()
                    .replace(R.id.content_frame, HomeNodeGuidedFragment.newInstance(settings.homeNodeAddressRaw))
                    .addToBackStack(null)
                    .commit()
                ID_RUTRACKER_PATH -> requireActivity().supportFragmentManager.beginTransaction()
                    .replace(
                        R.id.content_frame,
                        RuTrackerPathGuidedFragment.newInstance(settings.ruTrackerPath.name),
                    )
                    .addToBackStack(null)
                    .commit()
                ID_UPSTREAM -> requireActivity().supportFragmentManager.beginTransaction()
                    .replace(
                        R.id.content_frame,
                        UpstreamGuidedFragment.newInstance(
                            settings.upstreamType.name,
                            settings.upstreamHost,
                            settings.upstreamPort,
                            settings.upstreamUsername,
                            settings.upstreamPassword.isNotEmpty(),
                        ),
                    )
                    .addToBackStack(null)
                    .commit()
                ID_TUNNEL_STATUS -> onTunnelStatusClick(settings)
                ID_UI_LANG -> requireActivity().supportFragmentManager.beginTransaction()
                    .replace(R.id.content_frame, UiLanguageFragment.newInstance(settings.uiLanguageTag))
                    .addToBackStack(null)
                    .commit()
                ID_TMDB -> requireActivity().supportFragmentManager.beginTransaction()
                    .replace(R.id.content_frame, TmdbKeyGuidedFragment.newInstance())
                    .addToBackStack(null)
                    .commit()
                ID_PARSE_MODEL -> open(ParseModelGuidedFragment.newInstance(settings.parseModelProvider))
                ID_OPENAI -> open(
                    KeyEntryChoiceFragment.openai(
                        settings.openAiBaseUrl,
                        settings.openAiApiKey,
                        settings.openAiModel,
                        getString(R.string.settings_parse_openai),
                    ),
                )
                ID_GEMINI -> open(
                    KeyEntryChoiceFragment.gemini(
                        settings.geminiApiKey,
                        settings.geminiModelId,
                        getString(R.string.settings_parse_gemini),
                    ),
                )
                ID_SHARE_PARSE -> open(ShareParseGuidedFragment.newInstance(settings.shareParseKnowledge))
                ID_STORAGE -> openStorage(settings)
            }
        }
    }

    private fun rebuildRows(settings: AppSettings, nodeStatus: NodeStatus) {
        val rows = ArrayObjectAdapter(SettingsRowPresenterSelector())

        val primary = ArrayObjectAdapter(SettingCardPresenter(requireContext()))
        primary.add(
            SettingAction(
                ID_RUTRACKER_SIGN_IN,
                getString(R.string.settings_rutracker_sign_in),
                getString(R.string.settings_rutracker_sign_in_desc),
            ),
        )
        primary.add(
            SettingAction(
                ID_UPDATES,
                getString(R.string.update_title),
                getString(R.string.settings_version, org.tvtorrentplayer.tv.update.installedLabel),
            ),
        )
        primary.add(
            SettingAction(
                ID_CLOUDFLARE,
                getString(R.string.settings_cloudflare),
                getString(R.string.settings_cloudflare_desc),
            ),
        )
        val officialProxyState = if (settings.officialProxyEnabled) {
            getString(R.string.settings_toggle_on)
        } else {
            getString(R.string.settings_toggle_off)
        }
        primary.add(
            SettingAction(
                ID_OFFICIAL_PROXY,
                OfficialProxyLabel.line(
                    getString(R.string.settings_official_proxy),
                    officialProxyState,
                ),
                officialProxyState,
            ),
        )
        primary.add(
            SettingAction(
                ID_SESSION_LIMIT,
                getString(R.string.session_limit),
                if (sessionLimitDays > 0) getString(R.string.session_limit_value, sessionLimitDays)
                else getString(R.string.session_unlimited),
            ),
        )
        val model = ArrayObjectAdapter(SettingCardPresenter(requireContext()))
        model.add(
            SettingAction(
                ID_PARSE_MODEL,
                ParseModelCardLabel.line(
                    getString(R.string.settings_parse_model),
                    parseModelSubtitle(settings),
                ),
                parseModelSubtitle(settings),
            ),
        )
        model.add(
            SettingAction(
                ID_OPENAI,
                OpenAiCardLabel.line(
                    getString(R.string.settings_parse_openai),
                    settings.openAiBaseUrl,
                ),
                settings.openAiBaseUrl,
            ),
        )
        val geminiModelId = GeminiAlias.fromModelId(settings.geminiModelId).modelId
        model.add(
            SettingAction(
                ID_GEMINI,
                GeminiCardLabel.line(
                    getString(R.string.settings_parse_gemini),
                    geminiModelId,
                ),
                geminiModelId,
            ),
        )
        val shareParseState = if (settings.shareParseKnowledge) {
            getString(R.string.settings_toggle_on)
        } else {
            getString(R.string.settings_toggle_off)
        }
        model.add(
            SettingAction(
                ID_SHARE_PARSE,
                ShareParseLabel.line(
                    getString(R.string.settings_share_parse),
                    shareParseState,
                ),
                shareParseState,
            ),
        )
        rows.add(
            ListRow(
                HeaderItem(
                    0,
                    ProxyHeading.line(
                        getString(R.string.settings_title),
                        getString(R.string.proxy_status, officialProxyState),
                    ),
                ),
                primary,
            ),
        )
        rows.add(
            ListRow(
                HeaderItem(
                    3,
                    ParseHeading.line(
                        getString(R.string.settings_parse_header),
                        parseModelSubtitle(settings),
                    ),
                ),
                model,
            ),
        )

        val advanced = ArrayObjectAdapter(SettingCardPresenter(requireContext()))
        val searchViaHomeNodeState = if (settings.searchViaHomeNode) {
            getString(R.string.settings_toggle_on)
        } else {
            getString(R.string.settings_toggle_off)
        }
        advanced.add(
            SettingAction(
                ID_SEARCH_VIA_HOME_NODE,
                HomeNodeToggleLabel.line(
                    getString(R.string.settings_search_via_home_node),
                    searchViaHomeNodeState,
                ),
                searchViaHomeNodeState,
            ),
        )
        advanced.add(
            SettingAction(
                ID_HOME_NODE,
                HomeNodeCardLabel.line(
                    getString(R.string.settings_home_node),
                    settings.homeNodeAddressRaw,
                ),
                settings.homeNodeAddressRaw.ifEmpty { "—" },
            ),
        )
        val ruTrackerPathName = settings.ruTrackerPath.name.lowercase()
        advanced.add(
            SettingAction(
                ID_RUTRACKER_PATH,
                PathCardLabel.line(
                    getString(R.string.settings_rutracker_path),
                    ruTrackerPathName,
                ),
                ruTrackerPathName,
            ),
        )
        val upstreamSubtitle = if (settings.upstreamHost.isEmpty()) {
            getString(R.string.settings_upstream_not_set)
        } else {
            "${settings.upstreamType.name.lowercase()} ${settings.upstreamHost}:${settings.upstreamPort}"
        }
        advanced.add(
            SettingAction(
                ID_UPSTREAM,
                UpstreamCardLabel.line(
                    getString(R.string.settings_upstream),
                    upstreamSubtitle,
                ),
                upstreamSubtitle,
            ),
        )
        advanced.add(
            SettingAction(
                ID_TUNNEL_STATUS,
                getString(R.string.settings_tunnel_status),
                tunnelSubtitle(),
            ),
        )
        rows.add(
            ListRow(
                HeaderItem(
                    1,
                    AdvancedHeading.line(
                        getString(R.string.settings_advanced_header),
                        settings.homeNodeAddressRaw.takeIf { settings.searchViaHomeNode || settings.saveTargetRaw == "home_node" }.orEmpty(),
                    ),
                ),
                advanced,
            ),
        )

        val filters = ArrayObjectAdapter(SettingCardPresenter(requireContext()))
        filters.add(
            SettingAction(
                ID_MIN_SEEDERS,
                getString(R.string.settings_min_seeders),
                MinSeedersLabel.line(
                    settings.minSeeders,
                    getString(R.string.search_card_seeders, settings.minSeeders),
                ),
            ),
        )
        val qualityDetail = qualityDetail(settings.releaseQuality)
        filters.add(
            SettingAction(
                ID_MAX_SIZE,
                MaxSizeCardLabel.line(
                    getString(R.string.settings_quality),
                    qualityDetail,
                ),
                qualityDetail,
            ),
        )
        val saveTarget = SaveTargetChoice.resolve(
            stored = settings.saveTargetRaw,
            usbMounted = space?.usbMounted == true,
        )
        val freeBytes = storageFreeBytes(settings, saveTarget)
        val storageName = if (saveTarget == SaveTarget.USB && freeBytes == null) getString(R.string.storage_missing)
            else storageName(saveTarget)
        filters.add(
            SettingAction(
                ID_STORAGE,
                getString(R.string.settings_storage),
                StorageLine.subtitle(storageName, freeBytes),
            ),
        )
        val audioLanguagesLine = SettingsAudioLine.line(
            settings.audioLanguageCodes.map { audioLanguageLabel(it) },
        )
        filters.add(
            SettingAction(
                ID_AUDIO,
                AudioLanguagesCardLabel.line(
                    getString(R.string.settings_audio_languages),
                    audioLanguagesLine,
                ),
                audioLanguagesLine,
            ),
        )
        val uiLanguageName = when (settings.uiLanguageTag) {
            "ru" -> getString(R.string.settings_language_ru)
            "uk" -> getString(R.string.settings_language_uk)
            else -> getString(R.string.settings_language_en)
        }
        filters.add(
            SettingAction(
                ID_UI_LANG,
                UiLanguageCardLabel.line(
                    getString(R.string.settings_ui_language),
                    uiLanguageName,
                ),
                uiLanguageName,
            ),
        )
        val tmdbState = if (settings.tmdbApiKey.isBlank()) {
            getString(R.string.settings_tmdb_missing)
        } else {
            getString(R.string.settings_tmdb_saved)
        }
        filters.add(
            SettingAction(
                ID_TMDB,
                TmdbKeyLabel.line(getString(R.string.settings_tmdb), tmdbState),
                tmdbState,
            ),
        )
        if (settings.searchViaHomeNode && settings.lastWorkingNodeBaseUrl.isNotEmpty()) {
            filters.add(
                SettingAction(
                    ID_LAST_WORKING,
                    getString(R.string.settings_last_working, settings.lastWorkingNodeBaseUrl),
                    "",
                ),
            )
        }
        if (settings.searchViaHomeNode && nodeStatus == NodeStatus.AuthRequired) {
            filters.add(
                SettingAction(
                    ID_SIGN_IN_HINT,
                    getString(R.string.settings_sign_in_hint),
                    "",
                ),
            )
        }
        rows.add(
            ListRow(
                HeaderItem(
                    2,
                    AudioFilterHeading.line(
                        getString(R.string.settings_audio_languages),
                        settings.audioLanguageCodes.map { audioLanguageLabel(it) },
                    ),
                ),
                filters,
            ),
        )

        val version = ArrayObjectAdapter(VersionCardPresenter())
        version.add(
            VersionLabel(
                getString(
                    R.string.settings_version,
                    "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                ),
            ),
        )
        rows.add(ListRow(version))

        val mimes = probedDeviceMimes
        if (mimes != null) {
            val names = DeviceCodecLine.names(mimes)
            if (names.isNotBlank()) {
                val codecs = ArrayObjectAdapter(VersionCardPresenter())
                codecs.add(
                    VersionLabel(getString(R.string.settings_device_codecs, names)),
                )
                rows.add(ListRow(codecs))
            }
        }

        adapter = rows
        if (probedDeviceMimes == null && deviceCodecJob?.isActive != true) {
            deviceCodecJob = viewLifecycleOwner.lifecycleScope.launch {
                val loaded = TvApplication.from(requireContext())
                    .codecCapabilitiesStore
                    .getOrProbe()
                    .mimeTypes
                probedDeviceMimes = loaded
                if (DeviceCodecLine.names(loaded).isBlank() || !isAdded) return@launch
                val settings = currentSettings ?: return@launch
                rebuildRows(
                    settings,
                    TvApplication.from(requireContext()).nodeRepository.status.value,
                )
            }
        }
    }

    private fun audioLanguageLabel(code: String): String = when (code) {
        "ru" -> getString(R.string.lang_name_ru)
        "en" -> getString(R.string.lang_name_en)
        "uk" -> getString(R.string.lang_name_uk)
        "de" -> getString(R.string.lang_name_de)
        "fr" -> getString(R.string.lang_name_fr)
        "es" -> getString(R.string.lang_name_es)
        "it" -> getString(R.string.lang_name_it)
        "ja" -> getString(R.string.lang_name_ja)
        "ko" -> getString(R.string.lang_name_ko)
        "zh" -> getString(R.string.lang_name_zh)
        else -> code
    }

    private fun open(fragment: androidx.fragment.app.Fragment) {
        requireActivity().supportFragmentManager.beginTransaction()
            .replace(R.id.content_frame, fragment)
            .addToBackStack(null)
            .commit()
    }

    private fun parseModelSubtitle(settings: AppSettings): String {
        return when (settings.parseModelProvider) {
            ParseModelProvider.OFF -> getString(R.string.settings_parse_off)
            ParseModelProvider.CURSOR_SDK -> getString(R.string.settings_parse_cursor)
            ParseModelProvider.OPENAI_COMPATIBLE -> getString(R.string.settings_parse_openai)
            ParseModelProvider.GEMINI -> getString(R.string.settings_parse_gemini)
        }
    }

    private fun tunnelSubtitle(): String {
        val snap = TunnelStatus.latest
        val jsonUp = snap.tunnelUp && snap.tunIfname.isNotEmpty()
        val line = "${snap.searchPath} tunnel_up=$jsonUp tun_ifname=${snap.tunIfname}"
        val probe = probeResult ?: return line
        return "$line status=${probe.statusCode} bytes=${probe.bytes} latencyMs=${probe.latencyMs}"
    }

    private fun onTunnelStatusClick(settings: AppSettings) {
        val snap = TunnelStatus.latest
        val jsonUp = snap.tunnelUp && snap.tunIfname.isNotEmpty()
        if (settings.ruTrackerPath == RuTrackerPath.TUN2SOCKS &&
            (prepareIntent(requireContext()) != null || !jsonUp)
        ) {
            TunnelOrchestrator.retryConsent()
            return
        }
        TunnelOrchestrator.runSearchProbe { result ->
            probeResult = result
            val current = currentSettings ?: return@runSearchProbe
            if (!isAdded) return@runSearchProbe
            rebuildRows(current, TvApplication.from(requireContext()).nodeRepository.status.value)
        }
    }

    data class SettingAction(val id: Int, val title: String, val subtitle: String)

    private class VersionLabel(val text: String)

    private class VersionCardPresenter : Presenter() {
        override fun onCreateViewHolder(parent: android.view.ViewGroup): ViewHolder {
            val view = android.view.LayoutInflater.from(parent.context)
                .inflate(R.layout.item_setting_row, parent, false)
            clearFocus(view)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(viewHolder: ViewHolder, item: Any?) {
            val label = item as VersionLabel
            val root = viewHolder.view
            clearFocus(root)
            root.findViewById<android.widget.TextView>(R.id.setting_title).text = label.text
            root.findViewById<android.widget.TextView>(R.id.setting_subtitle).visibility =
                android.view.View.GONE

            root.post { clearFocus(root) }
        }

        override fun onUnbindViewHolder(viewHolder: ViewHolder) {}

        private fun clearFocus(view: android.view.View) {
            view.setOnClickListener(null)
            view.isClickable = false
            view.isFocusable = false
            view.isFocusableInTouchMode = false
        }
    }

    private class VersionListRowPresenter : ListRowPresenter() {
        override fun initializeRowViewHolder(holder: androidx.leanback.widget.RowPresenter.ViewHolder) {
            super.initializeRowViewHolder(holder)
            blockFocus(holder)
        }

        override fun onBindRowViewHolder(holder: androidx.leanback.widget.RowPresenter.ViewHolder, item: Any) {
            super.onBindRowViewHolder(holder, item)
            blockFocus(holder)
        }

        private fun blockFocus(holder: androidx.leanback.widget.RowPresenter.ViewHolder) {
            val rowHolder = holder as ListRowPresenter.ViewHolder
            rowHolder.view.isFocusable = false
            rowHolder.view.isFocusableInTouchMode = false
            rowHolder.gridView.isFocusable = false
            rowHolder.gridView.isFocusableInTouchMode = false
            rowHolder.gridView.descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
        }
    }

    private class SettingsRowPresenterSelector : PresenterSelector() {
        private val settingsRows = ListRowPresenter()
        private val versionRow = VersionListRowPresenter()

        override fun getPresenter(item: Any): Presenter {
            val row = item as? ListRow
            val adapter = row?.adapter
            val first = if (adapter != null && adapter.size() > 0) adapter.get(0) else null
            return if (first is VersionLabel) versionRow else settingsRows
        }

        override fun getPresenters(): Array<Presenter> = arrayOf(settingsRows, versionRow)
    }

    private class SettingCardPresenter(private val ctx: android.content.Context) : Presenter() {
        override fun onCreateViewHolder(parent: android.view.ViewGroup): ViewHolder {
            val view = android.view.LayoutInflater.from(parent.context)
                .inflate(R.layout.item_setting_row, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(viewHolder: ViewHolder, item: Any?) {
            val action = item as SettingAction
            val root = viewHolder.view
            root.findViewById<android.widget.TextView>(R.id.setting_title).text = action.title
            val subtitle = root.findViewById<android.widget.TextView>(R.id.setting_subtitle)
            val showSub = action.subtitle.isNotEmpty() &&
                action.id != ID_SIGN_IN_HINT &&
                action.id != ID_LAST_WORKING
            if (showSub) {
                subtitle.visibility = android.view.View.VISIBLE
                subtitle.text = action.subtitle
            } else {
                subtitle.visibility = android.view.View.GONE
            }
        }

        override fun onUnbindViewHolder(viewHolder: ViewHolder) {}
    }

    private fun openStorage(settings: AppSettings) {
        val node = if (settings.saveTargetRaw == "home_node") storageFreeBytes(settings, SaveTarget.HOME_NODE) else null
        open(StorageGuidedFragment.newInstance(settings.saveTargetRaw, node))
    }

    private fun storageFreeBytes(settings: AppSettings, target: SaveTarget): Long? {
        return when (target) {
            SaveTarget.TV -> space?.tv
            SaveTarget.USB -> space?.usb
            SaveTarget.HOME_NODE -> {
                if (nodeFreeFor != settings.homeNodeAddressRaw) {
                    nodeFreeFor = settings.homeNodeAddressRaw
                    nodeFreeBytes = null
                }
                if (nodeFreeBytes == null) requestNodeFree()
                nodeFreeBytes?.takeIf { it >= 0L }
            }
        }
    }

    private fun requestNodeFree() {
        if (nodeFreeJob?.isActive == true) return
        nodeFreeJob = viewLifecycleOwner.lifecycleScope.launch {
            val app = TvApplication.from(requireContext())
            val base = app.nodeRepository.configuredBaseUrl.value
            val bytes = if (base.isNullOrBlank()) {
                -1L
            } else {
                NodeDownloadClient().storage(base)?.freeBytes ?: -1L
            }
            if (bytes == nodeFreeBytes) return@launch
            nodeFreeBytes = bytes
            currentSettings?.let { rebuildRows(it, app.nodeRepository.status.value) }
        }
    }

    private fun storageName(target: SaveTarget): String = when (target) {
        SaveTarget.TV -> getString(R.string.settings_storage_tv)
        SaveTarget.USB -> getString(R.string.settings_storage_usb)
        SaveTarget.HOME_NODE -> getString(R.string.settings_storage_home)
    }

    private fun qualityDetail(mode: ReleaseQualityMode): String = when (mode) {
        ReleaseQualityMode.LIGHTER -> getString(R.string.settings_quality_lighter)
        ReleaseQualityMode.DISC -> getString(R.string.settings_quality_disc)
        ReleaseQualityMode.ORDINARY -> getString(R.string.settings_quality_ordinary)
    }

    companion object {
        const val ID_MIN_SEEDERS = 1
        const val ID_MAX_SIZE = 7
        const val ID_AUDIO = 2
        const val ID_HOME_NODE = 3
        const val ID_UI_LANG = 4
        const val ID_LAST_WORKING = 5
        const val ID_SIGN_IN_HINT = 6
        const val ID_RUTRACKER_PATH = 8
        const val ID_UPSTREAM = 9
        const val ID_TUNNEL_STATUS = 10
        const val ID_OFFICIAL_PROXY = 11
        const val ID_SEARCH_VIA_HOME_NODE = 12
        const val ID_RUTRACKER_SIGN_IN = 13
        const val ID_CLOUDFLARE = 14
        const val ID_PARSE_MODEL = 15
        const val ID_OPENAI = 16
        const val ID_GEMINI = 17
        const val ID_SHARE_PARSE = 18
        const val ID_TMDB = 19
        const val ID_STORAGE = 20
        const val ID_SESSION_LIMIT = 21
        const val ID_UPDATES = 22
    }
}
