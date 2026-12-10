package dev.flit.android

import android.content.Context
import dev.flit.android.ui.Design
import org.json.JSONArray
import org.json.JSONObject

/**
 * One device Flit has met, keyed by the key itself.
 *
 * The fingerprint is the identity; a name, a last address, a pin and a trust
 * are things said *about* that key and never a way to recognise it. A device
 * that changes its name is the same device; one that changes its key is a
 * stranger, however familiar its name.
 */
internal data class DeviceRecord(
    val fingerprint: String,
    val alias: String = "",
    val lastAddr: String = "",
    val pinned: Boolean = false,
    val trusted: Boolean = false,
)

/** Who may send without asking. The only thing a policy decides. */
internal data class Policy(
    val autoAccept: Boolean = false,
    val devices: List<DeviceRecord> = emptyList(),
) {
    /** The keys the engine is told about, sorted so a save is not a shuffle. */
    val trusted: List<String>
        get() = devices.filter { it.trusted }.map { it.fingerprint }.sorted()

    /** The name each trusted device had when it was trusted, by lowercase key. */
    val names: Map<String, String>
        get() = devices
            .filter { it.trusted && it.alias.isNotBlank() }
            .associate { it.fingerprint.lowercase() to it.alias }
}

/** A preference, which can be changed back, unlike a consent. */
internal data class Settings(
    /** The SAF tree received files are copied into, or null for Flit's own. */
    val receiveTree: String? = null,
    /** The name that tree calls itself, for the sentence that says where. */
    val receiveTreeName: String? = null,
    /**
     * Whether Android has already been asked to let Flit post notifications.
     * Not a choice the person made — the system's answer is — but the fact of
     * having asked is what keeps the card from coming back after a no.
     */
    val noticesAsked: Boolean = false,
    /**
     * Which palette the app draws with: the wallpaper's on a phone that can
     * honour it, Flit's own everywhere else. A preference, not a consent, and
     * the screen falls back to [Design.DEFAULT] below Android 12.
     *
     * A fresh object prefers Material You because a new install should belong
     * to the phone it landed on. A file written before this default still has
     * no field, and [SettingsJson.read] keeps reading that as Flit green, so an
     * upgrade is never repainted.
     */
    val design: String = Design.MATERIAL_YOU,
    /** Which mode to draw in: the phone's answer, or one chosen here. */
    val theme: String = ThemeMode.SYSTEM,
    /** Whether the springs and fades a finger can feel are turned down. */
    val reduceMotion: Boolean = false,
    /** Whether a transfer may tap back. */
    val haptics: Boolean = true,
    /** Whether Send asks once more before the engine is told to start. */
    val confirmSend: Boolean = false,
    /** Whether the device last sent to comes back ticked next time. */
    val rememberDevice: Boolean = false,
    /** Whether the screen stays awake while a transfer runs. */
    val keepAwake: Boolean = false,
    /** Whether a finished transfer posts a notice. */
    val notifyTransfers: Boolean = true,
    /** Whether launch asks the release page for a newer build. */
    val checkUpdates: Boolean = true,
    /** The fingerprint of the device last sent to, when remembering is on. */
    val lastDevice: String? = null,
)

/** The three answers to "which mode": follow the phone, or overrule it. */
internal object ThemeMode {
    const val SYSTEM = "system"
    const val LIGHT = "light"
    const val DARK = "dark"
}

/**
 * The two files, as text.
 *
 * Parsing is separate from storage so it can be tested on a plain JVM: the
 * migration below runs exactly once per install and must be right the first
 * time, on a phone nobody is watching.
 */
internal object PolicyJson {
    private const val VERSION = 2

    /** The policy in this text, or null when it cannot be read as one. */
    fun read(raw: String?): Policy? {
        if (raw.isNullOrBlank()) return null
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        // A v1 blob is the legacy shape, not this one: it is migrated by
        // [fromLegacy], and reading it here would silently drop the trust it
        // carries.
        if (json.optInt("version", 0) < VERSION) return null

        val array = json.optJSONArray("devices") ?: JSONArray()
        val devices = (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val fingerprint = item.optString("fingerprint").trim()
            if (fingerprint.isEmpty()) return@mapNotNull null
            DeviceRecord(
                fingerprint = fingerprint,
                alias = item.optString("alias").trim(),
                lastAddr = item.optString("lastAddr").trim(),
                pinned = item.optBoolean("pinned", false),
                trusted = item.optBoolean("trusted", false),
            )
        }
        return Policy(
            autoAccept = json.optBoolean("autoAccept", false),
            devices = devices,
        )
    }

    fun write(policy: Policy): String {
        val devices = JSONArray()
        for (record in policy.devices) {
            devices.put(
                JSONObject().apply {
                    put("fingerprint", record.fingerprint)
                    put("alias", record.alias)
                    put("lastAddr", record.lastAddr)
                    put("pinned", record.pinned)
                    put("trusted", record.trusted)
                },
            )
        }
        return JSONObject().apply {
            put("version", VERSION)
            put("autoAccept", policy.autoAccept)
            put("devices", devices)
        }.toString()
    }

    /**
     * The v1 preferences as device records.
     *
     * v1 kept a bare set of fingerprints and a separate map of names. Both are
     * about the same devices, so they become one record each, and a name is
     * carried over because it was written for a trust that still stands.
     */
    fun fromLegacy(
        autoAccept: Boolean,
        trusted: Set<String>,
        names: Map<String, String>,
    ): Policy {
        val devices = trusted.mapNotNull { key ->
            val fingerprint = key.trim()
            if (fingerprint.isEmpty()) return@mapNotNull null
            DeviceRecord(
                fingerprint = fingerprint,
                alias = names[fingerprint.lowercase()].orEmpty(),
                trusted = true,
            )
        }
        return Policy(autoAccept = autoAccept, devices = devices)
    }
}

/** The settings in this text, or the defaults when it cannot be read. */
internal object SettingsJson {
    /** The shape this build writes; v1 is still read, anything newer is not. */
    const val VERSION = 2

    fun read(raw: String?): Settings {
        if (raw.isNullOrBlank()) return Settings()
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return Settings()
        // A file from a newer build may mean something this one cannot honour.
        // Defaults are safer than half-reading an answer we do not understand.
        val version = json.optInt("version", 0)
        if (version < 1 || version > VERSION) return Settings()
        val tree = json.optString("receiveTree").trim().ifEmpty { null }
        val name = json.optString("receiveTreeName").trim().ifEmpty { null }
        val asked = json.optBoolean("noticesAsked", false)
        // A value this build does not know is not a reason to lose the rest of
        // the settings; the palette falls back to the one that always works.
        // A file written before the palette existed has no field at all, and
        // that must read as Flit green: moving the constructor default to
        // Material You is for new installs, never a repaint of an old choice.
        val design = json.optString("design").trim().let { stored ->
            if (stored == Design.MATERIAL_YOU) Design.MATERIAL_YOU else Design.DEFAULT
        }
        val theme = json.optString("theme").trim().let { stored ->
            when (stored) {
                ThemeMode.LIGHT, ThemeMode.DARK -> stored
                else -> ThemeMode.SYSTEM
            }
        }
        val lastDevice = json.optString("lastDevice").trim().ifEmpty { null }
        // A name without a tree would be a sentence pointing nowhere. The
        // notification answer and the palette are not about the folder, so they
        // survive either way.
        return Settings(
            receiveTree = tree,
            receiveTreeName = if (tree == null) null else name,
            noticesAsked = asked,
            design = design,
            theme = theme,
            reduceMotion = json.optBoolean("reduceMotion", false),
            haptics = json.optBoolean("haptics", true),
            confirmSend = json.optBoolean("confirmSend", false),
            rememberDevice = json.optBoolean("rememberDevice", false),
            keepAwake = json.optBoolean("keepAwake", false),
            notifyTransfers = json.optBoolean("notifyTransfers", true),
            checkUpdates = json.optBoolean("checkUpdates", true),
            lastDevice = lastDevice,
        )
    }

    fun write(settings: Settings): String = JSONObject().apply {
        put("version", VERSION)
        put("receiveTree", settings.receiveTree ?: "")
        put("receiveTreeName", settings.receiveTreeName ?: "")
        put("noticesAsked", settings.noticesAsked)
        put("design", settings.design)
        put("theme", settings.theme)
        put("reduceMotion", settings.reduceMotion)
        put("haptics", settings.haptics)
        put("confirmSend", settings.confirmSend)
        put("rememberDevice", settings.rememberDevice)
        put("keepAwake", settings.keepAwake)
        put("notifyTransfers", settings.notifyTransfers)
        put("checkUpdates", settings.checkUpdates)
        put("lastDevice", settings.lastDevice ?: "")
    }.toString()
}

/**
 * Where the two files live on this phone.
 *
 * Preferences, not files on disk: Android already keeps them private to the
 * app, backs them up with the rest of the app's data and writes them
 * atomically. Two of them, because a policy that will not parse must not take
 * the receive folder down with it.
 */
internal class Store(context: Context) {
    private val app = context.applicationContext

    fun policy(): Policy {
        val prefs = app.getSharedPreferences(POLICY_PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_POLICY, null)
        if (raw != null) {
            val parsed = PolicyJson.read(raw)
            if (parsed == null) {
                // Trust is never guessed from text that could not be read:
                // the unreadable copy is kept beside it and the policy starts
                // ask-first, which is the answer that cannot be wrong.
                prefs.edit()
                    .putString(KEY_POLICY_BAD, raw)
                    .remove(KEY_POLICY)
                    .apply()
                return Policy()
            }
            return parsed
        }

        // Nothing at v2 yet: either a fresh install, or the v1 keys this app
        // wrote before the split. Only a real v1 leaves something to migrate.
        val legacyTrusted = prefs.getStringSet(KEY_TRUSTED, null)
        if (legacyTrusted == null && !prefs.contains(KEY_AUTO_ACCEPT)) return Policy()

        val migrated = PolicyJson.fromLegacy(
            autoAccept = prefs.getBoolean(KEY_AUTO_ACCEPT, false),
            trusted = legacyTrusted.orEmpty(),
            names = legacyNames(prefs),
        )
        prefs.edit()
            .putString(KEY_POLICY, PolicyJson.write(migrated))
            .remove(KEY_AUTO_ACCEPT)
            .remove(KEY_TRUSTED)
            .remove(KEY_TRUSTED_NAMES)
            .apply()
        return migrated
    }

    fun savePolicy(policy: Policy) {
        app.getSharedPreferences(POLICY_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_POLICY, PolicyJson.write(policy))
            .apply()
    }

    fun settings(): Settings {
        val prefs = app.getSharedPreferences(SETTINGS_PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return Settings()
        // Text that will not parse is kept aside and the folders fall back to
        // Flit's own, rather than a destination nobody can vouch for.
        if (!isReadable(raw)) {
            prefs.edit()
                .putString(KEY_SETTINGS_BAD, raw)
                .remove(KEY_SETTINGS)
                .apply()
            return Settings()
        }
        return SettingsJson.read(raw)
    }

    fun saveSettings(settings: Settings) {
        app.getSharedPreferences(SETTINGS_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SETTINGS, SettingsJson.write(settings))
            .apply()
    }

    private fun isReadable(raw: String): Boolean {
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return false
        return json.optInt("version", 0) in 1..SettingsJson.VERSION
    }

    /** The v1 name map, as it was written. */
    private fun legacyNames(prefs: android.content.SharedPreferences): Map<String, String> {
        val raw = prefs.getString(KEY_TRUSTED_NAMES, null) ?: return emptyMap()
        return runCatching {
            val json = JSONObject(raw)
            json.keys().asSequence().associateWith { json.optString(it) }
        }.getOrDefault(emptyMap())
    }

    private companion object {
        /** The old file name, kept so an upgrade finds its own keys. */
        const val POLICY_PREFS = "consent"
        const val SETTINGS_PREFS = "flit-settings"

        const val KEY_POLICY = "policy"
        const val KEY_POLICY_BAD = "policy.bad"
        /** v1 keys: a bare boolean and a bare set of fingerprints. */
        const val KEY_AUTO_ACCEPT = "auto_accept"
        const val KEY_TRUSTED = "trusted"
        const val KEY_TRUSTED_NAMES = "trusted_names"

        const val KEY_SETTINGS = "settings"
        const val KEY_SETTINGS_BAD = "settings.bad"
    }
}
