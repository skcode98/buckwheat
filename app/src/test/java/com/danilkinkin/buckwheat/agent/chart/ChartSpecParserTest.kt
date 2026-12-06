package com.danilkinkin.buckwheat.agent.chart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ChartSpecParserTest {

    @Test
    fun parsesValidSpec() {
        val json = """{"kind":"bar","title":"Spending","labels":["Food","Bus"],"series":[{"name":"Spent","values":[120.5,30]}]}"""
        val spec = ChartSpecParser.parse(json)

        assertNotNull(spec)
        assertEquals("bar", spec!!.kind)
        assertEquals(listOf("Food", "Bus"), spec.labels)
        assertEquals(120.5, spec.series.single().values[0], 0.001)
    }

    @Test
    fun kindIsCaseInsensitive() {
        val json = """{"kind":"LINE","labels":["Mon"],"series":[{"name":"s","values":[1]}]}"""
        assertEquals("line", ChartSpecParser.parse(json)?.kind)
    }

    @Test
    fun rejectsUnknownKind() {
        val json = """{"kind":"scatter","labels":["a"],"series":[{"name":"s","values":[1]}]}"""
        assertNull(ChartSpecParser.parse(json))
    }

    @Test
    fun rejectsMoreThanTwelveLabels() {
        val labels = (1..13).joinToString(",") { "\"L$it\"" }
        val values = (1..13).joinToString(",") { "1" }
        val json = """{"kind":"bar","labels":[$labels],"series":[{"name":"s","values":[$values]}]}"""
        assertNull(ChartSpecParser.parse(json))
    }

    @Test
    fun rejectsSeriesLengthMismatch() {
        val json = """{"kind":"bar","labels":["a","b"],"series":[{"name":"s","values":[1]}]}"""
        assertNull(ChartSpecParser.parse(json))
    }

    @Test
    fun rejectsNonFiniteValues() {
        val json = """{"kind":"bar","labels":["a"],"series":[{"name":"s","values":[1e999]}]}"""
        assertNull(ChartSpecParser.parse(json))
    }

    @Test
    fun rejectsBlankLabelsAndEmptySeries() {
        assertNull(
            ChartSpecParser.parse("""{"kind":"bar","labels":[""],"series":[{"name":"s","values":[1]}]}""")
        )
        assertNull(
            ChartSpecParser.parse("""{"kind":"bar","labels":["a"],"series":[]}""")
        )
    }

    @Test
    fun rejectsGarbageAndBlankInput() {
        assertNull(ChartSpecParser.parse("not json"))
        assertNull(ChartSpecParser.parse(""))
        assertNull(ChartSpecParser.parse(null))
    }

    @Test
    fun roundTripsThroughToJson() {
        val spec = ChartSpec(
            kind = "pie",
            title = "Share",
            labels = listOf("Food", "Bus"),
            series = listOf(ChartSeries("Spent", listOf(75.0, 25.0))),
        )
        val parsed = ChartSpecParser.parse(ChartSpecParser.toJson(spec))

        assertEquals(spec, parsed)
    }
}
