package org.tvtorrentplayer.tv.download

import com.frostwire.jlibtorrent.SessionManager
import com.frostwire.jlibtorrent.SettingsPack
import com.frostwire.jlibtorrent.swig.address
import com.frostwire.jlibtorrent.swig.error_code
import com.frostwire.jlibtorrent.swig.ip_filter
import com.frostwire.jlibtorrent.swig.settings_pack

internal object RollingBufferNetwork {
    fun configure(manager: SessionManager) {

        fun ip(value: String) = address.from_string(value, error_code())
        val classes = ip_filter()
        classes.add_rule(ip("0.0.0.0"), ip("255.255.255.255"), 1L)
        classes.add_rule(ip("::"), ip("ffff:ffff:ffff:ffff:ffff:ffff:ffff:ffff"), 1L)
        manager.swig().set_peer_class_filter(classes)
        val pack = SettingsPack()
        pack.setInteger(settings_pack.int_types.choking_algorithm.swigValue(), settings_pack.choking_algorithm_t.fixed_slots_choker.swigValue())
        pack.setInteger(settings_pack.int_types.unchoke_slots_limit.swigValue(), 0)

        pack.setInteger(settings_pack.int_types.allowed_fast_set_size.swigValue(), 0)
        manager.applySettings(pack)
    }
}
