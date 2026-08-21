package mz.jorge.baixavideos

import okhttp3.OkHttpClient
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

const val USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

data class FetchResult(val title: String, val url: String, val ext: String, val mime: String)

/** Descobre o link direto do vídeo (TikTok via API tikwm, Facebook via HTML público). */
object VideoFetcher {

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    /**
     * Captura o valor de uma chave JSON aceitando aspas escapadas no meio.
     *
     * O padrão ingénuo ("(.*?)") parava na primeira aspa mesmo escapada, deixando
     * a captura a terminar em barra invertida e rebentando o parser mais à frente.
     */
    private fun jsonKey(key: String): Regex =
        Regex("\"" + Regex.escape(key) + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")

    /** Variante com a chave sem aspas, usada no HTML antigo do Facebook. */
    private fun bareKey(key: String): Regex =
        Regex(Regex.escape(key) + "\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")

    private val videoUrlPatterns: List<Regex> by lazy {
        listOf(
            jsonKey("browser_native_hd_url"),
            jsonKey("browser_native_sd_url"),
            jsonKey("playable_url_quality_hd"),
            jsonKey("playable_url"),
            bareKey("hd_src"),
            bareKey("sd_src"),
        )
    }

    private val titlePatterns: List<Regex> by lazy {
        listOf(
            Regex("<meta[^>]+property=\"og:title\"[^>]+content=\"([^\"]*)\""),
            Regex("<meta[^>]+content=\"([^\"]*)\"[^>]+property=\"og:title\""),
            Regex("<title[^>]*>(.*?)</title>", RegexOption.DOT_MATCHES_ALL),
        )
    }

    /**
     * Extrai o link direto do vídeo a partir do HTML da página do Facebook.
     * Funciona com vídeos e Reels públicos (vídeos privados exigem login).
     * Tenta vários domínios do Facebook porque os links partilhados variam
     * (www.facebook.com, web.facebook.com, m.facebook.com, fb.watch).
     */
    fun fetchFacebook(rawInput: String): FetchResult {
        // Aproveita só o link, mesmo que venha texto junto (ex.: partilha do WhatsApp)
        val link = Regex("https?://\\S+").find(rawInput)?.value?.trimEnd('.', ',', ')', ']')
            ?: throw Exception("Link inválido. Cole o link completo do vídeo.")

        var lastError: Exception? = null
        for (candidate in domainCandidates(link)) {
            try {
                val result = extractFacebookVideo(fetchHtml(candidate))
                if (result != null) return result
                lastError = Exception(
                    "Vídeo não encontrado na página. Verifique se o vídeo é público " +
                        "(vídeos privados exigem login)."
                )
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: Exception("Não foi possível baixar este vídeo do Facebook")
    }

    /** Os links partilhados variam de domínio; vale a pena tentar os equivalentes. */
    internal fun domainCandidates(link: String): Set<String> {
        val candidates = linkedSetOf(link)
        when {
            link.contains("web.facebook.com") -> {
                candidates.add(link.replace("web.facebook.com", "www.facebook.com"))
                candidates.add(link.replace("web.facebook.com", "m.facebook.com"))
            }
            link.contains("www.facebook.com") -> {
                candidates.add(link.replace("www.facebook.com", "web.facebook.com"))
                candidates.add(link.replace("www.facebook.com", "m.facebook.com"))
            }
            link.contains("://facebook.com") -> {
                candidates.add(link.replace("://facebook.com", "://www.facebook.com"))
            }
        }
        return candidates
    }

    private fun fetchHtml(url: String): String {
        val request = okhttp3.Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9,pt;q=0.8")
            .header("Sec-Fetch-Dest", "document")
            .header("Sec-Fetch-Mode", "navigate")
            .header("Sec-Fetch-Site", "none")
            .header("Sec-Fetch-User", "?1")
            .header("Upgrade-Insecure-Requests", "1")
            .build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw Exception("Facebook respondeu HTTP ${response.code}")
            response.body?.string() ?: throw Exception("Página vazia do Facebook")
        }
    }

    internal fun extractFacebookVideo(html: String): FetchResult? {
        val videoUrl = videoUrlPatterns
            .firstNotNullOfOrNull { pattern -> pattern.find(html)?.groupValues?.get(1) }
            ?.takeIf { it.isNotEmpty() }
            ?.let { unescapeJsonString(it) }
            ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            ?: return null

        val title = titlePatterns
            .firstNotNullOfOrNull { pattern -> pattern.find(html)?.groupValues?.get(1) }
            ?.let { unescapeHtml(it).trim() }
            ?.takeIf { it.isNotEmpty() }
            ?: "facebook_video"

        return FetchResult(title, videoUrl, "mp4", "video/mp4")
    }

    /**
     * Desfaz escapes JSON de um URL extraído do HTML.
     * Se o JSON vier malformado, cai num desescape mínimo em vez de rebentar.
     */
    internal fun unescapeJsonString(escaped: String): String =
        runCatching { JSONObject("{\"v\":\"$escaped\"}").getString("v") }
            .getOrElse { escaped.replace("\\/", "/") }

    internal fun unescapeHtml(text: String): String = text
        .replace("&quot;", "\"")
        .replace("&#039;", "'")
        .replace("&#39;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")

    fun fetchTikTok(url: String): FetchResult {
        val api = "https://www.tikwm.com/api/?url=" +
            URLEncoder.encode(url.trim(), "UTF-8") + "&hd=1"
        val request = okhttp3.Request.Builder()
            .url(api)
            .header("User-Agent", USER_AGENT)
            .build()
        val body = client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw Exception("Serviço TikTok respondeu HTTP ${response.code}")
            response.body?.string() ?: throw Exception("Resposta vazia do serviço TikTok")
        }
        return parseTikTok(body)
    }

    internal fun parseTikTok(body: String): FetchResult {
        val json = JSONObject(body)
        if (json.optInt("code", -1) != 0) {
            throw Exception("TikTok: " + json.optString("msg", "link inválido ou serviço indisponível"))
        }
        val data = json.getJSONObject("data")
        // "play" / "hdplay" são as versões SEM marca de água
        val play = data.optString("hdplay").ifEmpty { data.optString("play") }
        if (play.isEmpty()) throw Exception("Não foi possível obter o vídeo sem marca de água")
        val fullUrl = if (play.startsWith("http")) play else "https://www.tikwm.com$play"
        val title = data.optString("title").ifEmpty { "tiktok_" + data.optString("id", "video") }
        return FetchResult(title, fullUrl, "mp4", "video/mp4")
    }
}
