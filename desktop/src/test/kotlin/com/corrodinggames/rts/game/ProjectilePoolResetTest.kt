package com.corrodinggames.rts.game

import java.lang.reflect.Field
import java.lang.reflect.Modifier
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 校验 Projectile 对象池的字段重置：rwxResetFields() 必须把所有实例字段恢复成
 * 「刚 new 出来」的状态，否则复用的抛射物会带上上一发的状态（目标、伤害、颜色、标记等）。
 */
class ProjectilePoolResetTest {

    private fun collectFields(type: Class<*>): List<Field> {
        val list = ArrayList<Field>()
        var c: Class<*>? = type
        while (c != null && c != Any::class.java) {
            for (f in c.declaredFields) {
                if (!Modifier.isStatic(f.modifiers)) {
                    list.add(f)
                }
            }
            c = c.superclass
        }
        return list
    }

    @Test
    fun resetFieldsMatchesFreshProjectile() {
        val fresh = Projectile(true)
        val used = Projectile(true)
        val fields = collectFields(Projectile::class.java)
        for (f in fields) {
            if (Modifier.isFinal(f.modifiers)) continue
            f.isAccessible = true
            when (f.type) {
                java.lang.Boolean.TYPE -> f.setBoolean(used, true)
                java.lang.Byte.TYPE -> f.setByte(used, 7)
                java.lang.Short.TYPE -> f.setShort(used, 7)
                java.lang.Integer.TYPE -> f.setInt(used, 123456)
                java.lang.Long.TYPE -> f.setLong(used, 987654321L)
                java.lang.Float.TYPE -> f.setFloat(used, 12.5f)
                java.lang.Double.TYPE -> f.setDouble(used, 12.5)
                else -> f.set(used, null)
            }
        }
        // 破坏性修改必须生效，否则测试无意义
        assertEquals(123456, Projectile::class.java.getDeclaredField("color").also { it.isAccessible = true }.getInt(used))
        val destroyed = fields.first { it.name == "isDestroyed" }
        destroyed.isAccessible = true
        assertEquals(true, destroyed.getBoolean(used))

        used.rwxResetFields()

        for (f in fields) {
            // objectId 由 GameObject 注册表分配，重置由复用路径单独处理（先置 0 再重新注册）
            if (f.name == "objectId") continue
            f.isAccessible = true
            assertEquals(f.get(fresh), f.get(used), "field ${f.name} not reset by rwxResetFields()")
        }
    }
}
