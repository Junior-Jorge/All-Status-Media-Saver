package mz.jorge.baixavideos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoFetcherTest {

    @Test
    fun `extrai o url HD e desfaz as barras escapadas`() {
        val html = """{"browser_native_hd_url":"https:\/\/video.xx.fbcdn.net\/v\/t42.mp4"}"""

        val result = VideoFetcher.extractFacebookVideo(html)

        assertNotNull(result)
        assertEquals("https://video.xx.fbcdn.net/v/t42.mp4", result!!.url)
    }

    @Test
    fun `aceita aspas escapadas dentro do valor`() {
        // O padrao antigo ("(.*?)") parava na aspa escapada e devolvia uma
        // captura terminada em barra invertida, que rebentava o parser JSON.
        val html = """{"playable_url":"https:\/\/v.fb\/a\"b.mp4"}"""

        val result = VideoFetcher.extractFacebookVideo(html)

        assertNotNull(result)
        assertEquals("https://v.fb/a\"b.mp4", result!!.url)
    }

    @Test
    fun `prefere HD a SD`() {
        val html = """
            {"browser_native_sd_url":"https:\/\/fb\/sd.mp4",
             "browser_native_hd_url":"https:\/\/fb\/hd.mp4"}
        """.trimIndent()

        assertEquals("https://fb/hd.mp4", VideoFetcher.extractFacebookVideo(html)!!.url)
    }

    @Test
    fun `aceita o formato antigo sem aspas na chave`() {
        val html = """... hd_src:"https:\/\/fb\/antigo.mp4" ..."""

        assertEquals("https://fb/antigo.mp4", VideoFetcher.extractFacebookVideo(html)!!.url)
    }

    @Test
    fun `rejeita valores que nao sao um URL http`() {
        val html = """{"playable_url":"javascript:alert(1)"}"""

        assertNull(VideoFetcher.extractFacebookVideo(html))
    }

    @Test
    fun `devolve null quando a pagina nao tem video`() {
        assertNull(VideoFetcher.extractFacebookVideo("<html><body>login</body></html>"))
    }

    @Test
    fun `usa o og title e desfaz as entidades HTML`() {
        val html = """
            <meta property="og:title" content="Ol&aacute; &amp; adeus &quot;mundo&quot;" />
            {"playable_url":"https:\/\/fb\/v.mp4"}
        """.trimIndent()

        val result = VideoFetcher.extractFacebookVideo(html)!!

        assertTrue(result.title.contains("& adeus"))
        assertTrue(result.title.contains("\"mundo\""))
    }

    @Test
    fun `cai no title quando nao ha og title`() {
        val html = """<title>Um video</title>{"playable_url":"https:\/\/fb\/v.mp4"}"""

        assertEquals("Um video", VideoFetcher.extractFacebookVideo(html)!!.title)
    }

    @Test
    fun `sugere dominios alternativos do facebook`() {
        val candidates = VideoFetcher.domainCandidates("https://web.facebook.com/watch?v=1")

        assertTrue(candidates.any { it.contains("www.facebook.com") })
        assertTrue(candidates.any { it.contains("m.facebook.com") })
    }

    @Test
    fun `nao inventa dominios para links fb watch`() {
        val link = "https://fb.watch/abc123/"

        assertEquals(setOf(link), VideoFetcher.domainCandidates(link))
    }

    @Test
    fun `desescape resiste a JSON malformado`() {
        assertEquals("https://a/b", VideoFetcher.unescapeJsonString("https:\\/\\/a\\/b"))
    }

    @Test
    fun `tiktok prefere hdplay sem marca de agua`() {
        val body = """
            {"code":0,"data":{"id":"7","title":"Danca","play":"/sd.mp4","hdplay":"/hd.mp4"}}
        """.trimIndent()

        val result = VideoFetcher.parseTikTok(body)

        assertEquals("https://www.tikwm.com/hd.mp4", result.url)
        assertEquals("Danca", result.title)
    }

    @Test
    fun `tiktok usa play quando nao ha hdplay`() {
        val body = """{"code":0,"data":{"id":"7","title":"","play":"https://cdn/sd.mp4"}}"""

        val result = VideoFetcher.parseTikTok(body)

        assertEquals("https://cdn/sd.mp4", result.url)
        assertEquals("tiktok_7", result.title)
    }

    @Test(expected = Exception::class)
    fun `tiktok propaga o erro do servico`() {
        VideoFetcher.parseTikTok("""{"code":-1,"msg":"url parse err"}""")
    }

    @Test
    fun `traduz codigos HTTP para linguagem humana`() {
        val proibido = VideoFetcher.httpErrorMessage(403, "O servidor do vídeo")
        val naoEncontrado = VideoFetcher.httpErrorMessage(404, "O servidor do vídeo")
        val servidor = VideoFetcher.httpErrorMessage(503, "O servidor do vídeo")

        // O que interessa é não aparecer "HTTP 403" cru ao utilizador.
        assertFalse(proibido.contains("HTTP"))
        assertFalse(naoEncontrado.contains("HTTP"))
        assertFalse(servidor.contains("HTTP"))
        assertTrue(proibido.contains("recusou"))
    }

    @Test
    fun `codigo desconhecido cai no formato generico`() {
        assertTrue(VideoFetcher.httpErrorMessage(418, "O serviço").contains("418"))
    }

    @Test(expected = VideoFetcher.RateLimitedException::class)
    fun `limite de ritmo do tikwm e tratado como erro transitorio`() {
        // Chega como HTTP 200 com um JSON de erro, e deve poder ser repetido.
        VideoFetcher.parseTikTok("""{"code":-1,"msg":"Free Api Limit: 1 request/second."}""")
    }

    @Test(expected = Exception::class)
    fun `erro definitivo do tiktok nao e tratado como transitorio`() {
        try {
            VideoFetcher.parseTikTok("""{"code":-1,"msg":"Url parsing is failed!"}""")
        } catch (e: VideoFetcher.RateLimitedException) {
            throw AssertionError("não devia ser classificado como limite de ritmo")
        }
    }

    @Test
    fun `o resultado leva o referer da origem`() {
        val html = """{"playable_url":"https:\/\/fb\/v.mp4"}"""

        assertTrue(VideoFetcher.extractFacebookVideo(html)!!.referer.contains("facebook.com"))

        val tiktok = VideoFetcher.parseTikTok(
            """{"code":0,"data":{"id":"7","title":"x","play":"https://cdn/a.mp4"}}"""
        )
        assertTrue(tiktok.referer.contains("tikwm.com"))
    }
}
