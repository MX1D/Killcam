package net.mx1d.killcam

import net.mx1d.killcam.recording.Area
import net.mx1d.killcam.recording.BlockChange
import net.mx1d.killcam.recording.Piece
import net.mx1d.killcam.recording.Step
import net.mx1d.killcam.recording.Terrain
import org.bukkit.Material
import org.bukkit.block.data.BlockData
import org.mockbukkit.mockbukkit.MockBukkit
import java.lang.reflect.Proxy
import java.util.UUID
import kotlin.math.floor
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TerrainTest {
    private val area = Area(100, 200, 60, 70, 5)
    private val cells by lazy { (-5..5).sumOf { x -> (-5..5).count { z -> area.isInside(x, z) } } }

    private val air = block(Material.AIR, false)
    private val stone = block(Material.STONE, true)
    private val filler = block(Material.DIRT, true)
    private val ore = block(Material.DIAMOND_ORE, true)
    private val glass = block(Material.GLASS, false)

    // the mocked server can't tell which blocks are see-through
    private fun block(material: Material, occluding: Boolean): BlockData =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(BlockData::class.java)) { proxy, method, args ->
            when (method.name) {
                "getMaterial" -> material
                "isOccluding" -> occluding
                "equals" -> proxy === args[0]
                "hashCode" -> material.hashCode()
                else -> material.name
            }
        } as BlockData

    private fun build(limit: Int = 1000, changes: List<BlockChange> = emptyList(), sky: Int = 63, victim: Step = Step(0, 100.5, 63.0, 200.5), blockAt: (Int, Int, Int) -> BlockData) =
        Terrain(area, changes, { _, _ -> sky }, { _, _ -> filler }, blockAt).build(limit, listOf(victim))

    private fun flat(x: Int, y: Int, z: Int) = if (y <= 62) stone else air

    private fun Piece.covers(x: Int, y: Int, z: Int): Boolean {
        fun inside(start: Float, size: Int, at: Int) = at in floor(start + 0.5f).toInt() until floor(start + 0.5f).toInt() + size
        return inside(this.x, width, x - area.x) && y - area.minY in this.y.toInt() until this.y.toInt() + height && inside(this.z, depth, z - area.z)
    }

    @BeforeTest
    fun setUp() {
        MockBukkit.mock()
    }

    @AfterTest
    fun tearDown() = MockBukkit.unmock()

    @Test
    fun `only the surface and the cut edge are kept`() {
        val pieces = build(blockAt = ::flat)
        assertEquals(cells, pieces.count { it.y == 2f })
        assertTrue(pieces.size < cells * 3)
        assertTrue(pieces.none { it.covers(100, 61, 200) })
    }

    @Test
    fun `low walls still leave everything seen over them`() {
        // a room up to y 68 with a wall in it that ends below the ceiling
        val terrain = Terrain(area, emptyList(), { _, _ -> 80 }, { _, _ -> filler }, { x, y, _ ->
            if (y <= 62 || y >= 69 || x == 102 && y <= 66) stone else air
        }, 64)
        val pieces = terrain.build(1000, listOf(Step(0, 100.5, 63.0, 200.5)))
        assertEquals(2, pieces.maxOf { it.y + it.height }.toInt() - 3)
        assertTrue(pieces.any { it.covers(102, 64, 200) })
        assertTrue(terrain.isSeen(0, 104.5, 63.0, 200.5))
    }

    @Test
    fun `a hidden cave is left out`() {
        val pieces = build { x, y, z -> if (x == 100 && y == 61 && z == 200) glass else flat(x, y, z) }
        assertTrue(pieces.none { it.block == glass })
    }

    @Test
    fun `merging stays within the limit and still covers the surface`() {
        val pieces = build(limit = 60, blockAt = ::flat)
        assertTrue(pieces.size <= 60, "${pieces.size} pieces")
        for (x in 95..105) for (z in 195..205) {
            if (area.contains(x, 62, z)) assertEquals(1, pieces.count { it.covers(x, 62, z) }, "$x $z")
        }
    }

    @Test
    fun `a block that was placed and broken again is only there in between`() {
        val world = UUID.randomUUID()
        val changes = listOf(
            BlockChange(20, world, 100, 63, 200, air, glass),
            BlockChange(50, world, 100, 63, 200, glass, air)
        )
        val placed = build(changes = changes, blockAt = ::flat).single { it.covers(100, 63, 200) }
        assertEquals(20, placed.from)
        assertEquals(50, placed.to)
    }

    @Test
    fun `ground that was blown away shows what is below it afterwards`() {
        val changes = listOf(BlockChange(30, UUID.randomUUID(), 100, 62, 200, stone, air))
        val pieces = build(changes = changes) { x, y, z -> if (x == 100 && y == 62 && z == 200) air else flat(x, y, z) }
        val broken = pieces.single { it.covers(100, 62, 200) }
        assertEquals(30, broken.to)
        assertTrue(pieces.any { it.covers(100, 61, 200) && it.to == Int.MAX_VALUE })
    }

    @Test
    fun `ores and caves at the cut stay a secret`() {
        // a cave through the whole model, with ore around it
        val pieces = build { x, y, z -> if (y == 61) air else if (y in 60..61) ore else flat(x, y, z) }
        assertTrue(pieces.none { it.block == ore })
        assertTrue(pieces.any { it.block == filler && it.covers(105, 61, 200) })
    }

    @Test
    fun `below the ground only the victim's own cave is shown`() {
        val own = setOf(99, 100, 101)
        val pieces = build(sky = 100, victim = Step(0, 100.5, 65.0, 200.5)) { x, y, z ->
            if (z == 200 && y == 65 && x in own) air else if (z == 200 && y == 65 && x == 102) ore else if (z == 200 && y == 67) glass else stone
        }
        assertTrue(pieces.any { it.block == ore })
        assertTrue(pieces.none { it.block == glass })
        assertTrue(pieces.filter { it.y == area.height - 1f }.all { it.block == filler })
    }

    @Test
    fun `a floor above the victim stays a secret`() {
        fun seenAbove(sky: Int): Boolean {
            val room = { _: Int, y: Int, _: Int -> if (y >= 69) air else stone }
            val terrain = Terrain(area, emptyList(), { _, _ -> sky }, { _, _ -> filler }, room)
            terrain.build(1000, listOf(Step(0, 100.5, 69.0, 200.5)))
            assertTrue(terrain.isSeen(0, 100.5, 69.0, 200.5))
            return terrain.isSeen(0, 100.5, 73.0, 200.5)
        }
        assertFalse(seenAbove(sky = 80))
        assertTrue(seenAbove(sky = 69))
    }

    // the victim is in a room at x 98, a wall at x 99 and somebody else's room at x 100 to 102
    private fun rooms(wall: BlockData) = { x: Int, y: Int, z: Int ->
        if (z != 200 || y !in 65..66) stone else if (x == 99) wall else if (x in 97..102) air else stone
    }

    private fun seesOther(tick: Int, wall: BlockData, changes: List<BlockChange> = emptyList(), steps: List<Step> = listOf(Step(0, 98.5, 65.0, 200.5))): Boolean {
        val terrain = Terrain(area, changes, { _, _ -> 100 }, { _, _ -> filler }, rooms(wall))
        terrain.build(1000, steps)
        return terrain.isSeen(tick, 101.5, 65.0, 200.5)
    }

    @Test
    fun `the room next door is only seen after its wall is gone`() {
        val changes = listOf(65, 66).map { BlockChange(50, UUID.randomUUID(), 99, it, 200, stone, air) }
        assertFalse(seesOther(49, air, changes))
        assertTrue(seesOther(50, air, changes))
        assertFalse(seesOther(80, stone))
    }

    @Test
    fun `a room the victim left into another one isn't seen any more`() {
        val changes = listOf(65, 66).map { BlockChange(50, UUID.randomUUID(), 99, it, 200, air, stone) }
        assertTrue(seesOther(20, stone, changes))
        assertFalse(seesOther(60, stone, changes, listOf(Step(20, 98.5, 65.0, 200.5), Step(60, 98.5, 65.0, 200.5))))
    }

    @Test
    fun `nobody looks through shulker boxes and powder snow`() {
        assertTrue(seesOther(0, glass))
        assertFalse(seesOther(0, block(Material.SHULKER_BOX, false)))
        assertFalse(seesOther(0, block(Material.POWDER_SNOW, false)))
    }

    @Test
    fun `the surface above a sealed room isn't shown`() {
        val shelter = { x: Int, y: Int, z: Int -> if (y > 66 || x == 100 && y in 62..63 && z == 200) air else stone }
        fun sees(victim: Step): Boolean {
            val terrain = Terrain(area, emptyList(), { _, _ -> 67 }, { _, _ -> filler }, shelter)
            terrain.build(1000, listOf(victim))
            return terrain.isSeen(0, 102.5, 67.0, 200.5)
        }
        assertFalse(sees(Step(0, 100.5, 62.0, 200.5)))
        assertTrue(sees(Step(0, 100.5, 67.0, 200.5)))
    }

    @Test
    fun `ore that was blown up shows after the blast, not before`() {
        val changes = listOf(BlockChange(20, UUID.randomUUID(), 105, 61, 200, ore, air), BlockChange(20, UUID.randomUUID(), 105, 62, 200, stone, air))
        val pieces = build(changes = changes) { x, y, z -> if (x == 105 && z == 200 && y in 61..62) air else flat(x, y, z) }
        assertTrue(pieces.none { it.block == ore })
        assertEquals(filler, pieces.single { it.covers(105, 61, 200) }.block)
    }

    @Test
    fun `digging nobody could see is left out`() {
        val changes = listOf(BlockChange(20, UUID.randomUUID(), 100, 60, 200, ore, air))
        assertTrue(build(changes = changes, blockAt = ::flat).none { it.block == ore })
    }
}
