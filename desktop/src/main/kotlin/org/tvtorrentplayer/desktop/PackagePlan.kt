package org.tvtorrentplayer.desktop

enum class PackageFormat {
    Deb,
    Msi,
    Dmg,
}

object PackagePlan {

    fun format(os: DesktopOs, arch: String): PackageFormat? {
        val family = family(arch) ?: return null
        return when (os) {
            DesktopOs.Linux -> PackageFormat.Deb
            DesktopOs.Windows -> PackageFormat.Msi
            DesktopOs.Mac -> if (family == ARM64) PackageFormat.Dmg else null
        }
    }

    fun buildsHere(targetOs: DesktopOs, targetArch: String, hostOs: DesktopOs, hostArch: String): Boolean {
        if (format(targetOs, targetArch) == null) return false
        val targetFamily = family(targetArch) ?: return false
        val hostFamily = family(hostArch) ?: return false
        return targetOs == hostOs && targetFamily == hostFamily
    }

    private fun family(arch: String): String? {
        val name = arch.trim().lowercase()
        return when {
            name == "amd64" || name == "x86_64" || name == "x64" -> X64
            name == "aarch64" || name == "arm64" -> ARM64
            else -> null
        }
    }

    private const val X64 = "x64"
    private const val ARM64 = "arm64"
}
