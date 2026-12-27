package local.since

/**
 * Central GitHub Releases OTA updater configuration.
 * Keep owner/repo here — zero secrets or tokens are ever embedded in client code.
 */
object OtaConfig {
    const val GITHUB_OWNER = "santjsx"
    const val GITHUB_REPO = "since"
    const val GITHUB_API_VERSION = "2022-11-28"

    /** Silent background check cooldown (6 hours). Manual checks always bypass this. */
    const val CHECK_COOLDOWN_MS = 6L * 60L * 60L * 1000L

    /** Snooze duration when user taps "Later". */
    const val LATER_SNOOZE_MS = 24L * 60L * 60L * 1000L

    /** Strict cryptographic SHA-256 verification before install handoff. */
    const val REQUIRE_CHECKSUM = true

    const val CONNECT_TIMEOUT_MS = 12_000
    const val READ_TIMEOUT_MS = 20_000
    const val MAX_REDIRECTS = 5
    const val PROGRESS_INTERVAL_MS = 90L

    /** Strictly allow HTTPS requests only to trusted GitHub hosts. */
    val ALLOWED_HOSTS = setOf(
        "api.github.com",
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com"
    )
}
