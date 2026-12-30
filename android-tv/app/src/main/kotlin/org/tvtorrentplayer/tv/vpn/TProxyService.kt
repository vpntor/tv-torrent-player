package hev.htproxy

import kotlin.jvm.JvmStatic

object TProxyService {
    @Volatile
    private var loaded = false

    fun ensureLoaded() {
        if (loaded) {
            return
        }
        synchronized(this) {
            if (!loaded) {
                System.loadLibrary("hev-socks5-tunnel")
                loaded = true
            }
        }
    }

    fun isLoaded(): Boolean = loaded

    @JvmStatic
    external fun TProxyStartService(config_path: String, fd: Int): Boolean

    @JvmStatic
    external fun TProxyStopService(): Boolean

    @JvmStatic
    external fun TProxyIsRunning(): Boolean

    @JvmStatic
    external fun TProxyGetStats(): LongArray
}
