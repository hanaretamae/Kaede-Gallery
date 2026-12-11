package com.hanaretamae.kaede.ui.gallery

import com.hanaretamae.kaede.core.model.GalleryDetailLine
import kotlin.test.Test
import kotlin.test.assertEquals

class DetailLineGroupingTest {
    private fun line(text: String, level: Int) = GalleryDetailLine(
        text = text,
        urls = emptyList(),
        isBullet = true,
        indentLevel = level,
        linkedNoteId = null,
    )

    private fun l(text: String, level: Int) = DetailLineBlock.Line(line(text, level))

    @Test
    fun nestsEachDeeperRunInsideItsParent() {
        val lines = listOf(
            line("a", 0),
            line("a.1", 1),
            line("a.1.1", 2),
            line("a.2", 1),
            line("b", 0),
            line("b.1", 1),
        )

        assertEquals(
            listOf(
                l("a", 0),
                DetailLineBlock.Nested(
                    listOf(
                        l("a.1", 1),
                        DetailLineBlock.Nested(listOf(l("a.1.1", 2))),
                        l("a.2", 1),
                    ),
                ),
                l("b", 0),
                DetailLineBlock.Nested(listOf(l("b.1", 1))),
            ),
            groupDetailLines(lines),
        )
    }

    @Test
    fun skippedLevelsAddOnlyOneFrame() {
        assertEquals(
            listOf(l("a", 0), DetailLineBlock.Nested(listOf(l("a.deep", 3)))),
            groupDetailLines(listOf(line("a", 0), line("a.deep", 3))),
        )
    }

    @Test
    fun flatAndUniformlyIndentedLinesStayUnframed() {
        assertEquals(
            listOf(l("x", 0), l("y", 0)),
            groupDetailLines(listOf(line("x", 0), line("y", 0))),
        )
        assertEquals(
            listOf(l("x", 2), l("y", 2)),
            groupDetailLines(listOf(line("x", 2), line("y", 2))),
        )
        assertEquals(emptyList(), groupDetailLines(emptyList()))
    }

    @Test
    fun eachFirstLevelLineStartsAnIndependentSectionWithItsNestedLines() {
        val a1 = DetailLineBlock.Nested(listOf(l("a.1", 1)))
        val c1 = DetailLineBlock.Nested(listOf(l("c.1", 1)))
        assertEquals(
            listOf(listOf(l("a", 0), a1), listOf(l("b", 0)), listOf(l("c", 0), c1)),
            detailLineSections(listOf(l("a", 0), a1, l("b", 0), l("c", 0), c1)),
        )
    }

    @Test
    fun nestedLinesBeforeAnyFirstLevelLineFormTheirOwnSection() {
        val deep = DetailLineBlock.Nested(listOf(l("deep", 1)))
        assertEquals(
            listOf(listOf(deep), listOf(l("top", 0))),
            detailLineSections(listOf(deep, l("top", 0))),
        )
        assertEquals(emptyList(), detailLineSections(emptyList()))
    }

    @Test
    fun aShallowerLineAfterADeepStartClosesTheFrame() {
        assertEquals(
            listOf(DetailLineBlock.Nested(listOf(l("deep", 1))), l("top", 0)),
            groupDetailLines(listOf(line("deep", 1), line("top", 0))),
        )
    }
}
