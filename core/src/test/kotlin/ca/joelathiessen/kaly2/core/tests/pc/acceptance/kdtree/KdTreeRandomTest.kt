package ca.joelathiessen.kaly2.core.tests.pc.acceptance.kdtree

import ags.utils.dataStructures.trees.thirdGenKD.KdTree
import ags.utils.dataStructures.trees.thirdGenKD.SquareEuclideanDistanceFunction
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Random

/** Adds and removes random points, many of them in the same place, and compares the tree with a plain list. */
class KdTreeRandomTest {
    private val CLOSE_DIST_SQ = 1.0

    private class Entry(val id: Int, val point: DoubleArray) {
        fun distSq(to: DoubleArray) = ((point[0] - to[0]) * (point[0] - to[0])) + ((point[1] - to[1]) * (point[1] - to[1]))
    }

    private fun check(what: String, tree: KdTree<Entry>, entries: List<Entry>, from: DoubleArray) {
        val iterator = tree.getNearestNeighborIterator(from, Int.MAX_VALUE, SquareEuclideanDistanceFunction())
        val found = generateSequence { if (iterator.hasNext()) iterator.next() else null }.toList()
        assertEquals("$what: the points in the tree", entries.map { it.id }.sorted(), found.map { it.id }.sorted())
        val dists = found.map { it.distSq(from) }
        assertEquals("$what: nearest first", dists.sorted(), dists)

        val (close, others) = entries.partition { it.distSq(from) < CLOSE_DIST_SQ }
        listOf(null, entries.firstOrNull()).forEach { guess ->
            val closer = ArrayList<Entry>()
            val next = tree.addCloser(from, CLOSE_DIST_SQ, closer, guess, guess?.point, SquareEuclideanDistanceFunction())
            assertEquals("$what: the closer points", close.map { it.id }, closer.map { it.id }.sorted())
            assertEquals("$what: the next nearest", others.map { it.distSq(from) }.minOrNull(), next?.distSq(from))
        }
    }

    @Test
    fun alwaysHoldsTheSamePointsAsAList() {
        for (seed in 0L until 60L) {
            val random = Random(seed)
            val bucketSize = listOf(1, 2, 4, 24)[random.nextInt(4)]
            val places = List(1 + random.nextInt(12)) { doubleArrayOf(random.nextInt(9) - 4.0, random.nextInt(9) - 4.0) }
            var tree = KdTree<Entry>(2, bucketSize)
            var entries = listOf<Entry>()

            for (step in 0 until 150) {
                val what = "seed $seed, step $step, buckets of $bucketSize"
                val oldTree = tree
                val oldEntries = entries
                if (entries.isEmpty() || random.nextInt(3) > 0) {
                    val point = if (random.nextBoolean()) places[random.nextInt(places.size)]
                        else doubleArrayOf(random.nextGaussian(), random.nextGaussian())
                    val added = Entry(step, point)
                    tree = tree.addPointAsCopy(point, added)
                    entries = entries + added
                } else {
                    val removed = entries[random.nextInt(entries.size)]
                    tree = tree.removePointAsCopy(removed.point, removed)
                    entries = entries - removed
                }
                val from = doubleArrayOf(random.nextGaussian(), random.nextGaussian())
                check(what, tree, entries, from)
                check("$what, the tree before it", oldTree, oldEntries, from)
            }
        }
    }
}
