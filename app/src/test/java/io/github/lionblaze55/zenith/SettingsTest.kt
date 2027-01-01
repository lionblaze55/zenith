package io.github.lionblaze55.zenith

import io.github.lionblaze55.zenith.data.AppSettings
import io.github.lionblaze55.zenith.data.Place
import io.github.lionblaze55.zenith.render.Layers
import io.github.lionblaze55.zenith.render.Look
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsTest {
    @Test fun `comes back as it was saved`() {
        val s = AppSettings(
            layers = Layers(ground = false, ecliptic = true), look = Look(labelScale = 1.2f, nightMode = true),
            autoLocation = false, manualPlace = Place(40.71, -74.01, "New York, NY"), seenWelcome = true,
            lessons = mapOf("north" to 0, "quiz-stars" to 17),
        )
        assertEquals(s, AppSettings.fromJson(s.toJson()))
    }

    /** Saved by Zenith 1.5.1, before the settings saved themselves. Updating mustn't lose anything. */
    @Test fun `reads what older versions saved`() {
        val old = """{"layers":{"constellationLines":true,"constellationArt":false,"constellationNames":true,"boundaries":true,
            "starNames":true,"planets":true,"deepSky":false,"milkyWay":true,"equatorialGrid":false,"horizonGrid":false,"ecliptic":true,
            "ground":true,"compass":true,"atmosphere":true,"refraction":true},"look":{"starBrightness":1,"milkyWay":1.25,
            "groundOpacity":0.9200000166893005,"lightPollution":0.10000000149011612,"artOpacity":0.5,"twinkle":true,"spikes":true,
            "nightMode":false,"labelScale":1.2000000476837158},"startPointing":false,"autoLocation":false,
            "manualPlace":{"lat":35.2,"lon":-111.65,"name":"Flagstaff, AZ"},"keepScreenOn":true,"batterySaver":true,
            "checkUpdates":false,"seenWelcome":true}"""
        val expected = AppSettings(
            layers = Layers(constellationArt = false, boundaries = true, deepSky = false, ecliptic = true),
            look = Look(milkyWay = 1.25f, twinkle = true, labelScale = 1.2f),
            startPointing = false, autoLocation = false, manualPlace = Place(35.2, -111.65, "Flagstaff, AZ"),
            batterySaver = true, checkUpdates = false, seenWelcome = true,
        )
        assertEquals(expected, AppSettings.fromJson(old))
    }

    @Test fun `new and removed settings are no problem`() {
        assertEquals(AppSettings(keepScreenOn = false), AppSettings.fromJson("""{"keepScreenOn":false,"removedLongAgo":[1,2],"look":{}}"""))
    }
}
