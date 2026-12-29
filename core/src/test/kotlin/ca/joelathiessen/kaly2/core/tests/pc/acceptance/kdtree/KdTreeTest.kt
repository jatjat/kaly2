package ca.joelathiessen.kaly2.core.tests.pc.acceptance.kdtree

import ags.utils.dataStructures.trees.thirdGenKD.KdTree
import ags.utils.dataStructures.trees.thirdGenKD.SquareEuclideanDistanceFunction
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Tests a modified version of Rednaxela's k-d tree, that allows
 * logarithmic copy-on-insert, and deletion
 */
class KdTreeTest {
    val EPSILON = 0.001

    @Test
    fun testInsertCopyAllInOneBucket() {
        val tree = KdTree<Double>(2)
        val tree2 = tree.addPointAsCopy(doubleArrayOf(1.0, 1.0), 7.0)
        val tree3 = tree2.addPointAsCopy(doubleArrayOf(2.0, 2.0), 8.0)
        val tree4 = tree3.addPointAsCopy(doubleArrayOf(-3.0, -3.0), 9.0)

        val it1 = tree2.getNearestNeighborIterator(doubleArrayOf(1.0, 1.0), 100, SquareEuclideanDistanceFunction())
        assertEquals(it1.next(), 7.0, EPSILON)
        assertEquals(it1.hasNext(), false)

        val it2 = tree3.getNearestNeighborIterator(doubleArrayOf(1.0, 1.0), 100, SquareEuclideanDistanceFunction())
        assertEquals(it2.next(), 7.0, EPSILON)
        assertEquals(it2.next(), 8.0, EPSILON)
        assertEquals(it2.hasNext(), false)

        val it3 = tree4.getNearestNeighborIterator(doubleArrayOf(1.0, 1.0), 100, SquareEuclideanDistanceFunction())
        assertEquals(it3.next(), 7.0, EPSILON)
        assertEquals(it3.next(), 8.0, EPSILON)
        assertEquals(it3.next(), 9.0, EPSILON)
        assertEquals(it3.hasNext(), false)
    }

    @Test
    fun testInsertCopyInMinBuckets() {
        val tree = KdTree<Double>(2, 1)
        val tree2 = tree.addPointAsCopy(doubleArrayOf(1.0, 1.0), 7.0)
        val tree3 = tree2.addPointAsCopy(doubleArrayOf(2.0, 2.0), 8.0)
        val tree4 = tree3.addPointAsCopy(doubleArrayOf(-3.0, -3.0), 9.0)

        val it1 = tree2.getNearestNeighborIterator(doubleArrayOf(1.0, 1.0), 100, SquareEuclideanDistanceFunction())
        assertEquals(it1.next(), 7.0, EPSILON)
        assertEquals(it1.hasNext(), false)

        val it2 = tree3.getNearestNeighborIterator(doubleArrayOf(1.0, 1.0), 100, SquareEuclideanDistanceFunction())
        assertEquals(it2.next(), 7.0, EPSILON)
        assertEquals(it2.next(), 8.0, EPSILON)
        assertEquals(it2.hasNext(), false)

        val it3 = tree4.getNearestNeighborIterator(doubleArrayOf(1.0, 1.0), 100, SquareEuclideanDistanceFunction())
        assertEquals(it3.next(), 7.0, EPSILON)
        assertEquals(it3.next(), 8.0, EPSILON)
        assertEquals(it3.next(), 9.0, EPSILON)
        assertEquals(it3.hasNext(), false)
    }

    @Test
    fun testInsertCopySplitsABucketGrownByIdenticalPoints() {
        val points = List(4) { doubleArrayOf(10.0, 10.0) } + (0 until 20).map { doubleArrayOf(it * 0.1, 0.0) }

        var tree = KdTree<Int>(2, 4)
        points.forEachIndexed { index, point -> tree = tree.addPointAsCopy(point, index) }

        val it = tree.getNearestNeighborIterator(doubleArrayOf(0.0, 0.0), 100, SquareEuclideanDistanceFunction())
        val found = ArrayList<Int>()
        while (it.hasNext()) {
            found.add(it.next())
        }
        assertEquals(points.indices.toList(), found.sorted())
    }

    @Test
    fun TesttestDeleteAllInOneBucket() {
        val obj1 = Any()
        val obj2 = Any()
        val obj3 = Any()

        val tree = KdTree<Any>(2)
        val tree2 = tree.addPointAsCopy(doubleArrayOf(1.0, 1.0), obj1)
        val tree3 = tree2.addPointAsCopy(doubleArrayOf(2.0, 2.0), obj2)
        val tree4 = tree3.addPointAsCopy(doubleArrayOf(-3.0, -3.0), obj3)

        val tree5 = tree4.removePointAsCopy(doubleArrayOf(2.0, 2.0), obj2)

        // check if deleted
        val it = tree5.getNearestNeighborIterator(doubleArrayOf(1.0, 1.0), 100, SquareEuclideanDistanceFunction())
        assertEquals(it.next(), obj1)
        assertEquals(it.next(), obj3)
        assertEquals(it.hasNext(), false)

        // check if not deleted in older tree (since the Any was deleted from the new tree's copy of the bucket)
        val it2 = tree3.getNearestNeighborIterator(doubleArrayOf(1.0, 1.0), 100, SquareEuclideanDistanceFunction())
        assertEquals(it2.next(), obj1)
        assertEquals(it2.next(), obj2)
        assertEquals(it2.hasNext(), false)
    }

    @Test
    fun testDeleteFirstAddedInMinBuckets() {
        val obj1 = Any()
        val obj2 = Any()
        val obj3 = Any()

        val tree = KdTree<Any>(2, 1)
        val tree2 = tree.addPointAsCopy(doubleArrayOf(1.0, 1.0), obj1)
        val tree3 = tree2.addPointAsCopy(doubleArrayOf(2.0, 2.0), obj2)
        val tree4 = tree3.addPointAsCopy(doubleArrayOf(-3.0, -3.0), obj3)

        val tree5 = tree4.removePointAsCopy(doubleArrayOf(1.0, 1.0), obj1)

        // make sure deleted
        val it = tree5.getNearestNeighborIterator(doubleArrayOf(1.0, 1.0), 100, SquareEuclideanDistanceFunction())
        assertEquals(it.next(), obj2)
        assertEquals(it.next(), obj3)
        assertEquals(it.hasNext(), false)

        // make sure not deleted in older trees
        val it2 = tree4.getNearestNeighborIterator(doubleArrayOf(1.0, 1.0), 100, SquareEuclideanDistanceFunction())
        assertEquals(it2.next(), obj1)
        assertEquals(it2.next(), obj2)
        assertEquals(it2.next(), obj3)
        assertEquals(it2.hasNext(), false)

        val it3 = tree3.getNearestNeighborIterator(doubleArrayOf(1.0, 1.0), 100, SquareEuclideanDistanceFunction())
        assertEquals(it3.next(), obj1)
        assertEquals(it3.next(), obj2)
        assertEquals(it3.hasNext(), false)

        val it4 = tree2.getNearestNeighborIterator(doubleArrayOf(1.0, 1.0), 100, SquareEuclideanDistanceFunction())
        assertEquals(it4.next(), obj1)
        assertEquals(it4.hasNext(), false)
    }

    @Test
    fun testDeleteMidAddedInMinBuckets() {
        val obj1 = Any()
        val obj2 = Any()
        val obj3 = Any()

        val tree = KdTree<Any>(2, 1)
        val tree2 = tree.addPointAsCopy(doubleArrayOf(1.0, 1.0), obj1)
        val tree3 = tree2.addPointAsCopy(doubleArrayOf(2.0, 2.0), obj2)
        val tree4 = tree3.addPointAsCopy(doubleArrayOf(-3.0, -3.0), obj3)

        val tree5 = tree4.removePointAsCopy(doubleArrayOf(2.0, 2.0), obj2)

        // make sure deleted
        val it = tree5.getNearestNeighborIterator(doubleArrayOf(1.0, 1.0), 100, SquareEuclideanDistanceFunction())
        assertEquals(it.next(), obj1)
        assertEquals(it.next(), obj3)
        assertEquals(it.hasNext(), false)

        // make sure not deleted in older trees
        val it2 = tree4.getNearestNeighborIterator(doubleArrayOf(1.0, 1.0), 100, SquareEuclideanDistanceFunction())
        assertEquals(it2.next(), obj1)
        assertEquals(it2.next(), obj2)
        assertEquals(it2.next(), obj3)
        assertEquals(it2.hasNext(), false)

        val it3 = tree3.getNearestNeighborIterator(doubleArrayOf(1.0, 1.0), 100, SquareEuclideanDistanceFunction())
        assertEquals(it3.next(), obj1)
        assertEquals(it3.next(), obj2)
        assertEquals(it3.hasNext(), false)

        val it4 = tree2.getNearestNeighborIterator(doubleArrayOf(1.0, 1.0), 100, SquareEuclideanDistanceFunction())
        assertEquals(it4.next(), obj1)
        assertEquals(it4.hasNext(), false)
    }

    @Test
    fun testDeleteLastAddedInMinBuckets() {
        val obj1 = Any()
        val obj2 = Any()
        val obj3 = Any()

        val tree = KdTree<Any>(2, 1)
        val tree2 = tree.addPointAsCopy(doubleArrayOf(1.0, 1.0), obj1)
        val tree3 = tree2.addPointAsCopy(doubleArrayOf(2.0, 2.0), obj2)
        val tree4 = tree3.addPointAsCopy(doubleArrayOf(-3.0, -3.0), obj3)

        val tree5 = tree4.removePointAsCopy(doubleArrayOf(-3.0, -3.0), obj3)

        // make sure deleted
        val it = tree5.getNearestNeighborIterator(doubleArrayOf(1.0, 1.0), 100, SquareEuclideanDistanceFunction())
        assertEquals(it.next(), obj1)
        assertEquals(it.next(), obj2)
        assertEquals(it.hasNext(), false)

        // make sure not deleted in older trees
        val it2 = tree4.getNearestNeighborIterator(doubleArrayOf(1.0, 1.0), 100, SquareEuclideanDistanceFunction())
        assertEquals(it2.next(), obj1)
        assertEquals(it2.next(), obj2)
        assertEquals(it2.next(), obj3)
        assertEquals(it2.hasNext(), false)

        val it3 = tree3.getNearestNeighborIterator(doubleArrayOf(1.0, 1.0), 100, SquareEuclideanDistanceFunction())
        assertEquals(it3.next(), obj1)
        assertEquals(it3.next(), obj2)
        assertEquals(it3.hasNext(), false)

        val it4 = tree2.getNearestNeighborIterator(doubleArrayOf(1.0, 1.0), 100, SquareEuclideanDistanceFunction())
        assertEquals(it4.next(), obj1)
        assertEquals(it4.hasNext(), false)
    }
}