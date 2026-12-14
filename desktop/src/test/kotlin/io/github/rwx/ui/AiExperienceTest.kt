package io.github.rwx.ui

import io.github.rwx.ai.learn.AiExperience
import io.github.rwx.ai.learn.AiExperienceAdvice
import io.github.rwx.ai.learn.AiExperienceRecord
import io.github.rwx.ai.learn.AiExperienceStore
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AiExperienceTest {

    private fun record(
        outcome: String,
        faction: String = "",
        units: Map<String, Int> = emptyMap(),
        attackTick: Long = 0L,
        ticks: Long = 1000L,
        difficulty: String = "normal",
        map: String = "map.tmx",
    ): AiExperienceRecord = AiExperienceRecord().apply {
        this.mapKey = map
        this.difficulty = difficulty
        this.outcome = outcome
        this.ticks = ticks
        this.faction = faction
        this.firstAttackTick = attackTick
        this.units.putAll(units)
    }

    @Test
    fun `record line roundtrip keeps every field`() {
        val source = record(
            outcome = "win",
            faction = "选择专精迷你",
            units = linkedMapOf("lightGunship" to 120, "helicopter" to 40),
            attackTick = 3200L,
            ticks = 24000L,
        ).apply {
            peakUnits = 320
            unitsBuilt = 280
            unitsLost = 180
            creditsSpent = 45000L
        }
        val parsed = AiExperienceRecord.fromLine(source.toLine())
        assertNotNull(parsed)
        assertEquals(source.mapKey, parsed.mapKey)
        assertEquals(source.difficulty, parsed.difficulty)
        assertEquals(source.outcome, parsed.outcome)
        assertEquals(source.ticks, parsed.ticks)
        assertEquals(source.faction, parsed.faction)
        assertEquals(source.firstAttackTick, parsed.firstAttackTick)
        assertEquals(source.peakUnits, parsed.peakUnits)
        assertEquals(source.unitsBuilt, parsed.unitsBuilt)
        assertEquals(source.unitsLost, parsed.unitsLost)
        assertEquals(source.creditsSpent, parsed.creditsSpent)
        assertEquals(source.units, parsed.units)
    }

    @Test
    fun `unknown fields are ignored and wrong version is rejected`() {
        val withExtra = AiExperienceRecord.fromLine("v=1|map=a.tmx|diff=normal|outcome=win|ticks=10|future=x")
        assertNotNull(withExtra)
        assertEquals("a.tmx", withExtra.mapKey)

        assertNull(AiExperienceRecord.fromLine("v=99|map=a.tmx|outcome=win|ticks=10"))
        assertNull(AiExperienceRecord.fromLine("map=a.tmx|outcome=win|ticks=10"))
        assertNull(AiExperienceRecord.fromLine(""))
    }

    @Test
    fun `map key is reduced to file name`() {
        assertEquals("a.tmx", AiExperience.normalizeMapKey("D:\\Game\\maps\\a.tmx"))
        assertEquals("a.tmx", AiExperience.normalizeMapKey("maps/skirmish/a.tmx"))
        assertEquals("a.tmx", AiExperience.normalizeMapKey("a.tmx"))
        assertEquals("", AiExperience.normalizeMapKey(null))
    }

    @Test
    fun `store appends and reloads`() {
        val dir = File(System.getProperty("java.io.tmpdir"), "rwx-ai-exp-test-" + System.nanoTime())
        dir.mkdirs()
        val store = AiExperienceStore(File(dir, "ai-experience.log"))
        assertTrue(store.append(record("win")))
        assertTrue(store.append(record("lose")))
        assertEquals(2, store.size())
        val all = store.loadAll()
        assertEquals(2, all.size)
        assertEquals("win", all[0].outcome)
        assertEquals("lose", all[1].outcome)
        store.clear()
        assertEquals(0, store.size())
        dir.deleteRecursively()
    }

    @Test
    fun `store skips unusable records`() {
        val dir = File(System.getProperty("java.io.tmpdir"), "rwx-ai-exp-test-" + System.nanoTime())
        dir.mkdirs()
        val store = AiExperienceStore(File(dir, "ai-experience.log"))
        assertTrue(!store.append(record("win", ticks = 0L)))
        assertTrue(!store.append(record("win", map = "")))
        assertEquals(0, store.size())
        dir.deleteRecursively()
    }

    @Test
    fun `advice returns empty below min sample`() {
        val few = listOf(record("win"), record("lose"))
        assertEquals(0, AiExperienceAdvice.from(few, 4).sampleSize)
    }

    @Test
    fun `advice ranks winning units above losing ones`() {
        val records = mutableListOf<AiExperienceRecord>()
        // 4 胜都用 gunship，4 负都用 bomber
        repeat(4) { records.add(record("win", units = mapOf("gunship" to 50))) }
        repeat(4) { records.add(record("lose", units = mapOf("bomber" to 50))) }
        val advice = AiExperienceAdvice.from(records, 4)
        assertEquals(8, advice.sampleSize)
        assertEquals(0.5, advice.winRate, 0.001)
        assertTrue(advice.preferredUnits.contains("gunship"))
        assertTrue(!advice.preferredUnits.contains("bomber"))
        assertTrue(advice.unitWeight("gunship") > 1.0)
        assertEquals(1.0, advice.unitWeight("bomber"), 0.001)
        assertEquals(1.0, advice.unitWeight("unknown"), 0.001)
    }

    @Test
    fun `advice picks faction only when clearly better`() {
        val records = mutableListOf<AiExperienceRecord>()
        repeat(4) { records.add(record("win", faction = "good")) }
        repeat(4) { records.add(record("lose", faction = "bad")) }
        val advice = AiExperienceAdvice.from(records, 4)
        assertEquals("good", advice.recommendedFaction)
        assertTrue(advice.prefersFaction("good"))
        assertTrue(!advice.prefersFaction("bad"))
    }

    @Test
    fun `advice averages attack tick over wins only`() {
        val records = mutableListOf<AiExperienceRecord>()
        repeat(4) { records.add(record("win", attackTick = 3000L)) }
        repeat(4) { records.add(record("lose", attackTick = 9000L)) }
        val advice = AiExperienceAdvice.from(records, 4)
        assertEquals(3000L, advice.suggestedFirstAttackTick)
    }

    @Test
    fun `confidence grows with sample size and saturates`() {
        val small = AiExperienceAdvice.from(List(4) { record("win") }, 4)
        val large = AiExperienceAdvice.from(List(60) { record("win") }, 4)
        assertTrue(small.confidence < large.confidence)
        assertEquals(1.0, large.confidence, 0.001)
    }
}
