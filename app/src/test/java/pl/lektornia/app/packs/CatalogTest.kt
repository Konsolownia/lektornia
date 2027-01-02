package pl.lektornia.app.packs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogTest {
    private fun index(extra: String) = """{"schema_version":"1.0.0","voice_packs":[{"id":"a-1","name":"Gra","version":"1.0.0",
        "download_url":"https://lektornia.mixidthesilly.dev/packs/0/gra.zip","file_size_bytes":5,"author":"Ktoś",
        "cover_url":"https://lektornia.mixidthesilly.dev/covers/0.jpg"$extra}]}"""

    @Test fun `our list leads to GameReader first and to our copy as the backup`() {
        val p = Catalog.parse(index(""","origin_url":"https://voicepack.gamereader.pl/gra.zip"""")).single()
        assertEquals("https://voicepack.gamereader.pl/gra.zip", p.url)
        assertEquals("https://lektornia.mixidthesilly.dev/packs/0/gra.zip", p.backup)
        assertFalse(Catalog.isBackup(p))
        assertTrue(Catalog.isBackup(p.copy(url = p.backup!!)))
        assertEquals("Ktoś", p.author)
    }

    @Test fun `GameReader's own list has no second address`() = assertNull(Catalog.parse(index("")).single().backup)

    @Test fun `an address without https is not used`() =
        assertEquals("https://lektornia.mixidthesilly.dev/packs/0/gra.zip", Catalog.parse(index(""","origin_url":"http://example.com/gra.zip"""")).single().url)
}
