package com.primebox.app.features.plugins.cloudstream

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import dalvik.system.DexClassLoader
import dalvik.system.DexFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** One provider registered by a loaded `.cs3` extension. */
internal data class CloudStreamProvider(
    val internalName: String,
    val name: String,
    val mainUrl: String,
    val repositoryUrl: String,
    val tvTypes: List<String>,
    val api: Any,
)

/**
 * Downloads and loads CloudStream `.cs3` extensions.
 *
 * A repository is a `repo.json` holding `pluginLists`, and each list is a JSON array of
 * plugin entries (`internalName`, `url`, `version`, `status`, `fileHash`). The pipeline is
 * the same shape as the app's own scraper pipeline: fetch, verify, store, load, never throw.
 */
internal object CloudStreamEngine {

    private const val PREFERENCES_NAME = "nuvio_cloudstream"
    private const val KEY_REPOSITORIES = "repositories"
    private const val KEY_DISABLED = "disabled_providers"
    private const val PLUGIN_DIRECTORY = "cloudstream_plugins"
    private const val BASE_PLUGIN_CLASS = "com.lagradost.cloudstream3.plugins.BasePlugin"
    private const val API_HOLDER_CLASS = "com.lagradost.cloudstream3.APIHolder"

    private var context: Context? = null
    private var preferences: SharedPreferences? = null

    /** Kept alive for the life of the process: dropping one unloads its registered classes. */
    private val loaders = LinkedHashMap<String, DexClassLoader>()
    private val providers = LinkedHashMap<String, CloudStreamProvider>()

    fun initialize(context: Context) {
        if (this.context != null) return
        this.context = context.applicationContext
        preferences = context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        loadSaved()
    }

    fun isReady(): Boolean = context != null

    // ---------------------------------------------------------------- repositories

    fun repositories(): List<String> =
        preferences?.getString(KEY_REPOSITORIES, null)
            ?.split('\n')
            ?.map(String::trim)
            ?.filter(String::isNotEmpty)
            ?: emptyList()

    private fun saveRepositories(urls: List<String>) {
        preferences?.edit()?.putString(KEY_REPOSITORIES, urls.distinct().joinToString("\n"))?.apply()
    }

    fun disabledProviders(): Set<String> =
        preferences?.getStringSet(KEY_DISABLED, emptySet())?.toSet() ?: emptySet()

    fun setProviderEnabled(internalName: String, enabled: Boolean) {
        val current = disabledProviders().toMutableSet()
        if (enabled) current.remove(internalName) else current.add(internalName)
        preferences?.edit()?.putStringSet(KEY_DISABLED, current)?.apply()
    }

    /** Installs every plugin a repository lists. Returns how many providers came up. */
    fun installRepository(rawUrl: String): Result<Int> = runCatching {
        val ctx = context ?: error("engine not initialized")
        val repoUrl = normalizeRepositoryUrl(rawUrl)
        val manifestText = httpGet(repoUrl) ?: error("repository not reachable")
        val manifest = JSONObject(manifestText)
        val lists = manifest.optJSONArray("pluginLists") ?: error("not a CloudStream repository")

        var installed = 0
        val failures = mutableListOf<String>()
        for (index in 0 until lists.length()) {
            val listUrl = lists.optString(index).takeIf { it.isNotBlank() } ?: continue
            val listText = httpGet(listUrl) ?: continue
            val entries = JSONArray(listText)
            for (entryIndex in 0 until entries.length()) {
                val entry = entries.optJSONObject(entryIndex) ?: continue
                val internalName = entry.optString("internalName").takeIf { it.isNotBlank() } ?: continue
                val url = entry.optString("url").takeIf { it.isNotBlank() } ?: continue
                if (entry.optInt("status", 1) == 0) continue

                val target = pluginFile(repoUrl, internalName)
                val downloaded = download(url, target, entry.optString("fileHash").takeIf { it.isNotBlank() })
                if (!downloaded) {
                    failures += internalName
                    continue
                }
                if (load(ctx, internalName, target, repoUrl)) installed++
            }
        }

        saveRepositories(repositories() + repoUrl)
        if (installed == 0 && failures.isNotEmpty()) {
            error("no provider loaded: ${failures.joinToString(", ").take(180)}")
        }
        installed
    }

    fun removeRepository(rawUrl: String) {
        val repoUrl = normalizeRepositoryUrl(rawUrl)
        val removed = providers.filterValues { it.repositoryUrl == repoUrl }.keys
        removed.forEach(providers::remove)
        repositoryDirectory(repoUrl).deleteRecursively()
        saveRepositories(repositories() - repoUrl)
    }

    private fun normalizeRepositoryUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        return if (trimmed.endsWith(".json")) trimmed else "${trimmed.trimEnd('/')}/repo.json"
    }

    // ---------------------------------------------------------------- loading

    /** Re-loads every `.cs3` already on disk; used at startup so the list survives a restart. */
    fun loadSaved() {
        val ctx = context ?: return
        repositories().forEach { repoUrl ->
            repositoryDirectory(repoUrl).listFiles()
                ?.filter { it.isFile && it.name.endsWith(".cs3") }
                ?.forEach { file ->
                    val internalName = file.nameWithoutExtension
                    load(ctx, internalName, file, repoUrl)
                }
        }
    }

    private fun load(context: Context, internalName: String, file: File, repoUrl: String): Boolean {
        if (loaders.containsKey(internalName)) return true
        if (!file.isFile || file.length() == 0L) return false

        return runCatching {
            // Android 14+ refuses to load a writable dex, so the plugin is made read-only.
            file.setReadOnly()
            val output = File(context.codeCacheDir, "cs_plugins").apply { mkdirs() }
            val loader = DexClassLoader(file.absolutePath, output.absolutePath, null, javaClass.classLoader)

            val entry = findPluginClass(loader, file) ?: return false
            val instance = entry.getDeclaredConstructor().newInstance()
            injectContext(instance, context)
            entry.getMethod("load").invoke(instance)

            loaders[internalName] = loader
            registerProviders(internalName, repoUrl, loader)
            true
        }.getOrDefault(false)
    }

    private fun findPluginClass(loader: DexClassLoader, file: File): Class<*>? = runCatching {
        @Suppress("DEPRECATION")
        val dex = DexFile(file.absolutePath)
        val names = dex.entries().toList()
        dex.close()
        names.firstNotNullOfOrNull { name ->
            runCatching {
                val cls = Class.forName(name, false, loader)
                if (isBasePlugin(cls)) cls else null
            }.getOrNull()
        }
    }.getOrNull()

    private fun isBasePlugin(cls: Class<*>): Boolean {
        var current: Class<*>? = cls.superclass
        while (current != null) {
            if (current.name == BASE_PLUGIN_CLASS) return true
            current = current.superclass
        }
        return false
    }

    private fun injectContext(instance: Any, context: Context) {
        listOf("context", "appContext", "ctx").forEach { fieldName ->
            runCatching {
                val field = instance.javaClass.getDeclaredField(fieldName)
                field.isAccessible = true
                field.set(instance, context)
            }
        }
    }

    /** Reads `APIHolder.allProviders` from the app, or from the plugin when it ships its own copy. */
    private fun registerProviders(internalName: String, repoUrl: String, loader: DexClassLoader) {
        val holder = runCatching { Class.forName(API_HOLDER_CLASS, true, javaClass.classLoader) }.getOrNull()
            ?: runCatching { Class.forName(API_HOLDER_CLASS, true, loader) }.getOrNull()
            ?: return

        val list = readProviderList(holder) ?: return
        list.forEach { api ->
            val cls = api.javaClass
            val name = runCatching { cls.getMethod("getName").invoke(api) as? String }.getOrNull()
                ?: cls.simpleName
            val mainUrl = runCatching { cls.getMethod("getMainUrl").invoke(api) as? String }.getOrNull().orEmpty()
            val tvTypes = runCatching {
                (cls.getMethod("getSupportedTypes").invoke(api) as? List<*>)
                    ?.mapNotNull { it?.toString() }
                    ?: emptyList()
            }.getOrDefault(emptyList())

            providers[internalName] = CloudStreamProvider(
                internalName = internalName,
                name = name,
                mainUrl = mainUrl,
                repositoryUrl = repoUrl,
                tvTypes = tvTypes.ifEmpty { listOf("movie", "tvseries") },
                api = api,
            )
        }
    }

    private fun readProviderList(holder: Class<*>): List<Any>? = runCatching {
        val field = holder.getField("allProviders")
        val ref = field.get(null) ?: return null
        val value = runCatching { ref.javaClass.getMethod("getValue").invoke(ref) }.getOrNull()
            ?: runCatching { ref.javaClass.getMethod("get").invoke(ref) }.getOrNull()
        (value as? Collection<*>)?.filterNotNull()
    }.getOrNull()

    fun providers(): List<CloudStreamProvider> = providers.values.toList()

    fun provider(internalName: String): CloudStreamProvider? = providers[internalName]

    // ---------------------------------------------------------------- storage

    private fun pluginDirectory(repoUrl: String): File =
        File(File(context?.filesDir ?: File("."), PLUGIN_DIRECTORY), sanitize(repoUrl)).apply { mkdirs() }

    private fun repositoryDirectory(repoUrl: String): File = pluginDirectory(repoUrl)

    private fun pluginFile(repoUrl: String, internalName: String): File =
        File(pluginDirectory(repoUrl), sanitize(internalName) + ".cs3")

    private fun sanitize(value: String): String =
        value.replace(Regex("[^A-Za-z0-9._-]"), "_").take(120)

    // ---------------------------------------------------------------- network

    private fun httpGet(url: String): String? = runCatching {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Nuvio")
        }
        val text = connection.inputStream.bufferedReader().use { it.readText() }
        connection.disconnect()
        text
    }.getOrNull()

    private fun download(url: String, target: File, expectedHash: String?): Boolean = runCatching {
        val temp = File(target.parentFile, target.name + ".tmp")
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 60_000
            instanceFollowRedirects = true
        }
        connection.inputStream.use { input ->
            temp.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
        }
        connection.disconnect()

        if (expectedHash != null && !hashMatches(temp, expectedHash)) {
            temp.delete()
            return false
        }
        if (target.exists()) target.delete()
        temp.renameTo(target)
    }.getOrDefault(false)

    private fun hashMatches(file: File, expected: String): Boolean = runCatching {
        val body = expected.substringAfter("sha256-", expected)
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        val bytes = digest.digest()
        val hex = bytes.joinToString("") { "%02x".format(it) }
        val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        val base64Url = Base64.encodeToString(
            bytes,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
        )
        hex.equals(body, ignoreCase = true) ||
            base64 == body ||
            base64.trimEnd('=') == body.trimEnd('=') ||
            base64Url == body ||
            base64Url.trimEnd('=') == body.trimEnd('=')
    }.getOrDefault(false)
}
