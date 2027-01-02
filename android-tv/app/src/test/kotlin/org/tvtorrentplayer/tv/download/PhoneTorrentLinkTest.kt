package org.tvtorrentplayer.tv.download

import java.net.InetAddress
import org.junit.Assert.*
import org.junit.Test
import org.tvtorrentplayer.tv.series.TorrentFileMeta

class PhoneTorrentLinkTest {
    private val hash = "a1".repeat(20)

    @Test fun readsUnicodeAndPreservesTrackersWithoutTreatingTheNameAsAPath() {
        val trackers = "&tr=udp%3A%2F%2Fexample.org%3A80&tr=https%3A%2F%2Fexample.com%2Fannounce%3Fa%3D1%26b%3D2"
        val input = "MAGNET:?dn=%D0%9A%D0%B8%D0%BD%D0%BE+%26+TV&XT=URN%3ABTIH%3A${hash.uppercase()}$trackers"
        val item = PhoneTorrentLink.parse(input) as PhoneTorrentLink.Magnet
        assertEquals(hash, item.hash)
        assertEquals("Кино & TV", item.name)
        assertEquals("magnet:?xt=urn:btih:$hash$trackers", item.uri)
    }

    @Test fun acceptsBase32AndHybridMagnets() {
        val link = "magnet:?xt=urn:btmh:1220" + "b".repeat(64) + "&xt=urn:btih:" + "7".repeat(32)
        assertEquals("f".repeat(40), (PhoneTorrentLink.parse(link) as PhoneTorrentLink.Magnet).hash)
    }

    @Test fun rejectsAmbiguousUnsupportedAndMalformedLinks() {
        val link = "magnet:?xt=urn:btih:$hash"
        for (invalid in listOf(
            "", "Title", "file:///tmp/file.torrent", "https://user:pw@example.org/x",
            "magnet:foo", "magnet:?xt=urn:btih:" + "0".repeat(40),
            "magnet:?xt=urn:btmh:1220" + "f".repeat(64), link.dropLast(1),
            "$link&dn=foo%00bar", "$link&tr=%zz", "$link&xt=urn:btih:" + "b".repeat(40),
            "$link&dn=" + "a".repeat(16384),
        )) assertNull(invalid.take(50), PhoneTorrentLink.parse(invalid))
    }

    @Test fun directLinksKeepSignedQueriesAndRefuseLocalDestinations() {
        val url = "https://example.org/film.torrent?arg=1%26token%3D2"
        assertEquals(url, (PhoneTorrentLink.parse(url) as PhoneTorrentLink.Direct).url.toString())
        for (ip in listOf("0.0.0.0", "127.0.0.1", "192.168.0.1", "10.0.0.1", "172.16.0.1",
            "100.64.0.1", "169.254.1.1", "::1", "fd00::2", "::ffff:127.0.0.1", "ff02::1")) {
            assertFalse(ip, DirectTorrentFile.isPublic(InetAddress.getByName(ip)))
        }
        assertTrue(DirectTorrentFile.isPublic(InetAddress.getByName("8.8.8.8")))
    }

    @Test fun fallsBackToVideoOrFolderWithoutInventingRowsForNonVideoTorrents() {
        val other = listOf(TorrentFileMeta(0, "readme.txt", 9), TorrentFileMeta(1, "Sample.mkv", 19))
        val movie = other + TorrentFileMeta(2, "Island/Island.S01E01.mp4", 50)
        val series = movie + TorrentFileMeta(3, "Island/Island.S01E02.mkv", 60)
        assertNull(phoneVideoTitle(other, "Title"))
        assertEquals("Island.S01E01", phoneVideoTitle(movie, null))
        assertEquals("Island", phoneVideoTitle(series, null))
        assertEquals("Острів", phoneVideoTitle(series, "Острів"))
    }
}
