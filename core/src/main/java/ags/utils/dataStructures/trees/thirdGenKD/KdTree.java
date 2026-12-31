package ags.utils.dataStructures.trees.thirdGenKD;

import ags.utils.dataStructures.BinaryHeap;
import ags.utils.dataStructures.MaxHeap;
import ags.utils.dataStructures.MinHeap;

import java.util.Collection;

/**
 *
 */
public class KdTree<T> extends KdNode<T> {
    public KdTree(int dimensions) {
        this(dimensions, 1);
    }

    public KdTree(int dimensions, int bucketCapacity) {
        super(dimensions, bucketCapacity);
    }

    /* -------- Joel's constructor -------- */
    private KdTree(KdTree<T> tree) {
        super(tree);
    }

    /* -------- Joel's copy on insert -------- */
    public KdTree<T> addPointAsCopy(double[] point, T value) {
        KdTree<T> newTree = new KdTree<T>(this);
        addPointAsCopy(newTree, point, value);
        return newTree;
    }

    /* -------- Joel's copy on delete -------- */
    public KdTree<T> removePointAsCopy(double[] point, T value) {
        KdTree<T> newTree = new KdTree<T>(this);
        removePointAsCopy(newTree, point, value);
        return newTree;
    }

    public NearestNeighborIterator<T> getNearestNeighborIterator(double[] searchPoint, int maxPointsReturned, DistanceFunction distanceFunction) {
        return new NearestNeighborIterator<T>(this, searchPoint, maxPointsReturned, distanceFunction);
    }

    /* -------- Joel's search without sorting -------- */
    /**
     * Adds the values closer than a distance to a collection
     * @param guess a value in the tree that's probably near, or null
     * @return the nearest of the other values, or null if there are none
     */
    public T addCloser(double[] searchPoint, double maxDistance, Collection<? super T> closer, T guess, double[] guessPoint,
                       DistanceFunction distanceFunction) {
        Nearest<T> nextNearest = new Nearest<T>();
        if (guess != null) {
            double guessDistance = distanceFunction.distance(guessPoint, searchPoint);
            if (guessDistance >= maxDistance) {
                nextNearest.value = guess;
                nextNearest.distance = guessDistance;
            }
        }
        addCloser(searchPoint, maxDistance, closer, nextNearest, distanceFunction);
        return nextNearest.value;
    }

    public MaxHeap<T> findNearestNeighbors(double[] searchPoint, int maxPointsReturned, DistanceFunction distanceFunction) {
        BinaryHeap.Min<KdNode<T>> pendingPaths = new BinaryHeap.Min<KdNode<T>>();
        BinaryHeap.Max<T> evaluatedPoints = new BinaryHeap.Max<T>();
        int pointsRemaining = Math.min(maxPointsReturned, size());
        pendingPaths.offer(0, this);

        while (pendingPaths.size() > 0 && (evaluatedPoints.size() < pointsRemaining || (pendingPaths.getMinKey() < evaluatedPoints.getMaxKey()))) {
            nearestNeighborSearchStep(pendingPaths, evaluatedPoints, pointsRemaining, distanceFunction, searchPoint);
        }

        return evaluatedPoints;
    }

    @SuppressWarnings("unchecked")
    protected static <T> void nearestNeighborSearchStep (
            MinHeap<KdNode<T>> pendingPaths, MaxHeap<T> evaluatedPoints, int desiredPoints,
            DistanceFunction distanceFunction, double[] searchPoint) {
        // If there are pending paths possibly closer than the nearest evaluated point, check it out
        KdNode<T> cursor = pendingPaths.getMin();
        pendingPaths.removeMin();

        // Descend the tree, recording paths not taken
        while (!cursor.isLeaf()) {
            KdNode<T> pathNotTaken;
            if (searchPoint[cursor.splitDimension] > cursor.splitValue) {
                pathNotTaken = cursor.left;
                cursor = cursor.right;
            } else {
                pathNotTaken = cursor.right;
                cursor = cursor.left;
            }
            if(pathNotTaken.size > 0) { // Joel's empty bucket noticer
                double otherDistance = distanceFunction.distanceToRect(searchPoint, pathNotTaken.minBound, pathNotTaken.maxBound);
                // Only add a path if we either need more points or it's closer than furthest point on list so far
                if (evaluatedPoints.size() < desiredPoints || otherDistance <= evaluatedPoints.getMaxKey()) {
                    pendingPaths.offer(otherDistance, pathNotTaken);
                }
            }
        }
        if (cursor.size > 0) { // Joel's empty bucket noticer
            if (cursor.singlePoint) {
                double nodeDistance = distanceFunction.distance(cursor.points[0], searchPoint);
                // Only add a point if either need more points or it's closer than furthest on list so far
                if (evaluatedPoints.size() < desiredPoints || nodeDistance <= evaluatedPoints.getMaxKey()) {
                    for (int i = 0; i < cursor.size(); i++) {
                        T value = (T) cursor.data[i];

                        // If we don't need any more, replace max
                        if (evaluatedPoints.size() == desiredPoints) {
                            evaluatedPoints.replaceMax(nodeDistance, value);
                        } else {
                            evaluatedPoints.offer(nodeDistance, value);
                        }
                    }
                }
            } else {
                // Add the points at the cursor
                for (int i = 0; i < cursor.size(); i++) {
                    double[] point = cursor.points[i];
                    T value = (T) cursor.data[i];
                    double distance = distanceFunction.distance(point, searchPoint);
                    // Only add a point if either need more points or it's closer than furthest on list so far
                    if (evaluatedPoints.size() < desiredPoints) {
                        evaluatedPoints.offer(distance, value);
                    } else if (distance < evaluatedPoints.getMaxKey()) {
                        evaluatedPoints.replaceMax(distance, value);
                    }
                }
            }
        }
    }
}
