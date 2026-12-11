package app.elastic.esplugin.editor

import com.intellij.psi.PsiElement
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EsDocumentationProviderTest {

    @Test
    fun `returns documentation HTML for known REST endpoint and DSL keyword`() {
        val provider = EsDocumentationProvider()
        val elem = mockk<PsiElement>()
        every { elem.text } returns "\"_search\""
        val doc = provider.generateDoc(elem, elem)
        assertNotNull(doc)
        assertTrue(doc!!.contains("_search"))

        every { elem.text } returns "\"script\""
        val scriptDoc = provider.generateDoc(elem, elem)
        assertNotNull(scriptDoc)
        assertTrue(scriptDoc!!.contains("Painless"))
    }

    @Test
    fun `returns null for unknown element`() {
        val provider = EsDocumentationProvider()
        val elem = mockk<PsiElement>()
        every { elem.text } returns "unknown_xyz"
        assertNull(provider.generateDoc(elem, elem))
    }
}
