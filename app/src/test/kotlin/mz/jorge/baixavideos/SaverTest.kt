package mz.jorge.baixavideos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SaverTest {

    @Test
    fun `mantem um nome ja valido`() {
        assertEquals("O meu video", Saver.sanitizeFileName("O meu video"))
    }

    @Test
    fun `substitui caracteres proibidos em FAT`() {
        assertEquals("a_b_c_d", Saver.sanitizeFileName("a/b:c*d"))
    }

    @Test
    fun `substitui quebras de linha e tabs, mas preserva espacos`() {
        // Um underscore por cada char de controlo; os espacos ficam como estao.
        assertEquals("linha um__linha dois", Saver.sanitizeFileName("linha um\n\tlinha dois"))
    }

    @Test
    fun `remove pontos iniciais para nao criar ficheiro oculto`() {
        val name = Saver.sanitizeFileName(".escondido")
        assertEquals("escondido", name)
        assertFalse(name.startsWith("."))
    }

    @Test
    fun `nome so com pontos e espacos cai no valor por omissao`() {
        assertEquals("video", Saver.sanitizeFileName("  ...  "))
        assertEquals("video", Saver.sanitizeFileName(""))
    }

    @Test
    fun `corta nomes muito longos`() {
        assertEquals(80, Saver.sanitizeFileName("a".repeat(500)).length)
    }

    @Test
    fun `nao parte um emoji ao meio ao cortar`() {
        // 79 chars + um emoji de 2 chars: o corte cairia no meio do par substituto.
        val title = "a".repeat(79) + "\uD83C\uDFAC" + "resto"
        val result = Saver.sanitizeFileName(title)

        assertFalse("sobrou meio emoji", Character.isHighSurrogate(result.last()))
        assertTrue("nome ficou invalido", result.all { Character.isDefined(it) })
        assertEquals(79, result.length)
    }
}
