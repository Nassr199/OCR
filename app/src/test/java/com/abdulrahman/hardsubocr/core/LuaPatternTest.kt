package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 3.0.63: Lua's patterns as Lua matches them ([LuaPattern]). What is expected here is what Lua 5.1 answers. */
class LuaPatternTest {
    @Test fun a_pattern_finds_what_lua_finds() {
        assertEquals("{\\bord2}", "{\\bord2}abc{\\i1}".lmatch("^{\\[^}]-}")); assertNull("abc".lmatch("^b"))
        assertEquals(listOf("frz", "-12.5"), "\\t(\\frz-12.5)".lgroups("\\(%a%a+)([%d%.%-]+)"))
        assertEquals("(a(b)c)", "x(a(b)c)d".lmatch("%b()")); assertEquals("&H12&", "\\1a&H12&\\bord1".lmatch("%b&&"))
        assertEquals("the shortest, the longest", listOf("", "aaa"), listOf("aaa".lmatch("a-"), "aaa".lmatch("a*")))
        assertEquals("3", "ab33".lmatch("(%d)%1")); assertEquals("]", "a]".lmatch("[]]")); assertEquals("-", "a-b".lmatch("[%-]")); assertEquals("b", "b".lmatch("[a-c]"))
        assertEquals("مرحبا", "مرحبا بكم".lmatch("^%S+"))
    }

    @Test fun and_puts_in_its_place_what_lua_puts() {
        assertEquals("b2a1", "a1b2".lsub("^(%a%d)(%a%d)$", "%2%1")); assertEquals("<a><b>", "ab".lsub("%a", "<%0>")); assertEquals("<a><b>", "ab".lsub("%a", "<%1>"))
        assertEquals("-a-b-", "ab".lsub("", "-")); assertEquals("xbc" to 1, "abc".lsubn("^a*", "x")); assertEquals("a%b", "a.b".lsub("%.", "%%"))
        assertEquals("one two", "one two".lsub("%d+") { "never" }); assertEquals("1", "one".lsub("%a+") { "1" }); assertEquals("a:b", "a b".lsub("(%s)") { if (it[0] == " ") ":" else null })
        assertEquals(listOf("\\bord", "\\3c"), "\\bord2\\3c&H00&".lall("\\%d?%a+").map { it.first }.toList())
        assertEquals("a%.b%[c%]%-%$", LuaPattern.plain("a.b[c]-$"))
    }
}
