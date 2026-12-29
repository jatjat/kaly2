import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Code that looks fine but has caused bugs here, and what to use instead. */
class BannedCodeTest {
    private class Ban(val instead: String, val code: Regex, val folder: String = "")

    private val bans = listOf(
        Ban("a java.util.Random made from the robot's seed, so its run can be repeated",
            Regex("""\bMath\.random\(|\bRandom\(\)(?!\.nextLong\(\))|ThreadLocalRandom|kotlin\.random|\.shuffled\(\)|\.random\(\)"""),
            "core/src/main/"),
        Ban("FloatMath or StrictMath, because Math can give different results on different machines",
            Regex("""(?<!\w)Math\.(sin|cos|tan|asin|acos|atan|atan2|exp|log|log10|pow|hypot|cbrt)\(|kotlin\.math\.(sin|cos|tan|asin|acos|atan|atan2|exp|ln|pow|hypot)"""),
            "core/src/main/"),
        Ban("code that handles the error, or at least prints it",
            Regex("""catch \([^)]*\) \{\s*\}""")),
        Ban("rotate() from General.kt, because leJOS's poses turn in degrees and ours are in radians",
            Regex("""\.(arcUpdate|rotateUpdate|moveUpdate|relativeBearing|pointAt)\(|(?<!toRadians\([\w.]{0,40})\.angleTo\(""")),
        Ban("send(), which wraps the message the way the website expects",
            Regex("""toJson\((?!RTMsg|message)[^\n]*\)\)"""),
            "core/src/main/kotlin/ca/joelathiessen/kaly2/core/server/KalyWebSocket.kt")
    )

    private fun problems(path: String, text: String) = bans.filter { path.startsWith(it.folder) }.flatMap { ban ->
        ban.code.findAll(text).map { found ->
            val line = text.substring(0, found.range.first).count { it == '\n' } + 1
            "$path:$line: instead of ${found.value.trim().lines().first()} use ${ban.instead}"
        }.toList()
    }

    @Test
    fun codeHasNoneOfThese() {
        val files = listOf("app", "core", "desktop", "ev3").flatMap { File(it).walkTopDown().filter { file -> file.extension == "kt" }.toList() }
        assertTrue("found only ${files.size} files to check", files.size > 150)

        assertEquals("", files.flatMap { problems(it.path, it.readText()) }.joinToString("\n"))
    }

    @Test
    fun findsThePastBugs() {
        val core = "core/src/main/Bug.kt"
        val pastBugs = listOf(
            "val start = Math.random() / size",
            "Collections.shuffle(points, Random())",
            "fun sin(value: Float): Float = Math.sin(value.toDouble()).toFloat()",
            "try { image = read(path) } catch (e: Exception) {\n        }",
            "pose.arcUpdate(distance, info.steerAngle)",
            "val robotMoveAngle = start.angleTo(end.location)"
        )
        pastBugs.forEach { assertEquals(it, 1, problems(core, it).size) }
        assertEquals(1, problems("core/src/main/kotlin/ca/joelathiessen/kaly2/core/server/KalyWebSocket.kt",
            "connection.sendMessage(gson.toJson(successMsg))").size)

        val fine = listOf("val seed = Random().nextLong()", "StrictMath.sin(x)", "Random(seed)", "FloatMath.toRadians(start.angleTo(end.location))")
        fine.forEach { assertEquals(it, 0, problems(core, it).size) }
    }
}
