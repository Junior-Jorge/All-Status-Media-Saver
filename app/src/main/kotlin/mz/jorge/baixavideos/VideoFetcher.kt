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
     * Extrai o link direto do vídeo a partir do HTML da página do Facebook.
     * Funciona com vídeos e Reels públicos (vídeos privados exigem login).
     * Tenta vários domínios do Facebook porque os links partilhados variam
     * (www.facebook.com, web.facebook.com, m.facebook.com, fb.watch).
     */
    fun fetchFacebook(rawInput: String): FetchResult {
        // Aproveita só o link, mesmo que venha texto junto (ex.: partilha do WhatsApp)
        val link = Regex("""https?://\S+""").find(rawInput)?.value?.trimEnd('.', ',', ')', ']')
            ?: throw Exception("Link inválido. Cole o link completo do vídeo.")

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

        var lastError: Exception? = null
        for (candidate in candidates) {
            try {
                val html = fetchHtml(candidate)
                val result = extractFacebookVideo(html)
                if (result != null) return result
                lastError = Exception(
                    "Vídeo não encontrado na página. Verifique se o vídeo é público (vídeos privados exigem login)."
                )
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: Exception("Não foi possível baixar este vídeo do Facebook")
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

    private fun extractFacebookVideo(html: String): FetchResult? {
        val patterns = listOf(
            "\"browser_native_hd_url\":\"(.*?)\"",
            "\"browser_native_sd_url\":\"(.*?)\"",
            "\"playable_url_quality_hd\":\"(.*?)\"",
            "\"playable_url\":\"(.*?)\"",
            "hd_src:\"(.*?)\"",
            "sd_src:\"(.*?)\"",
        )
        var videoUrl: String? = null
        for (pattern in patterns) {
            val captured = Regex(pattern).find(html)?.groupValues?.get(1)
            if (!captured.isNullOrEmpty()) {
                videoUrl = unescapeJsonString(captured)
                break
            }
        }
        if (videoUrl == null) return null

        val title = Regex("<meta property=\"og:title\" content=\"(.*?)\"").find(html)?.groupValues?.get(1)
            ?: Regex("<title>(.*?)</title>").find(html)?.groupValues?.get(1)
            ?: "facebook_video"
        return FetchResult(title, videoUrl, "mp4", "video/mp4")
    }

    /** Desfaz escapes JSON (\/ e % etc.) de um URL extraído do HTML. */
    private fun unescapeJsonString(escaped: String): String =
        JSONObject("{\"v\":\"$escaped\"}").getString("v")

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
