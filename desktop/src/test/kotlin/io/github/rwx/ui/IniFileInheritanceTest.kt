package io.github.rwx.ui

import com.corrodinggames.rts.gameFramework.utility.IniFile
import java.io.ByteArrayInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 回归测试：IniFile 节继承（层叠覆盖）。
 *
 * 约定：父节 [core]，子层节 [core.1]、[core.2]…（名字以 .数字 结尾且去掉后缀的父节存在）。
 * 逻辑节 core 的生效内容 = [core] + 按数字顺序叠加 [core.1]、[core.2]…，后者覆盖前者；
 * 子层不单独出现在节枚举里，读取/枚举/哈希/未用 key 校验全部按生效视图。
 */
class IniFileInheritanceTest {

    private fun ini(text: String): IniFile =
        IniFile(ByteArrayInputStream(text.toByteArray(Charsets.UTF_8)), "test.ini")

    @Test
    fun `child layer overlays parent and is hidden from section enumeration`() {
        val f = ini(
            """
            [core]
            name: base
            hp: 100
            [core.1]
            hp: 250
            armor: 3
            """.trimIndent()
        )
        assertEquals("base", f.getValue("core", "name"))
        assertEquals("250", f.getValue("core", "hp"))
        assertEquals("3", f.getValue("core", "armor"))
        assertNull(f.getValue("core.1", "hp"))
        assertTrue(f.hasSection("core"))
        assertFalse(f.hasSection("core.1"))
        assertTrue(f.rwxIsInheritanceLayer("core.1"))
        assertFalse(f.rwxIsInheritanceLayer("core"))
        assertEquals("core", f.rwxOriginOf("core", "name"))
        assertEquals("core.1", f.rwxOriginOf("core", "hp"))
        assertEquals("core.1", f.rwxOriginOf("core", "armor"))

        @Suppress("UNCHECKED_CAST")
        val map = f.sectionsMap as Map<String, Map<String, String>>
        assertEquals(setOf("core"), map.keys)
        assertEquals(mapOf("name" to "base", "hp" to "250", "armor" to "3"), map["core"])
    }

    @Test
    fun `layers stack in numeric order not textual order`() {
        val f = ini(
            """
            [core]
            k: 0
            [core.10]
            k: 10
            [core.2]
            k: 2
            [core.1]
            k: 1
            """.trimIndent()
        )
        assertEquals("10", f.getValue("core", "k"))
        assertEquals("core.10", f.rwxOriginOf("core", "k"))
    }

    @Test
    fun `nested layer path sorts between parent layer and next sibling`() {
        // 顺序：core < core.1 < core.1.2 < core.2
        val nestedWinsOverOne = ini(
            """
            [core]
            a: root
            b: root
            [core.1]
            a: one
            b: one
            [core.1.2]
            b: one-two
            """.trimIndent()
        )
        assertEquals("one", nestedWinsOverOne.getValue("core", "a"))
        assertEquals("one-two", nestedWinsOverOne.getValue("core", "b"))
        assertEquals("core.1.2", nestedWinsOverOne.rwxOriginOf("core", "b"))
        assertTrue(nestedWinsOverOne.rwxIsInheritanceLayer("core.1.2"))
        assertFalse(nestedWinsOverOne.hasSection("core.1.2"))

        val siblingWins = ini(
            """
            [core]
            b: root
            [core.1.2]
            b: one-two
            [core.2]
            b: two
            """.trimIndent()
        )
        assertEquals("two", siblingWins.getValue("core", "b"))
        assertEquals("core.2", siblingWins.rwxOriginOf("core", "b"))
    }

    @Test
    fun `dotted section names that are not numeric layers stay plain sections`() {
        val f = ini(
            """
            [core]
            name: base
            [canBuild_DR.yang Tank]
            build: 1
            [canBuild_76.2mm Anti-Air Vehicle_猎户座]
            build: 2
            """.trimIndent()
        )
        assertFalse(f.rwxIsInheritanceLayer("canBuild_DR.yang Tank"))
        assertEquals("1", f.getValue("canBuild_DR.yang Tank", "build"))
        assertEquals("2", f.getValue("canBuild_76.2mm Anti-Air Vehicle_猎户座", "build"))
        val sections = f.getSectionsStartingWith("canBuild_")
        assertEquals(
            setOf("canBuild_DR.yang Tank", "canBuild_76.2mm Anti-Air Vehicle_猎户座"),
            sections.toSet()
        )
    }

    @Test
    fun `orphan dot number section without parent is treated as plain section`() {
        val f = ini(
            """
            [foo.1]
            x: 1
            """.trimIndent()
        )
        assertFalse(f.hasSection("foo"))
        assertTrue(f.hasSection("foo.1"))
        assertFalse(f.rwxIsInheritanceLayer("foo.1"))
        assertEquals("1", f.getValue("foo.1", "x"))
        assertNull(f.getValue("foo", "x"))
    }

    @Test
    fun `enumeration and prefix queries return logical section only`() {
        val f = ini(
            """
            [turret_0]
            x: 1
            turret_0_a: base
            [turret_0.1]
            y: 2
            turret_0_b: extra
            [turret_1]
            x: 9
            """.trimIndent()
        )
        assertEquals(listOf("turret_0", "turret_1"), f.getSectionsStartingWith("turret_").toList())
        assertEquals(listOf("turret_0", "turret_1"), f.getSectionsStartingWithOr("turret_", "zzz_").toList())
        assertEquals(listOf("turret_0"), f.getSectionsWithKey("y").toList())
        assertEquals(listOf("turret_0"), f.getSectionsWithKeyStartingWith("turret_0_").toList())
        assertEquals(
            listOf("x", "turret_0_a", "y", "turret_0_b"),
            f.getKeysStartingWith("turret_0", "").toList()
        )
        assertTrue(f.hasKeyStartingWith("turret_0", "y"))
        assertFalse(f.hasKeyStartingWith("turret_1", "y"))
        assertTrue(f.isSectionNotEmpty("turret_0"))
        assertFalse(f.isSectionNotEmpty("turret_0.1"))
    }

    @Test
    fun `setValue writes back to the layer that defines the key`() {
        val f = ini(
            """
            [core]
            a: 1
            [core.1]
            b: 2
            """.trimIndent()
        )
        f.setValue("core", "b", "20")
        assertEquals("20", f.getValue("core", "b"))
        assertEquals("core.1", f.rwxOriginOf("core", "b"))
        f.setValue("core", "a", "10")
        assertEquals("10", f.getValue("core", "a"))
        assertEquals("core", f.rwxOriginOf("core", "a"))
        // 新 key 落到根节，不破坏已有覆盖关系
        f.setValue("core", "c", "30")
        assertEquals("30", f.getValue("core", "c"))
        assertEquals("core", f.rwxOriginOf("core", "c"))
        assertEquals("20", f.getValue("core", "b"))

        f.setValueIfMissing("core", "b", "999")
        assertEquals("20", f.getValue("core", "b"))
        f.setValueIfMissing("core", "d", "40")
        assertEquals("40", f.getValue("core", "d"))
        assertEquals("core", f.rwxOriginOf("core", "d"))
    }

    @Test
    fun `unused key check accepts keys read through layers and ignores shadowed parent values`() {
        val ok = ini(
            """
            [core]
            name: base
            hp: 100
            [core.1]
            hp: 250
            """.trimIndent()
        )
        assertEquals("base", ok.getString("core", "name", null))
        assertEquals("250", ok.getString("core", "hp", null))
        ok.checkForUnusedKeys()

        val missing = ini(
            """
            [core]
            name: base
            [core.1]
            armor: 3
            """.trimIndent()
        )
        assertEquals("base", missing.getString("core", "name", null))
        val ex = assertFailsWith<RuntimeException> { missing.checkForUnusedKeys() }
        assertTrue(ex.message!!.contains("armor"), "unexpected message: ${ex.message}")
    }

    @Test
    fun `merge flattens parent layers as defaults and keeps child root values`() {
        val parent = ini(
            """
            [core]
            name: parent
            hp: 100
            [core.1]
            hp: 200
            speed: 7
            """.trimIndent()
        )
        val child = ini(
            """
            [core]
            hp: 500
            [core.1]
            armor: 1
            """.trimIndent()
        )
        child.merge(parent)
        assertEquals("500", child.getValue("core", "hp"), "child root must beat parent layer")
        assertEquals("parent", child.getValue("core", "name"))
        assertEquals("7", child.getValue("core", "speed"))
        assertEquals("1", child.getValue("core", "armor"))
        assertFalse(child.hasSection("core.1"))
        // 父文件的子层被扁平进根节（speed 来源为 core），子文件自己的子层仍保留（armor 来源为 core.1）
        assertEquals("core", child.rwxOriginOf("core", "speed"))
        assertEquals("core.1", child.rwxOriginOf("core", "armor"))
    }

    @Test
    fun `hash reflects effective view`() {
        val flat = ini(
            """
            [core]
            a: 1
            b: 2
            """.trimIndent()
        )
        val layered = ini(
            """
            [core]
            a: 1
            [core.1]
            b: 2
            """.trimIndent()
        )
        assertEquals(flat.hash, layered.hash)
    }
}
