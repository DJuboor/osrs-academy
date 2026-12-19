package core.game.world.map.path

import core.game.world.GameWorld
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.Point
import core.game.world.map.Region
import core.tools.*
import core.api.*
import core.api.utils.Vector
import core.ServerConstants


import java.io.*
import javax.imageio.ImageIO
import java.awt.image.BufferedImage

class SmartPathfinder
/**
 * Constructs a new `SmartPathfinder` `Object`.
 * academy: [reach], how far a destination may be before it is cut short (0: server.max_pathfind_dist), and
 * [breadthFirst], the game client's breadth-first search whatever smartpathfinder_bfs says (Pathfinder.WALK's).
 */
@JvmOverloads internal constructor(private val reach: Int = 0, private val breadthFirst: Boolean = false) : Pathfinder() {
    /**
     * The x-queue.
     */
    private var queueX: IntArray = IntArray(4096)

    /**
     * The y-queue.
     */
    private var queueY: IntArray = IntArray(4096)

    /**
     * The "via" array.
     */
    private var via: Array<IntArray> =  Array(104) { IntArray(104) }

    /**
     * The cost array.
     */
    private var cost: Array<IntArray> =  Array(104) { IntArray(104) }

    /**
     * The current writing position.
     */
    private var writePathPosition = 0

    /**
     * The current x-coordinate.
     */
    private var curX = 0

    /**
     * The current y-coordinate.
     */
    private var curY = 0

    /**
     * The destination x-coordinate.
     */
    private var dstX = 0

    /**
     * The destination y-coordinate.
     */
    private var dstY = 0

    /**
     * If a path was found.
     */
    private var foundPath = false

    /** academy: the A* search's open set, a binary heap of packed points (cost, scene x, scene y) beside their priorities. */
    private val heapPoint = IntArray(104 * 104 + 1)
    private val heapPriority = IntArray(104 * 104 + 1)
    private var heapSize = 0

    /** academy: the search's clip flags, each tile's read once (see [FlagMemo]). */
    private val flags = FlagMemo()

    /**
     * Resets the pathfinder.
     * academy: keeps its arrays (find refills via and cost, and the queues are written before they are read): new ones for
     * every search were most of a bot-heavy world's garbage.
     */
    fun reset() {
        writePathPosition = 0
    }

    /**
     * Checks a tile.
     * @param x The x-coordinate.
     * @param y The y-coordinate.
     * @param dir The direction.
     * @param currentCost The current cost.
     */
    fun check(x: Int, y: Int, dir: Int, currentCost: Int, diagonalPenalty: Int = 0) {
        if(cost[x][y] > currentCost + diagonalPenalty) {
            queueX[writePathPosition] = x
            queueY[writePathPosition] = y
            via[x][y] = dir
            cost[x][y] = currentCost + diagonalPenalty
            writePathPosition = writePathPosition + 1 and 0xfff
        }
    }

    override fun find(start: Location?, moverSize: Int, dest: Location?, sizeX: Int, sizeY: Int, rotation: Int, type: Int, walkingFlag: Int, near: Boolean, clipMaskSupplier: ClipMaskSupplier?): Path {
        reset()
        assert(start != null && dest != null)
        var vec = Vector.betweenLocs(start!!, dest!!)
        var mag = kotlin.math.floor(vec.magnitude())
        var end = dest!!
        val max = if (reach > 0) reach else ServerConstants.MAX_PATHFIND_DISTANCE
        if (mag > max) {
            try {
                if (mag < 50.0) { //truncate the path if it's realistically long
                    vec = vec.normalized() * (max - 1)
                    end = start!!.transform(vec)
                } else throw Exception("Pathfinding distance exceeds server max! -> " + mag.toString() + " {" + start + "->" + end + "}")
            } catch (e: Exception) {
                val sw = StringWriter()
                val pw = PrintWriter(sw)
                e.printStackTrace(pw)
                log(this::class.java, Log.FINE, sw.toString())
                val p = Path()
                p.isMoveNear = true
                return p
            }
        }
        val path = Path()
        foundPath = false
        for (x in 0..103) {
            java.util.Arrays.fill(via[x], 0)
            java.util.Arrays.fill(cost[x], 99999999)
        }
        val z = start!!.z
        val location = Location.create(start.regionX - 6 shl 3, start.regionY - 6 shl 3, z)
        val clipMaskSupplier = clipMaskSupplier?.let { flags.begin(it, location) }
        curX = start.sceneX
        curY = start.sceneY
        dstX = end!!.getSceneX(start)
        dstY = end.getSceneY(start)
        var attempts: Int
        var readPosition: Int
        check(curX, curY, 99, 0)
        try {
            if (moverSize < 2) {
                if(breadthFirst || (GameWorld.settings?.smartpathfinder_bfs ?: false)) {
                    checkSingleTraversal(end, sizeX, sizeY, type, rotation, walkingFlag, location, clipMaskSupplier!!)
                } else {
                    checkSingleTraversalAstar(end, sizeX, sizeY, type, rotation, walkingFlag, location, clipMaskSupplier!!)
                }
            } else if (moverSize == 2) {
                checkDoubleTraversal(end, sizeX, sizeY, type, rotation, walkingFlag, location, clipMaskSupplier!!)
            } else {
                checkVariableTraversal(end, moverSize, sizeX, sizeY, type, rotation, walkingFlag, location, clipMaskSupplier!!)
            }
        } catch (e: Exception) {}
        var debugImg = if(false) { BufferedImage(4*104+2, 104, BufferedImage.TYPE_INT_RGB) } else { null }
        if(debugImg != null) {
            for(y in 0 until 104) {
                for(x in 0 until 104) {
                    debugImg.setRGB(x, 103-y, via[x][y] * (((1 shl 24)-1)/12))
                    val c = Math.min(4*Math.min(cost[x][y], 64), 255)
                    debugImg.setRGB(105+x, 103-y, (c shl 16) or (c shl 8) or c)
                    debugImg.setRGB(2*105+x, 103-y, clipMaskSupplier!!.getClippingFlag(location.z, location.x + x, location.y + y))
                }
            }
        }

        if (!foundPath) {
            if (near) {
                var fullCost = 1000
                var thisCost = 100
                val depth = 10
                for (x in dstX - depth..dstX + depth) {
                    for (y in dstY - depth..dstY + depth) {
                        if (x >= 0 && y >= 0 && x < 104 && y < 104 && cost[x][y] < 100) {
                            var diffX = 0
                            if (x < dstX) {
                                diffX = dstX - x
                            } else if (x > dstX + sizeX - 1) {
                                diffX = x - (dstX + sizeX - 1)
                            }
                            var diffY = 0
                            if (y < dstY) {
                                diffY = dstY - y
                            } else if (y > dstY + sizeY - 1) {
                                diffY = y - (dstY + sizeY - 1)
                            }
                            val totalCost = diffX * diffX + diffY * diffY
                            if (totalCost < fullCost || totalCost == fullCost && cost[x][y] < thisCost) {
                                fullCost = totalCost
                                thisCost = cost[x][y]
                                curX = x
                                curY = y
                            }
                        }
                    }
                }
                if (fullCost == 1000) {
                    return path
                }
                path.isMoveNear = true
            }
        }
        readPosition = 0
        queueX[readPosition] = curX
        queueY[readPosition++] = curY
        var previousDirection: Int
        attempts = 0
        var directionFlag = via[curX][curY].also { previousDirection = it }
        while (curX != start.sceneX || curY != start.sceneY) {
            if (++attempts > queueX.size) {
                return path
            }
            previousDirection = directionFlag
            queueX[readPosition] = curX
            queueY[readPosition++] = curY
            if (directionFlag and WEST_FLAG != 0) {
                curX++
            } else if (directionFlag and EAST_FLAG != 0) {
                curX--
            }
            if (directionFlag and SOUTH_FLAG != 0) {
                curY++
            } else if (directionFlag and NORTH_FLAG != 0) {
                curY--
            }
            if(debugImg != null) {
                debugImg.setRGB(3*105+curX, 103-curY, 0x0000ff)
            }
            directionFlag = via[curX][curY]
        }
        if(debugImg != null) {
            debugImg.setRGB(3*105+start.sceneX, 103-start.sceneY, 0xff0000)
            debugImg.setRGB(3*105+dstX, 103-dstY, 0x00ff00)
            if(GameWorld.settings?.smartpathfinder_bfs ?: false) {
                ImageIO.write(debugImg, "png", File(String.format("bfs_%04d_%04d_%04d_%04d.png", start.x, start.y, end.x, end.y)))
            } else {
                ImageIO.write(debugImg, "png", File(String.format("astar_%04d_%04d_%04d_%04d.png", start.x, start.y, end.x, end.y)))
            }
        }
        val size = readPosition--
        var absX = location.x + queueX[readPosition]
        var absY = location.y + queueY[readPosition]
        path.points.add(Point(absX, absY))
        for (i in 1 until size) {
            readPosition--
            absX = location.x + queueX[readPosition]
            absY = location.y + queueY[readPosition]
            path.points.add(Point(absX, absY))
        }
        path.setSuccesful(true)
        if (end != dest)
            path.isMoveNear = true
        return path
    }

    private fun checkSingleTraversalAstar(end: Location, sizeX: Int, sizeY: Int, type: Int, rotation: Int, walkingFlag: Int, location: Location, clipMaskSupplier: ClipMaskSupplier) {
        val z = location.z
        // academy: a heap of ints in place of a PriorityQueue of boxed UInts ordered by a comparator, with
        // java.util.PriorityQueue's own sift order, so points of equal priority leave in the same order as before
        heapSize = 0
        val endX = end.sceneX
        val endY = end.sceneY
        push((curX shl 8) or curY, endX, endY)
        while(!foundPath && heapSize > 0) {
            val point = pop()
            val curCost = (point and 0xff0000) shr 16
            curX = (point and 0x0000ff00) shr 8
            curY = point and 0x000000ff
            val absX = location.x + curX
            val absY = location.y + curY
            if (curX == dstX && curY == dstY) {
                foundPath = true
                break
            }
            if (type != 0) {
                if ((type < 5 || type == 10) && canDoorInteract(absX, absY, 1, end.x, end.y, type - 1, rotation, z, clipMaskSupplier)) {
                    foundPath = true
                    break
                }
                if (type < 10 && canDecorationInteract(absX, absY, 1, end.x, end.y, type - 1, rotation, z, clipMaskSupplier)) {
                    foundPath = true
                    break
                }
            }
            if (sizeX != 0 && sizeY != 0 && canInteract(absX, absY, 1, end.x, end.y, sizeX, sizeY, walkingFlag, z, clipMaskSupplier)) {
                foundPath = true
                break
            }
            val newCost = curCost + 1
            for(dir in ORTHOGONALS_FIRST) {
                val newSceneX: Int = curX + dir.stepX
                val newSceneY: Int = curY + dir.stepY
                if(0 <= newSceneX && newSceneX < 104 && 0 <= newSceneY && newSceneY < 104 && via[newSceneX][newSceneY] == 0) {
                    if(dir.canMoveFrom(z, absX, absY, clipMaskSupplier)) {
                        val diagonalPenalty = Math.abs(dir.stepX) + Math.abs(dir.stepY) - 1
                        val flag = flagForDirection(dir)
                        check(newSceneX, newSceneY, flag, newCost, diagonalPenalty)
                        if(via[newSceneX][newSceneY] == flag) {
                            push(((newCost + diagonalPenalty) shl 16) or (newSceneX shl 8) or newSceneY, endX, endY)
                        }
                    }
                }
            }
        }
    }

    /** Adds [point] to the open set: java.util.PriorityQueue.offer's sift up, by its cost so far plus its Chebyshev distance to the end. */
    private fun push(point: Int, endX: Int, endY: Int) {
        val priority = ((point and 0xff0000) shr 16) + Math.max(Math.abs(endX - ((point and 0xff00) shr 8)), Math.abs(endY - (point and 0xff)))
        var k = heapSize++
        while (k > 0) {
            val parent = (k - 1) ushr 1
            if (priority >= heapPriority[parent]) break
            heapPoint[k] = heapPoint[parent]; heapPriority[k] = heapPriority[parent]
            k = parent
        }
        heapPoint[k] = point; heapPriority[k] = priority
    }

    /** Takes the open set's first point: java.util.PriorityQueue.poll's sift down. */
    private fun pop(): Int {
        val result = heapPoint[0]
        val n = --heapSize
        if (n > 0) {
            val point = heapPoint[n]; val priority = heapPriority[n]
            var k = 0
            val half = n ushr 1
            while (k < half) {
                var child = (k shl 1) + 1
                val right = child + 1
                if (right < n && heapPriority[child] > heapPriority[right]) child = right
                if (priority <= heapPriority[child]) break
                heapPoint[k] = heapPoint[child]; heapPriority[k] = heapPriority[child]
                k = child
            }
            heapPoint[k] = point; heapPriority[k] = priority
        }
        return result
    }

    /**
     * Checks possible traversal for a size 1 entity.
     * @param end The destination location.
     * @param sizeX The x-size of the destination.
     * @param sizeY The y-size of the destination.
     * @param type The object type.
     * @param rotation The object rotation.
     * @param walkingFlag The walking flag.
     * @param location The viewport location.
     */
    private fun checkSingleTraversal(end: Location, sizeX: Int, sizeY: Int, type: Int, rotation: Int, walkingFlag: Int, location: Location, clipMaskSupplier: ClipMaskSupplier) {
        var readPosition = 0
        val z = location.z
        while (writePathPosition != readPosition) {
            curX = queueX[readPosition]
            curY = queueY[readPosition]
            readPosition = readPosition + 1 and 0xfff
            if (curX == dstX && curY == dstY) {
                foundPath = true
                break
            }
            try {
                val absX = location.x + curX
                val absY = location.y + curY
                if (type != 0) {
                    if ((type < 5 || type == 10) && canDoorInteract(absX, absY, 1, end.x, end.y, type - 1, rotation, z, clipMaskSupplier)) {
                        foundPath = true
                        break
                    }
                    if (type < 10 && canDecorationInteract(absX, absY, 1, end.x, end.y, type - 1, rotation, z, clipMaskSupplier)) {
                        foundPath = true
                        break
                    }
                }
                if (sizeX != 0 && sizeY != 0 && canInteract(absX, absY, 1, end.x, end.y, sizeX, sizeY, walkingFlag, z, clipMaskSupplier)) {
                    foundPath = true
                    break
                }
                val thisCost = cost[curX][curY] + 1
                if (curY > 0 && via[curX][curY - 1] == 0 && clipMaskSupplier.getClippingFlag(z, absX, absY - 1) and 0x12c0102 == 0) {
                    check(curX, curY - 1, SOUTH_FLAG, thisCost)
                }
                if (curX > 0 && via[curX - 1][curY] == 0 && clipMaskSupplier.getClippingFlag(z, absX - 1, absY) and 0x12c0108 == 0) {
                    check(curX - 1, curY, WEST_FLAG, thisCost)
                }
                if (curY < 103 && via[curX][curY + 1] == 0 && clipMaskSupplier.getClippingFlag(z, absX, absY + 1) and 0x12c0120 == 0) {
                    check(curX, curY + 1, NORTH_FLAG, thisCost)
                }
                if (curX < 103 && via[curX + 1][curY] == 0 && clipMaskSupplier.getClippingFlag(z, absX + 1, absY) and 0x12c0180 == 0) {
                    check(curX + 1, curY, EAST_FLAG, thisCost)
                }
                if (curX > 0 && curY > 0 && via[curX - 1][curY - 1] == 0 && clipMaskSupplier.getClippingFlag(z, absX - 1, absY - 1) and 0x12c010e == 0 && clipMaskSupplier.getClippingFlag(z, absX - 1, absY) and 0x12c0108 == 0 && clipMaskSupplier.getClippingFlag(z, absX, absY - 1) and 0x12c0102 == 0) {
                    check(curX - 1, curY - 1, SOUTH_WEST_FLAG, thisCost)
                }
                if (curX > 0 && curY < 103 && via[curX - 1][curY + 1] == 0 && clipMaskSupplier.getClippingFlag(z, absX - 1, absY + 1) and 0x12c0138 == 0 && clipMaskSupplier.getClippingFlag(z, absX - 1, absY) and 0x12c0108 == 0 && clipMaskSupplier.getClippingFlag(z, absX, absY + 1) and 0x12c0120 == 0) {
                    check(curX - 1, curY + 1, NORTH_WEST_FLAG, thisCost)
                }
                if (curX < 103 && curY > 0 && via[curX + 1][curY - 1] == 0 && clipMaskSupplier.getClippingFlag(z, absX + 1, absY - 1) and 0x12c0183 == 0 && clipMaskSupplier.getClippingFlag(z, absX + 1, absY) and 0x12c0180 == 0 && clipMaskSupplier.getClippingFlag(z, absX, absY - 1) and 0x12c0102 == 0) {
                    check(curX + 1, curY - 1, SOUTH_EAST_FLAG, thisCost)
                }
                if (curX < 103 && curY < 103 && via[curX + 1][curY + 1] == 0 && clipMaskSupplier.getClippingFlag(z, absX + 1, absY + 1) and 0x12c01e0 == 0 && clipMaskSupplier.getClippingFlag(z, absX + 1, absY) and 0x12c0180 == 0 && clipMaskSupplier.getClippingFlag(z, absX, absY + 1) and 0x12c0120 == 0) {
                    check(curX + 1, curY + 1, NORTH_EAST_FLAG, thisCost)
                }
            } catch (e: Exception) {
               // e.printStackTrace()println("curX " + curX + " curY" + curY + " via " + via[curX + 1] + via[curY + 1])
            }
        }
    }

    /**
     * Checks possible traversal for a size 2 entity.
     * @param end The destination location.
     * @param sizeX The x-size of the destination.
     * @param sizeY The y-size of the destination.
     * @param type The object type.
     * @param rotation The object rotation.
     * @param walkingFlag The walking flag.
     * @param location The viewport location.
     */
    private fun checkDoubleTraversal(end: Location, sizeX: Int, sizeY: Int, type: Int, rotation: Int, walkingFlag: Int, location: Location, clipMaskSupplier: ClipMaskSupplier) {
        var readPosition = 0
        val z = location.z
        while (writePathPosition != readPosition) {
            curX = queueX[readPosition]
            curY = queueY[readPosition]
            readPosition = readPosition + 1 and 0xfff
            if (curX == dstX && curY == dstY) {
                foundPath = true
                break
            }
            val absX = location.x + curX
            val absY = location.y + curY
            if (type != 0) {
                if ((type < 5 || type == 10) && canDoorInteract(absX, absY, 2, end.x, end.y, type - 1, rotation, z, clipMaskSupplier)) {
                    foundPath = true
                    break
                }
                if (type < 10 && canDecorationInteract(absX, absY, 2, end.x, end.y, type - 1, rotation, z, clipMaskSupplier)) {
                    foundPath = true
                    break
                }
            }
            if (sizeX != 0 && sizeY != 0 && canInteract(absX, absY, 2, end.x, end.y, sizeX, sizeY, walkingFlag, z, clipMaskSupplier)) {
                foundPath = true
                break
            }
            val thisCost = cost[curX][curY] + 1
            if (curY > 0 && via[curX][curY - 1] == 0 && clipMaskSupplier.getClippingFlag(z, absX, absY - 1) and 0x12c010e == 0 && clipMaskSupplier.getClippingFlag(z, absX + 1, absY - 1) and 0x12c0183 == 0) {
                check(curX, curY - 1, SOUTH_FLAG, thisCost)
            }
            if (curX > 0 && via[curX - 1][curY] == 0 && clipMaskSupplier.getClippingFlag(z, absX - 1, absY) and 0x12c010e == 0 && clipMaskSupplier.getClippingFlag(z, absX - 1, absY + 1) and 0x12c0138 == 0) {
                check(curX - 1, curY, WEST_FLAG, thisCost)
            }
            if (curY < 102 && via[curX][curY + 1] == 0 && clipMaskSupplier.getClippingFlag(z, absX, absY + 2) and 0x12c0138 == 0 && clipMaskSupplier.getClippingFlag(z, absX + 1, absY + 2) and 0x12c01e0 == 0) {
                check(curX, curY + 1, NORTH_FLAG, thisCost)
            }
            if (curX < 102 && via[curX + 1][curY] == 0 && clipMaskSupplier.getClippingFlag(z, absX + 2, absY) and 0x12c0183 == 0 && clipMaskSupplier.getClippingFlag(z, absX + 2, absY + 1) and 0x12c01e0 == 0) {
                check(curX + 1, curY, EAST_FLAG, thisCost)
            }
            if (curX > 0 && curY > 0 && via[curX - 1][curY - 1] == 0 && clipMaskSupplier.getClippingFlag(z, absX - 1, absY - 1) and 0x12c010e == 0 && clipMaskSupplier.getClippingFlag(z, absX - 1, absY) and 0x12c0138 == 0 && clipMaskSupplier.getClippingFlag(z, absX, absY - 1) and 0x12c0183 == 0) {
                check(curX - 1, curY - 1, SOUTH_WEST_FLAG, thisCost)
            }
            if (curX > 0 && curY < 102 && via[curX - 1][curY + 1] == 0 && clipMaskSupplier.getClippingFlag(z, absX - 1, absY + 1) and 0x12c010e == 0 && clipMaskSupplier.getClippingFlag(z, absX - 1, absY + 2) and 0x12c0138 == 0 && clipMaskSupplier.getClippingFlag(z, absX, absY + 2) and 0x12c01e0 == 0) {
                check(curX - 1, curY + 1, NORTH_WEST_FLAG, thisCost)
            }
            if (curX < 102 && curY > 0 && via[curX + 1][curY - 1] == 0 && clipMaskSupplier.getClippingFlag(z, absX + 1, absY - 1) and 0x12c010e == 0 && clipMaskSupplier.getClippingFlag(z, absX + 2, absY) and 0x12c01e0 == 0 && clipMaskSupplier.getClippingFlag(z, absX + 2, absY - 1) and 0x12c0183 == 0) {
                check(curX + 1, curY - 1, SOUTH_EAST_FLAG, thisCost)
            }
            if (curX < 102 && curY < 102 && via[curX + 1][curY + 1] == 0 && clipMaskSupplier.getClippingFlag(z, absX + 1, absY + 2) and 0x12c0138 == 0 && clipMaskSupplier.getClippingFlag(z, absX + 2, absY + 2) and 0x12c01e0 == 0 && clipMaskSupplier.getClippingFlag(z, absX + 2, absY + 1) and 0x12c0183 == 0) {
                check(curX + 1, curY + 1, NORTH_EAST_FLAG, thisCost)
            }
        }
    }

    /**
     * Checks possible traversal for any sized entity.
     * @param end The destination location.
     * @param size The mover size.
     * @param sizeX The x-size of the destination.
     * @param sizeY The y-size of the destination.
     * @param type The object type.
     * @param rotation The object rotation.
     * @param walkingFlag The walking flag.
     * @param location The viewport location.
     */
    private fun checkVariableTraversal(end: Location, size: Int, sizeX: Int, sizeY: Int, type: Int, rotation: Int, walkingFlag: Int, location: Location, clipMaskSupplier: ClipMaskSupplier) {
        var readPosition = 0
        val z = location.z
        main@ while (writePathPosition != readPosition) {
            curX = queueX[readPosition]
            curY = queueY[readPosition]
            readPosition = readPosition + 1 and 0xfff
            if (curX == dstX && curY == dstY) {
                foundPath = true
                break
            }
            val absX = location.x + curX
            val absY = location.y + curY
            if (type != 0) {
                if ((type < 5 || type == 10) && canDoorInteract(absX, absY, size, end.x, end.y, type - 1, rotation, z, clipMaskSupplier)) {
                    foundPath = true
                    break
                }
                if (type < 10 && canDecorationInteract(absX, absY, size, end.x, end.y, type - 1, rotation, z, clipMaskSupplier)) {
                    foundPath = true
                    break
                }
            }
            if (sizeX != 0 && sizeY != 0 && canInteract(absX, absY, size, end.x, end.y, sizeX, sizeY, walkingFlag, z, clipMaskSupplier)) {
                foundPath = true
                break
            }
            val thisCost = cost[curX][curY] + 1
            south@ do {
                if (curY > 0 && via[curX][curY - 1] == 0 && clipMaskSupplier.getClippingFlag(z, absX, absY - 1) and 0x12c010e == 0 && clipMaskSupplier.getClippingFlag(z, absX + (size - 1), absY - 1) and 0x12c0183 == 0) {
                    for (i in 1 until size - 1) {
                        if (clipMaskSupplier.getClippingFlag(z, absX + i, absY - 1) and 0x12c018f != 0) {
                            break@south
                        }
                    }
                    check(curX, curY - 1, SOUTH_FLAG, thisCost)
                }
            } while (false)
            west@ do {
                if (curX > 0 && via[curX - 1][curY] == 0 && clipMaskSupplier.getClippingFlag(z, absX - 1, absY) and 0x12c010e == 0 && clipMaskSupplier.getClippingFlag(z, absX - 1, absY + (size - 1)) and 0x12c0138 == 0) {
                    for (i in 1 until size - 1) {
                        if (clipMaskSupplier.getClippingFlag(z, absX - 1, absY + i) and 0x12c013e != 0) {
                            break@west
                        }
                    }
                    check(curX - 1, curY, WEST_FLAG, thisCost)
                }
            } while (false)
            north@ do {
                if (curY < 102 && via[curX][curY + 1] == 0 && clipMaskSupplier.getClippingFlag(z, absX, absY + size) and 0x12c0138 == 0 && clipMaskSupplier.getClippingFlag(z, absX + (size - 1), absY + size) and 0x12c01e0 == 0) {
                    for (i in 1 until size - 1) {
                        if (clipMaskSupplier.getClippingFlag(z, absX + i, absY + size) and 0x12c01f8 != 0) {
                            break@north
                        }
                    }
                    check(curX, curY + 1, NORTH_FLAG, thisCost)
                }
            } while (false)
            east@ do {
                if (curX < 102 && via[curX + 1][curY] == 0 && clipMaskSupplier.getClippingFlag(z, absX + size, absY) and 0x12c0183 == 0 && clipMaskSupplier.getClippingFlag(z, absX + size, absY + (size - 1)) and 0x12c01e0 == 0) {
                    for (i in 1 until size - 1) {
                        if (clipMaskSupplier.getClippingFlag(z, absX + size, absY + i) and 0x12c01e3 != 0) {
                            break@east
                        }
                    }
                    check(curX + 1, curY, EAST_FLAG, thisCost)
                }
            } while (false)
            southWest@ do {
                if (curX > 0 && curY > 0 && via[curX - 1][curY - 1] == 0 && clipMaskSupplier.getClippingFlag(z, absX - 1, absY + (size - 2)) and 0x12c0138 == 0 && clipMaskSupplier.getClippingFlag(z, absX - 1, absY - 1) and 0x12c010e == 0 && clipMaskSupplier.getClippingFlag(z, absX + (size - 2), absY - 1) and 0x12c0183 == 0) {
                    for (i in 1 until size - 1) {
                        if (clipMaskSupplier.getClippingFlag(z, absX - 1, absY + (i - 1)) and 0x12c013e != 0 || clipMaskSupplier.getClippingFlag(z, absX + (i - 1), absY - 1) and 0x12c018f != 0) {
                            break@southWest
                        }
                    }
                    check(curX - 1, curY - 1, SOUTH_WEST_FLAG, thisCost)
                }
            } while (false)
            northWest@ do {
                if (curX > 0 && curY < 102 && via[curX - 1][curY + 1] == 0 && clipMaskSupplier.getClippingFlag(z, absX - 1, absY + 1) and 0x12c010e == 0 && clipMaskSupplier.getClippingFlag(z, absX - 1, absY + size) and 0x12c0138 == 0 && clipMaskSupplier.getClippingFlag(z, absX, absY + size) and 0x12c01e0 == 0) {
                    for (i in 1 until size - 1) {
                        if (clipMaskSupplier.getClippingFlag(z, absX - 1, absY + (i + 1)) and 0x12c013e != 0 || clipMaskSupplier.getClippingFlag(z, absX + (i - 1), absY + size) and 0x12c01f8 != 0) {
                            break@northWest
                        }
                    }
                    check(curX - 1, curY + 1, NORTH_WEST_FLAG, thisCost)
                }
            } while (false)
            southEast@ do {
                if (curX < 102 && curY > 0 && via[curX + 1][curY - 1] == 0 && clipMaskSupplier.getClippingFlag(z, absX + 1, absY - 1) and 0x12c010e == 0 && clipMaskSupplier.getClippingFlag(z, absX + size, absY - 1) and 0x12c0183 == 0 && clipMaskSupplier.getClippingFlag(z, absX + size, absY + (size - 2)) and 0x12c01e0 == 0) {
                    for (i in 1 until size - 1) {
                        if (clipMaskSupplier.getClippingFlag(z, absX + size, absY + (i - 1)) and 0x12c01e3 != 0 || clipMaskSupplier.getClippingFlag(z, absX + (i + 1), absY - 1) and 0x12c018f != 0) {
                            break@southEast
                        }
                    }
                    check(curX + 1, curY - 1, SOUTH_EAST_FLAG, thisCost)
                }
            } while (false)
            if (curX < 102 && curY < 102 && via[curX + 1][curY + 1] == 0 && clipMaskSupplier.getClippingFlag(z, absX + 1, absY + size) and 0x12c0138 == 0 && clipMaskSupplier.getClippingFlag(z, absX + size, absY + size) and 0x12c01e0 == 0 && clipMaskSupplier.getClippingFlag(z, absX + size, absY + 1) and 0x12c0183 == 0) {
                for (i in 1 until size - 1) {
                    if (clipMaskSupplier.getClippingFlag(z, absX + (i + 1), absY + size) and 0x12c01f8 != 0 || clipMaskSupplier.getClippingFlag(z, absX + size, absY + (i + 1)) and 0x12c01e3 != 0) {
                        continue@main
                    }
                }
                check(curX + 1, curY + 1, NORTH_EAST_FLAG, thisCost)
            }
        }
    }

    companion object {
        /** The A* search's order of directions to try. */
        private val ORTHOGONALS_FIRST = arrayOf(Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST, Direction.SOUTH_WEST, Direction.NORTH_WEST, Direction.SOUTH_EAST, Direction.NORTH_EAST)
    }

    /**
     * academy: a search's clip flags, each tile in its scene read from the supplier once: the A* search asks for every tile
     * up to sixteen times (each neighbour's step checks), and those reads were most of its time. A region that loads
     * mid-search can change flags already read (a wall on its edge flags the tile across), so any load forgets them all.
     */
    private class FlagMemo : ClipMaskSupplier {
        private lateinit var supplier: ClipMaskSupplier
        private var baseX = 0
        private var baseY = 0
        private var z = 0
        private val flags = IntArray(104 * 104)
        private val read = IntArray(104 * 104) // the generation a tile's flag was read in
        private var generation = 0
        private var loads = 0

        fun begin(supplier: ClipMaskSupplier, scene: Location): ClipMaskSupplier {
            this.supplier = supplier
            baseX = scene.x; baseY = scene.y; z = scene.z
            loads = Region.loads
            forget()
            return this
        }

        private fun forget() {
            if (generation == Int.MAX_VALUE) { java.util.Arrays.fill(read, 0); generation = 0 }
            generation++
        }

        override fun getClippingFlag(z: Int, x: Int, y: Int): Int {
            val sx = x - baseX
            val sy = y - baseY
            if (z != this.z || sx < 0 || sy < 0 || sx >= 104 || sy >= 104) return supplier.getClippingFlag(z, x, y)
            if (Region.loads != loads) { loads = Region.loads; forget() }
            val i = sx * 104 + sy
            if (read[i] == generation) return flags[i]
            val flag = supplier.getClippingFlag(z, x, y)
            if (Region.loads == loads) { flags[i] = flag; read[i] = generation }
            return flag
        }
    }
}
