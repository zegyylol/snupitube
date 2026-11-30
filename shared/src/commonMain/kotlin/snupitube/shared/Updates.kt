package snupitube.shared

/** Regras da atualização pelo GitHub Releases (sem rede: quem baixa o JSON é o app). */
object Updates {
    const val RELEASES_API = "https://api.github.com/repos/zegyylol/snupitube/releases?per_page=10"

    /** "v0.10.0" é mais novo que "0.9.3"? Sufixos como "-debug" são ignorados. */
    fun isNewer(tag: String, current: String): Boolean {
        val a = numbers(tag)
        val b = numbers(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun numbers(version: String): List<Int> =
        version.trim().removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }

    /** APK da primeira arquitetura que o celular suporta (a ordem de [abis] é a de preferência do Android). */
    fun pickApk(assetNames: List<String>, abis: List<String>): String? =
        abis.firstNotNullOfOrNull { abi -> assetNames.firstOrNull { it.endsWith("-$abi.apk") } }
}
