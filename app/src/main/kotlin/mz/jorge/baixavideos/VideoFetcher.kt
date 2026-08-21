package mz.jorge.baixavideos

import okhttp3.OkHttpClient
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

const val USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

data class FetchResult(
    val title: String,
    val url: String,
    val ext: String,
    val mime: String,
    /** Muitos CDN de vídeo recusam o pedido (403) sem um Referer da origem. */
    val referer: String,
)

/** Descobre o link direto do vídeo (TikTok via API tikwm, Facebook via HTML público). */
object VideoFetcher {

    private const val TIKWM_REFERER = "https://www.tikwm.com/"
    private const val FACEBOOK_REFERER = "https://www.facebook.com/"

    /** O serviço gratuito aceita 1 pedido por segundo; damos folga. */
    private const val RATE_LIMIT_PAUSE_MS = 1500L
    private const val RATE_LIMIT_ATTEMPTS = 3

    /**
     * Traduz um código HTTP para algo que o utilizador perceba.
     * "HTTP 403" não diz nada a ninguém.
     */
    internal fun httpErrorMessage(code: Int, what: String): String = when (code) {
        401, 403 -> "$what recusou o pedido. O vídeo pode ser privado, ou o serviço "  +
            "está a bloquear pedidos neste momento. Tenta daqui a um minuto."
        404 -> "$what não encontrou este vídeo. Confirma que o link está completo."
        429 -> "Demasiados pedidos seguidos. Espera um minuto e tenta outra vez."
        in 500..599 -> "$what está com problemas neste momento. Tenta mais tarde."
        else -> "$what respondeu HTTP $code"
    }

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
            if (!response.isSuccessful) {
                throw Exception(httpErrorMessage(response.code, "O Facebook"))
            }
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

        return FetchResult(title, videoUrl, "mp4", "video/mp4", FACEBOOK_REFERER)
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
            .header("Referer", TIKWM_REFERER)
            .header("Accept", "application/json, text/plain, */*")
            .build()

        var lastRateLimitError: Exception? = null
        repeat(RATE_LIMIT_ATTEMPTS) { attempt ->
            if (attempt > 0) Thread.sleep(RATE_LIMIT_PAUSE_MS)
            val body = client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw Exception(httpErrorMessage(response.code, "O serviço de TikTok"))
                }
                response.body?.string() ?: throw Exception("Resposta vazia do serviço TikTok")
            }
            try {
                return parseTikTok(body)
            } catch (e: RateLimitedException) {
                // O limite gratuito é 1 pedido/segundo e chega como HTTP 200 com
                // um JSON de erro; vale sempre a pena repetir em vez de desistir.
                lastRateLimitError = e
            }
        }
        throw lastRateLimitError ?: Exception("Não foi possível contactar o serviço de TikTok")
    }

    /** Erro transitório: o serviço pediu para abrandar. */
    internal class RateLimitedException(message: String) : Exception(message)

    internal fun parseTikTok(body: String): FetchResult {
        val json = JSONObject(body)
        if (json.optInt("code", -1) != 0) {
            val message = json.optString("msg", "link inválido ou serviço indisponível")
            if (message.contains("limit", ignoreCase = true)) {
                throw RateLimitedException("O serviço está a limitar os pedidos. A tentar de novo…")
            }
            throw Exception("TikTok: $message")
        }
        val data = json.getJSONObject("data")
        // "play" / "hdplay" são as versões SEM marca de água
        val play = data.optString("hdplay").ifEmpty { data.optString("play") }
        if (play.isEmpty()) throw Exception("Não foi possível obter o vídeo sem marca de água")
        val fullUrl = if (play.startsWith("http")) play else "https://www.tikwm.com$play"
        val title = data.optString("title").ifEmpty { "tiktok_" + data.optString("id", "video") }
        return FetchResult(title, fullUrl, "mp4", "video/mp4", TIKWM_REFERER)
    }
}
