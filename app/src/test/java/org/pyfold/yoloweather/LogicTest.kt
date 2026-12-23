package org.pyfold.yoloweather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    private fun text(name: String) = json.parseToJsonElement(javaClass.getResource("/$name.json")!!.readText())
    private val crowd = Crowd(listOf(54.2 to 37.6, 55.8 to 37.6), 1)
    private val real = Net.weather(Net.pick(text("weather"), crowd), 0)

    @Test
    fun readsWhatTheServerSends() {
        assertEquals(11, real.days.size)
        assertTrue(real.hours.size > 200)
        assertEquals(12, real.soon.size)
        assertEquals(10800, real.offset)
        assertTrue(real.now.pressure in 900f..1100f)
        assertEquals(10, real.ahead(real.now.time).size)
        assertTrue(real.sinceYesterday(real.now.time) != null)
        assertTrue(Net.voices(Net.pick(text("voices"), crowd)).let { v -> v.size >= 5 && v.all { it.max.size == 3 } })
        assertTrue(Net.air(Net.pick(text("air"), crowd))!!.index > 0)
        assertEquals(real, json.decodeFromString(Forecast.serializer(), json.encodeToString(Forecast.serializer(), real)))
        // the right one of the two places was taken
        assertNotEquals(real.now, Net.weather(Net.pick(text("weather"), crowd.copy(real = 0)), 0).now)
    }

    @Test
    fun exactPlaceNeverLeaves() {
        val p = Place("here", "", "", 55.751244, 37.618423, true)
        for (salt in 1L..60L) for (n in listOf(0, 1, 3, 5)) for (grid in listOf(0.01, 0.1, 0.25)) {
            val s = Settings(salt = salt, decoys = n, grid = grid)
            val c = Net.crowd(p, s)
            assertEquals(n + 1, c.points.size)
            assertEquals(c, Net.crowd(p, s))
            assertEquals(Net.round(p.lat, grid), c.points[c.real].first, 1e-9)
            val url = Net.weatherUrl(c)
            assertFalse(url, "55.751" in url || "37.618" in url)
            for ((i, d) in c.points.withIndex()) if (i != c.real) assertTrue(Cities.distance(p.lat, p.lon, d.first, d.second) > 5)
        }
        // the real one stands on every position
        assertEquals(4, (1L..60L).map { Net.crowd(p, Settings(salt = it)).real }.toSet().size)
    }

    @Test
    fun citiesAreWhereTheyShouldBe() {
        assertTrue(Cities.all.size > 170)
        assertEquals(Cities.all.size, Cities.all.map { it.id }.toSet().size)
        assertTrue(Cities.all.all { it.lat in -90.0..90.0 && it.lon in -180.0..180.0 })
        assertEquals("Орёл", Cities.search("орел").single().name)
        assertEquals("Ростов-на-Дону", Cities.search("ростов на").single().name)
        assertEquals(635.0, Cities.distance(55.75, 37.62, 59.94, 30.31), 10.0)
    }

    @Test
    fun readsCoordinates() {
        assertEquals(55.75 to 37.62, coordinates("55.75, 37.62"))
        assertEquals(55.75 to 37.62, coordinates("55,75 37,62"))
        assertEquals(-8.65 to 115.22, coordinates("-8.65,115.22"))
        assertNull(coordinates("Казань"))
        assertNull(coordinates("95, 10"))
    }

    private fun hour(i: Int, temp: Float = 18f, code: Int = 0, rain: Float = 0f, day: Boolean = i % 24 in 7..20) = Hour(i * HOUR, temp, temp, code, day, rain, if (rain > 0) 90 else 0, 2f, humidity = 50, cloud = 5)
    private fun forecast(hours: List<Hour>, soon: List<Float> = emptyList()) = Forecast(0, 0, hours[0], hours, emptyList(), 0, soon)

    @Test
    fun saysWhenRainComes() {
        val f = forecast(List(60) { hour(it) })
        assertEquals("Ближайшие часы без осадков", f.copy(soon = List(12) { 0f }).soonWords(60))
        assertEquals("Дождь начнётся через 30 мин", f.copy(soon = listOf(0f, 0f, 1f, 1f)).soonWords(0))
        assertEquals("Дождь закончится через 30 мин", f.copy(soon = listOf(1f, 1f, 0f, 0f)).soonWords(0))
        assertEquals("Дождь не закончится в ближайшие часы", f.copy(soon = listOf(1f, 1f)).soonWords(0))
        assertEquals("Нет свежих данных об осадках", f.copy(soon = listOf(1f, 1f)).soonWords(9000))
        assertEquals("Снег начнётся через 15 мин", forecast(List(60) { hour(it, -3f) }, listOf(0f, 1f)).soonWords(0))
    }

    @Test
    fun picksTheBestTime() {
        // it rains until noon and is dry after
        val f = forecast(List(72) { hour(it, rain = if (it < 12) 2f else 0f) })
        val walk = Plans.best(Plans.all.first { it.id == "walk" }, f, 0, 0f).second!!
        assertTrue("$walk", walk.score > 0.9f && walk.from >= 12 * HOUR && f.hourOf(walk.from) in 7..20)
        val stars = Plans.best(Plans.all.first { it.id == "stars" }, f, 0, 0f).second!!
        assertTrue("$stars", f.hourOf(stars.from).let { it > 20 || it < 7 })
        val bad = Plans.best(Plans.all.first { it.id == "walk" }, forecast(List(72) { hour(it, rain = 3f) }), 0, 0f).second!!
        assertEquals("осадки", bad.reason)
        assertTrue(bad.score < 0.1f)
        for (p in Plans.all) Plans.best(p, real, real.now.time, 0f)
    }

    @Test
    fun learnsWhatIsCold() {
        val f = forecast(List(60) { hour(it, 14.5f) })
        assertEquals("Лонгслив или рубашка", wear(f, Settings(), 0).first)
        assertEquals("Худи или лёгкая куртка", wear(f, Settings(comfort = -2f), 0).first)
        assertTrue("Зонт" in wear(forecast(List(60) { hour(it, 10f, 61, 1f) }), Settings(), 0).second)
    }

    @Test
    fun warnsOnlyWhenNeeded() {
        val calm = forecast(List(60) { hour(it) }, List(12) { 0f })
        assertTrue(Alerts.find(calm, Settings(), 0).isEmpty())
        val frost = forecast(List(60) { hour(it, 3f - it) }, listOf(0f, 0f, 1f))
        assertEquals(listOf("rain", "frost"), Alerts.find(frost, Settings(), 0).map { it.first })
    }

    @Test
    fun moonAndUnits() {
        // full moon of 24 December 2026, 01:28 UTC
        assertEquals(0.5f, moon(1798075680), 0.02f)
        assertEquals("−3°", Settings().degrees(-3.4f))
        assertEquals("0°", Settings().degrees(-0.3f))
        assertEquals("32°", Settings(fahrenheit = true).degrees(0f))
        assertEquals("756 мм", Settings().weight(1007.5f))
    }
}
