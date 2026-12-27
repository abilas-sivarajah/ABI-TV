package de.aniworld.tv.data.remote

import de.aniworld.tv.data.model.LiveTvChannel
import de.aniworld.tv.data.model.LiveTvNode
import kotlin.test.Test
import kotlin.test.assertEquals

class LiveTvTreeTest {

    private fun episode(name: String, id: Int) =
        LiveTvChannel("$id", name, "", "http://example.test/series/u/p/$id.mkv", "custom", group = "DE Serien")

    private fun leaves(node: LiveTvNode): List<LiveTvNode> =
        (if (node.channels.isEmpty()) emptyList() else listOf(node)) + node.children.flatMap(::leaves)

    @Test
    fun serieMitVerschiedenerGrossschreibungBleibtVollstaendig() {
        val tree = LiveTvTree.buildGrouped(
            listOf(episode("Dark S01 E01", 1), episode("DARK S01 E03", 3), episode("Dark S01 E02", 2), episode("Alf S01 E01", 4)),
            "iptv:"
        )
        val shows = tree.flatMap(::leaves)
        assertEquals(listOf("Alf", "Dark"), shows.map { it.title })
        assertEquals(listOf("S01 E01", "S01 E02", "S01 E03"), shows.last().channels.map { it.name })
    }
}
