package io.github.chandrilan.syncline

import io.github.chandrilan.syncline.state.FilterRule
import io.github.chandrilan.syncline.state.FilterRule.Kind
import io.github.chandrilan.syncline.state.FilterRule.Wish
import io.github.chandrilan.syncline.state.TaskDraft
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class FilterRuleTest {
    @Test
    fun `writes patterns for people who do not know them`() {
        fun pattern(kind: Kind, text: String) = FilterRule(false, kind, text).pattern
        assertEquals("*.{jpg,JPG,mp3,MP3}", pattern(Kind.Ending, ".jpg, *.MP3 jpg"))
        assertEquals("*.7", pattern(Kind.Ending, "7"))
        assertEquals("Alt [1]/**".replace("[1]", "\\[1\\]"), pattern(Kind.Folder, "/Alt [1]/"))
        assertEquals("IMG*", pattern(Kind.Start, "IMG"))
        assertEquals("*Kopie*", pattern(Kind.Contains, " Kopie "))
        assertEquals("what\\?.txt", pattern(Kind.Name, "what?.txt"))
        assertEquals("a/**/b", pattern(Kind.Pattern, "a/**/b"))
        for (kind in Kind.entries - Kind.Everything) assertNull(pattern(kind, " "))
    }

    @Test
    fun `reads them back, and never shows a pattern as something else`() {
        for (kind in Kind.entries) {
            val rule = FilterRule(true, kind, if (kind == Kind.Everything) "" else if (kind == Kind.Ending) "jpg, mp3" else if (kind == Kind.Pattern) "/a/*.txt" else "x [1]")
            assertEquals(rule, FilterRule.of(rule.line!!))
        }
        assertEquals(listOf(Kind.Folder, Kind.Start, Kind.Start), TaskDraft.DEFAULT_FILTERS.lines().map { FilterRule.of(it).kind })
        for (pattern in listOf("*.jpg", "/top.txt*", "a?b", "{a,b}/**", "**", "*.{jpg,png}")) {
            val rule = FilterRule.of("- $pattern")
            assertEquals(pattern, rule.pattern)
        }
        assertEquals(Kind.Pattern, FilterRule.of("- *.jpg").kind)
    }

    @Test
    fun `puts a rule where it works`() {
        val start = "- .thumbnails/**"
        val only = FilterRule.add(FilterRule.add(start, Wish.Only, Kind.Ending, "7"), Wish.Only, Kind.Name, "a")
        assertEquals("- .thumbnails/**\n+ *.7\n+ a\n- *", only)
        val skip = FilterRule.add(only, Wish.Skip, Kind.Folder, "Alt")
        assertEquals("- .thumbnails/**\n- Alt/**\n+ *.7\n+ a\n- *", skip)
        assertEquals("+ b\n$skip", FilterRule.add(skip, Wish.Always, Kind.Name, "b"))
        assertEquals("- Alt/**\n+ a\n- *", FilterRule.add("+ a\n- *", Wish.Skip, Kind.Folder, "Alt"))
        assertEquals(only, FilterRule.add(only, Wish.Skip, Kind.Name, " "))
    }
}
