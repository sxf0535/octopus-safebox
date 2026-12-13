package com.zhangyuanquan.safebox.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 词典的完整性闸门：英文翻译漏没漏、占位符对不对齐、有没有把中文原样漏进英文表。
 * 这些检查比任何单条翻译都重要——它们保证界面不会开出 "null" 或空词。
 */
class LangTest {

    @Test
    fun enCoversEveryZhKey() {
        val missing = Dict.ZH.keys - Dict.EN.keys
        if (missing.isNotEmpty()) fail("EN 缺少的 key: ${missing.take(10)}（共 ${missing.size} 个）")
    }

    @Test
    fun zhHasNoEmptyValues() {
        Dict.ZH.forEach { (k, v) -> assertTrue("ZH 空值: $k", v.isNotEmpty()) }
    }

    /** lang.zh 的值按惯例就是「中文」两个字，允许；其余 EN 值不得残留汉字。 */
    @Test
    fun enValuesHaveNoLeftoverChinese() {
        val offenders = Dict.EN.filter { (k, v) ->
            k != "lang.zh" && v.any { c -> c.code in 0x4E00..0x9FFF }
        }
        if (offenders.isNotEmpty()) fail("EN 残留中文: $offenders")
    }

    /** 模板占位符 %N$s 必须两语一一对应，否则参数会原样露出来。 */
    @Test
    fun placeholdersMatchBetweenLanguages() {
        val re = Regex("%(\\d+)\\\$s")
        for ((k, zh) in Dict.ZH) {
            val en = Dict.EN[k] ?: continue
            val a = re.findAll(zh).map { it.groupValues[1] }.toSet()
            val b = re.findAll(en!!).map { it.groupValues[1] }.toSet()
            if (a != b) fail("占位符不一致: $k zh=$a en=$b")
        }
    }

    @Test
    fun tFollowsCurrentLanguage_andFallsBackToKey() {
        try {
            L.use("en")
            assertEquals("Vault", L.t("bottombar.0"))
            L.use("zh")
            assertEquals("密码", L.t("bottombar.0"))
            assertEquals("no.such.key", L.t("no.such.key"))
        } finally {
            L.use("zh")   // 别把全局状态留给其他测试
        }
    }

    @Test
    fun fReplacesPositionalArgs() {
        try {
            L.use("zh")
            assertEquals("主密码至少 8 位", L.f("vaultmanager.0", 8))
            L.use("en")
            assertEquals("Backup password needs at least 8 characters", L.f("backup.0", 8))
        } finally {
            L.use("zh")
        }
    }
}
