package com.mahmoud.somimusic

import com.mahmoud.somimusic.ai.AiException
import com.mahmoud.somimusic.ai.SomiAiSoundTuner
import com.mahmoud.somimusic.audio.SomiAudioPresets
import com.mahmoud.somimusic.audio.SomiSoundProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SomiSoundProfileTest {

    @Test
    fun `every band surrounds the frequency it is labelled with`() {
        val centers = SomiAudioPresets.BAND_CENTERS
        val edges = SomiAudioPresets.BAND_EDGES
        assertEquals(centers.size, edges.size)
        centers.forEachIndexed { band, center ->
            assertTrue("$center Hz lies below its upper edge", center < edges[band])
            if (band > 0) assertTrue("$center Hz lies above the band before", center > edges[band - 1])
        }
        assertEquals(20_000f, edges.last())
    }

    @Test
    fun `the preamp makes room for the loudest boost and no more`() {
        val gains = SomiAudioPresets.MICRO_DETAIL_REFERENCE.gainsDb
        assertEquals(-(gains.max() + 0.8f), SomiAudioPresets.MICRO_DETAIL_REFERENCE.preampDb, 0.001f)
        assertEquals(0f, SomiAudioPresets.PURE_BIT_PERFECT.preampDb)
        assertEquals(0f, SomiSoundProfile("cuts only", gainsDb = List(10) { -2f }).preampDb)
    }

    @Test
    fun `a model's curve is held to a gentle range`() {
        val profile = SomiAiSoundTuner.readProfile(
            """{"name":"  ","description":"x","gainsDb":[20,-20,1,"2",0,0,0,0,0,0.5],"bypassAllDsp":true}""",
        )
        assertEquals("SomiAI", profile.name)
        assertEquals(listOf(6f, -6f, 1f, 2f, 0f, 0f, 0f, 0f, 0f, 0.5f), profile.gainsDb)
        assertEquals(false, profile.bypassAllDsp)
    }

    @Test
    fun `half a curve is not applied`() {
        for (answer in listOf("""{"name":"a","gainsDb":[1,2,3]}""", """{"name":"a"}""", "{}", "nonsense")) {
            assertThrows(AiException::class.java) { SomiAiSoundTuner.readProfile(answer) }
        }
    }
}
