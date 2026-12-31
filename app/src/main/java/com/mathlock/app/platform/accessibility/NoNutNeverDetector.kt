package com.mathlock.app.platform.accessibility

import java.io.InputStream

/**
 * Pure Kotlin detector for "No Nut Never" adult-website filtering via Accessibility.
 *
 * Design choices:
 * - Does NOT block incognito/private tabs by themselves.
 * - Inspects ONLY browser URL/address-bar nodes (never full webpage content or other apps).
 * - Combines O(1) exact/subdomain HashSet matching from `assets/adult_domains.txt` with
 *   mirror-resistant brand-stem matching (e.g., `xhamster.desi`, `xhamster1.com`,
 *   `m.pornhub.org`, `xvideos42.es`) and a false-positive safety allowlist.
 */
object NoNutNeverDetector {

    @Volatile
    private var loadedDomains: Set<String> = emptySet()

    const val MAX_URL_BAR_INSPECTED_NODES = 120
    const val MAX_URL_BAR_TREE_DEPTH = 14

    /**
     * Explicit known browser packages supplemented by dynamic discovery from
     * [ChallengeAntiCheatMatcher.getCachedBrowsers].
     */
    val KNOWN_BROWSER_PACKAGES: Set<String> = setOf(
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.chrome.canary",
        "com.brave.browser",
        "com.brave.browser_beta",
        "com.brave.browser_nightly",
        "org.mozilla.firefox",
        "org.mozilla.firefox_beta",
        "org.mozilla.fenix",
        "org.mozilla.focus",
        "org.mozilla.klar",
        "us.spotco.fennec_dos",
        "com.microsoft.emmx",
        "com.sec.android.app.sbrowser",
        "com.sec.android.app.sbrowser.beta",
        "com.opera.browser",
        "com.opera.mini.native",
        "com.opera.gx",
        "com.opera.touch",
        "com.duckduckgo.mobile.android",
        "com.vivaldi.browser",
        "com.kiwibrowser.browser",
        "com.yandex.browser",
        "com.ecosia.android",
        "org.torproject.torbrowser",
        "mark.via.gp",
        "com.cloudmosa.puffinFree",
        "mobi.mgeek.TunnyBrowser",
        "com.UCMobile.intl",
        "com.heytap.browser",
        "com.mi.globalbrowser",
        "com.android.browser"
    )

    private val BROWSER_PACKAGE_TOKENS: List<String> = listOf(
        "browser",
        "chrome",
        "firefox",
        "fenix",
        "brave",
        "opera",
        "duckduckgo",
        "sbrowser",
        "vivaldi",
        "kiwibrowser",
        "yandex",
        "ecosia",
        "torproject",
        "emmx"
    )

    /**
     * Lowercased resource-id names/suffixes corresponding to browser address/URL bars.
     * Matching strictly against these IDs avoids reading webpage text fields or chat inputs.
     */
    val URL_BAR_VIEW_ID_TOKENS: Set<String> = setOf(
        ":id/url_bar",
        ":id/omnibox_url_bar",
        ":id/url_field",
        ":id/url_text",
        ":id/url_edit",
        ":id/url_bar_title",
        ":id/mozac_browser_toolbar_url_view",
        ":id/mozac_browser_toolbar_edit_url_view",
        ":id/location_bar_edit_text",
        ":id/location_bar_text_view",
        ":id/omnibartextinput",
        ":id/omnibar_text_input",
        ":id/bro_omnibar_address_title_text",
        ":id/address_bar",
        ":id/input_url",
        ":id/search_box_text"
    )

    /**
     * Subdomain/prefix labels ignored when evaluating brand stems.
     */
    private val IGNORED_HOST_LABELS: Set<String> = setOf(
        "www", "m", "mobile", "amp", "en", "es", "fr", "de", "hi", "in",
        "jp", "pt", "ru", "it", "nl", "pl", "tr", "ar", "ko", "zh",
        "cdn", "api", "static", "img", "images", "media", "video", "videos",
        "v", "go", "link", "app", "web", "wap", "touch", "beta", "old", "new"
    )

    /**
     * Benign domains/roots never blocked by brand-stem or suffix checks.
     */
    val SAFE_HOST_ALLOWLIST: Set<String> = setOf(
        "google.com",
        "google.co.in",
        "duckduckgo.com",
        "bing.com",
        "yahoo.com",
        "wikipedia.org",
        "github.com",
        "stackoverflow.com",
        "youtube.com",
        "youtu.be",
        "android.com",
        "cloudflare.com",
        "one.one.one.one",
        "cleanbrowsing.org",
        "nhs.uk",
        "plannedparenthood.org",
        "essex.ac.uk",
        "sussex.ac.uk",
        "middlesex.gov.uk",
        "analysis.com",
        "classic.com",
        "cocktails.com"
    )

    /**
     * Unambiguous adult brand stems matched after stripping digits, hyphens, and underscores.
     * Catches regional TLDs and numbered mirror/proxy domains automatically
     * (e.g., `xhamster.desi`, `xhamster1.com`, `m.pornhub42.org`, `x-videos-3.es`).
     */
    val ADULT_BRAND_STEMS: Set<String> = setOf(
        // Major tube sites
        "pornhub", "xvideos", "xnxx", "xhamster", "redtube", "youporn",
        "tube8", "spankbang", "spankwire", "eporner", "beeg", "txxx",
        "hqporner", "daftsex", "motherless", "heavyr", "sxyprn", "ixxx",
        "vporn", "drtuber", "nuvid", "keezmovies", "extremetube", "porntrex",
        "pornone", "pornzog", "pornhat", "porn", "okxxx", "yespornplease",
        "sunporno", "alotporn", "upornia", "hclips", "tnaflix", "empflix",
        "xbabe", "xxnx", "xxxhd", "xxxvideos", "porndude", "theporndude",
        "tubev", "gotporn", "anyporn", "veporn", "xozilla", "iceporn",
        "youjizz", "jizzbunker", "fapvid", "fuq", "xtube", "slutload",
        "pornid", "porngo", "porntube", "pornktube", "pornerbros", "pornmd",
        "pichunter", "sexvid", "fux", "4tube", "fourtube", "moviefap",
        "hardsextube", "madthumbs", "alphaporno", "nonktube",
        "watchmygf", "voyeurhit", "maturetube", "grannytube", "milftube",
        // Cam / live / subscription adult sites
        "chaturbate", "stripchat", "bongacams", "cam4", "myfreecams",
        "livejasmin", "camsoda", "flirt4free", "jerkmate", "imlive",
        "streamate", "xcams", "camwhores", "onlyfans", "fansly",
        "manyvids", "clips4sale", "iwantclips", "loyalfans", "admireme",
        "fapello", "coomer", "simpcity", "thothub", "gotanynudes",
        "leakgallery", "erome", "bunkr", "redgifs", "pornpics", "imagefap",
        // Studios / brands
        "brazzers", "bangbros", "realitykings", "naughtyamerica", "mofos",
        "tushy", "blacked", "vixen", "slayed", "teamskeet",
        "twistys", "digitalplayground", "faketaxi", "fakehub",
        "pornpros", "puretaboo", "adulttime", "evilangel",
        "julesjordan", "mylf", "nubiles", "metart", "hegre", "xart",
        // Hentai / booru / doujin
        "hentaihaven", "hanime", "nhentai", "rule34", "e621", "exhentai",
        "fakku", "gelbooru", "danbooru", "xbooru", "konachan", "yande",
        "hentaifox", "hentai2read", "tsumino", "hitomi", "imhentai",
        "luscious", "multporn", "ehentai", "sankakucomplex", "paheal",
        // JAV / regional mirrors
        "missav", "jable", "javhd", "javmost", "javlibrary", "supjav",
        "netflav", "javguru", "javdb", "javbus", "fsiblog", "desitales",
        "antarvasna", "masahub", "kamababa", "indianpornvideos", "desiporn",
        "bfsex", "fullxxx", "indiansexstories", "kamukaba",
        // Adult dating / hookup / communities
        "adultfriendfinder", "ashleymadison", "fetlife", "xvideosred",
        "pornstarnetwork", "erotica", "literotica", "sexstories",
        "planetsuzy", "pornolab", "f95zone"
    )

    /**
     * Brand prefixes caught even when suffixes are concatenated (e.g., `xhamsterdesi.com`,
     * `pornhubproxy.org`, `xvideosindia.com`, `spankbanglive.net`).
     */
    private val ADULT_BRAND_PREFIXES: List<String> = listOf(
        "pornhub",
        "xvideos",
        "xnxx",
        "xhamster",
        "redtube",
        "youporn",
        "spankbang",
        "eporner",
        "hqporner",
        "chaturbate",
        "stripchat",
        "bongacams",
        "myfreecams",
        "livejasmin",
        "camsoda",
        "onlyfans",
        "fansly",
        "brazzers",
        "bangbros",
        "naughtyamerica",
        "realitykings",
        "hentaihaven",
        "nhentai",
        "hanime",
        "rule34",
        "youjizz",
        "porntrex",
        "porndude",
        "theporndude",
        "fapello",
        "missav",
        "javhd",
        "kamababa",
        "antarvasna",
        "fsiblog",
        "masahub",
        "adultfriendfinder"
    )

    fun loadDomains(inputStream: InputStream) {
        val parsed = inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
            parseDomainList(lines)
        }
        loadedDomains = parsed
    }

    internal fun parseDomainList(lines: Sequence<String>): Set<String> {
        val result = HashSet<String>(512)
        for (raw in lines) {
            val cleaned = raw.substringBefore('#').trim().lowercase()
            if (cleaned.isEmpty() || !cleaned.contains('.')) continue
            result.add(cleaned.removePrefix("www.").trimEnd('.'))
        }
        return result
    }

    internal fun setDomainsForTest(domains: Set<String>) {
        loadedDomains = domains
            .map { it.trim().lowercase().removePrefix("www.").trimEnd('.') }
            .filter { it.isNotEmpty() && it.contains('.') }
            .toSet()
    }

    fun getLoadedDomainCount(): Int = loadedDomains.size

    fun isBrowserPackage(
        packageName: String?,
        discoveredBrowsers: Set<String> = ChallengeAntiCheatMatcher.getCachedBrowsers(),
        ownPackageName: String? = null,
        launcherPackages: Set<String> = emptySet(),
        imePackages: Set<String> = emptySet()
    ): Boolean {
        val lower = packageName?.trim()?.lowercase().orEmpty()
        if (lower.isEmpty()) return false
        if (lower == ownPackageName?.lowercase() ||
            lower == LockCoordinator.SYSTEM_UI_PACKAGE ||
            lower == "com.miui.systemui" ||
            lower == "com.android.permissioncontroller" ||
            lower in TamperDetector.TAMPER_PACKAGES ||
            launcherPackages.any { it.equals(lower, ignoreCase = true) } ||
            imePackages.any { it.equals(lower, ignoreCase = true) }
        ) {
            return false
        }
        if (lower in KNOWN_BROWSER_PACKAGES) return true
        if (discoveredBrowsers.any { it.equals(lower, ignoreCase = true) }) return true
        return BROWSER_PACKAGE_TOKENS.any { token -> lower.contains(token) }
    }

    fun isUrlBarNode(viewIdResourceName: String?): Boolean {
        val lower = viewIdResourceName?.trim()?.lowercase().orEmpty()
        if (lower.isEmpty()) return false
        return URL_BAR_VIEW_ID_TOKENS.any { token -> lower.endsWith(token) || lower.contains(token) }
    }

    /**
     * Extracts and normalizes a hostname from a browser URL bar value.
     * Returns `null` for blank text, search queries containing spaces, or internal browser URIs.
     */
    fun extractHost(rawValue: String?): String? {
        val trimmed = rawValue?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null

        val lower = trimmed.lowercase()
        if (lower.startsWith("about:") ||
            lower.startsWith("chrome:") ||
            lower.startsWith("chrome-native:") ||
            lower.startsWith("edge:") ||
            lower.startsWith("brave:") ||
            lower.startsWith("opera:") ||
            lower.startsWith("vivaldi:") ||
            lower.startsWith("content:") ||
            lower.startsWith("file:") ||
            lower.startsWith("javascript:") ||
            lower.startsWith("data:") ||
            lower.startsWith("moz-extension:")
        ) {
            return null
        }

        val withoutScheme = when {
            lower.contains("://") -> lower.substringAfter("://")
            else -> lower
        }
        val authority = withoutScheme
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringAfterLast('@')
        val hostNoPort = if (authority.startsWith("[")) {
            return null // IPv6 literals are not domain names.
        } else {
            authority.substringBefore(':')
        }

        val normalized = hostNoPort.trim().trimEnd('.')
        if (normalized.isEmpty() || !normalized.contains('.')) return null
        if (normalized.startsWith('.') || normalized.contains("..")) return null
        if (!normalized.all { ch -> ch in 'a'..'z' || ch in '0'..'9' || ch == '-' || ch == '.' }) {
            return null
        }
        return normalized
    }

    fun isBlockedHost(host: String, extraDomains: Set<String> = loadedDomains): Boolean {
        val normalized = host.trim().lowercase().trimEnd('.')
        if (normalized.isEmpty() || !normalized.contains('.')) return false

        // 1. Safe allowlist (exact or subdomain).
        if (matchesDomainSet(normalized, SAFE_HOST_ALLOWLIST)) return false

        // 2. Exact / subdomain match against bundled adult_domains.txt.
        if (matchesDomainSet(normalized, extraDomains)) return true

        // 3. Mirror-resistant brand-stem & prefix matching on hostname labels (never TLD).
        val labels = normalized.split('.')
        if (labels.size < 2) return false
        val hostLabels = labels.dropLast(1) // Drop public TLD (com, desi, org, etc.).
        for (rawLabel in hostLabels) {
            if (rawLabel.isEmpty() || rawLabel in IGNORED_HOST_LABELS) continue
            val stem = rawLabel.filter { ch -> ch in 'a'..'z' }
            if (stem.isEmpty()) continue
            if (stem in ADULT_BRAND_STEMS) return true
            if (ADULT_BRAND_PREFIXES.any { prefix -> stem.startsWith(prefix) }) return true
        }
        return false
    }

    /**
     * Scans a list of browser URL-bar text values and returns the first blocked host,
     * or `null` when all values are safe or non-URLs.
     */
    fun findBlockedHost(
        urlBarTexts: Iterable<String>,
        extraDomains: Set<String> = loadedDomains
    ): String? {
        for (text in urlBarTexts) {
            val host = extractHost(text) ?: continue
            if (isBlockedHost(host, extraDomains)) {
                return host
            }
        }
        return null
    }

    private fun matchesDomainSet(host: String, domainSet: Set<String>): Boolean {
        if (domainSet.isEmpty()) return false
        var candidate = host
        while (candidate.contains('.')) {
            if (candidate in domainSet) return true
            val nextDot = candidate.indexOf('.')
            if (nextDot == -1 || nextDot + 1 >= candidate.length) break
            candidate = candidate.substring(nextDot + 1)
        }
        return false
    }
}
