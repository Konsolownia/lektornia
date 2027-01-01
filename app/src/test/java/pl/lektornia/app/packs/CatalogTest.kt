package pl.lektornia.app.packs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CatalogTest {
    private fun index(extra: String) = """{"schema_version":"1.0.0","voice_packs":[{"id":"a-1","name":"Gra","version":"1.0.0",
        "download_url":"https://lektornia.mixidthesilly.dev/packs/0/gra.zip","file_size_bytes":5,"author":"Ktoś",
        "cover_url":"https://lektornia.mixidthesilly.dev/covers/0.jpg"$extra}]}"""

    @Test fun `our copy keeps the original address`() {
        val p = Catalog.parse(index(""","origin_url":"https://voicepack.gamereader.pl/gra.zip"""")).single()
        assertEquals("https://lektornia.mixidthesilly.dev/packs/0/gra.zip", p.url)
        assertEquals("https://voicepack.gamereader.pl/gra.zip", p.origin)
        assertEquals("Ktoś", p.author)
    }

    @Test fun `GameReader's own list has no second address`() = assertNull(Catalog.parse(index("")).single().origin)

    @Test fun `an address without https is not used`() =
        assertNull(Catalog.parse(index(""","origin_url":"http://example.com/gra.zip"""")).single().origin)
}
