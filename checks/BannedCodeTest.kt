import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Code that looks fine but has caused bugs here, and what to use instead. */
class BannedCodeTest {
    private class Ban(val instead: String, val code: Regex, val files: Regex = Regex(""))

    private val bans = listOf(
        Ban("a java.util.Random with a seed, so every run is the same",
            Regex("""\bMath\.random\(|\bRandom\(\)|ThreadLocalRandom|SecureRandom|randomUUID|kotlin\.random|\.shuffled\(\)|\.random\(\)|\bshuffle\(\w+\)""")),
        Ban("FloatMath or StrictMath, because Math can give different results on different machines",
            Regex("""(?<!\w)Math\.(sin|cos|tan|asin|acos|atan|atan2|exp|log|log10|pow|hypot|cbrt)\(|kotlin\.math\.(sin|cos|tan|asin|acos|atan|atan2|exp|ln|pow|hypot)"""),
            Regex("^core/src/main/")),
        Ban("code that handles the error, or at least prints it",
            Regex("""catch \([^)]*\) \{\s*\}""")),
        Ban("rotate() from General.kt, because leJOS's poses turn in degrees and ours are in radians",
            Regex("""\.(arcUpdate|rotateUpdate|moveUpdate|relativeBearing|pointAt)\(|(?<!toRadians\([\w.]{0,40})\.angleTo\(""")),
        Ban("a loop or a latch that waits for the event that the test needs. If a sleep is right, say why on the same line",
            Regex("""(?m)^(?!.*(\bwhile \(|//)).*\.sleep\("""),
            Regex("/src/test/|/e2e/"))
    )

    private fun problems(path: String, text: String) = bans.filter { it.files.containsMatchIn(path) }.flatMap { ban ->
        ban.code.findAll(text).map { found ->
            val line = text.substring(0, found.range.first).count { it == '\n' } + 1
            "$path:$line: instead of ${found.value.trim().lines().first()} use ${ban.instead}"
        }.toList()
    }

    // Bazel only gives this test a link to MODULE.bazel, which shows where the checkout is
    private val checkout = File("MODULE.bazel").canonicalFile.parentFile
    private val files = listOf("app/src", "app/e2e", "core/src", "desktop/src", "ev3/src").flatMap { File(checkout, it).walkTopDown().toList() }

    @Test
    fun codeHasNoneOfThese() {
        val code = files.filter { it.extension == "kt" }
        assertTrue("found only ${code.size} files to check", code.size > 150)

        assertEquals("", code.flatMap { problems(it.relativeTo(checkout).path, it.readText()) }.joinToString("\n"))
    }

    @Test
    fun everyTestIsListed() {
        val tests = files.map { it.name }.filter { it.endsWith("Test.kt") }
        val lists = files.filter { it.name == "BUILD.bazel" || it.name == "AllTests.kt" } + File(checkout, "desktop/BUILD.bazel")
        val listed = lists.joinToString("\n") { it.readText() }
        val forgotten = tests.filter { !listed.contains("$it\"") && !listed.contains(it.replace(".kt", "::class")) }

        assertEquals("these tests never run, add them to their folder's BUILD.bazel, or the app's to AllTests.kt", emptyList<String>(), forgotten)
    }

    @Test
    fun findsThePastBugs() {
        val core = "core/src/main/Bug.kt"
        val pastBugs = listOf(
            "val start = Math.random() / size",
            "Collections.shuffle(points, Random())",
            "Collections.shuffle(points)",
            "val sessionSeed = seed ?: Random().nextLong()",
            "fun sin(value: Float): Float = Math.sin(value.toDouble()).toFloat()",
            "try { image = read(path) } catch (e: Exception) {\n        }",
            "pose.arcUpdate(distance, info.steerAngle)",
            "val robotMoveAngle = start.angleTo(end.location)"
        )
        pastBugs.forEach { assertEquals(it, 1, problems(core, it).size) }

        val fine = listOf("Collections.shuffle(points, Random(seed))", "StrictMath.sin(x)", "Random(seed)", "FloatMath.toRadians(start.angleTo(end.location))")
        fine.forEach { assertEquals(it, 0, problems(core, it).size) }

        val test = "app/src/test/Bug.kt"
        val fixedWaits = listOf("        Thread.sleep(1000)\n        shadowOf(app.mainLooper).idle()", "TimeUnit.SECONDS.sleep(3)")
        fixedWaits.forEach { assertEquals(it, 1, problems(test, it).size) }

        val waitsForAnEvent = listOf("while (robot.isOn) Thread.sleep(20)", "Thread.sleep(10) // until the next look")
        waitsForAnEvent.forEach { assertEquals(it, 0, problems(test, it).size) }
        assertEquals("the app itself may sleep", 0, problems(core, "Thread.sleep(1000)").size)
    }
}
