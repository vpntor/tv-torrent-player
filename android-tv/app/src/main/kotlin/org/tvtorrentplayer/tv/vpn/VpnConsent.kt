package org.tvtorrentplayer.tv.vpn

import android.content.Context
import android.content.Intent
import android.net.VpnService

fun prepareIntent(context: Context): Intent? = VpnService.prepare(context)

fun consentApplies(path: RuTrackerPath): Boolean = path == RuTrackerPath.TUN2SOCKS
