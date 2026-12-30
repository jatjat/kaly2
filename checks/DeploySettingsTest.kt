import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Checks the Cloud Run settings that ci.yml starts kaly2 with, for previews and for the live site. */
class DeploySettingsTest {
    private val CLOUD_RUN_DISK_LIMIT_GI = 100

    private val ci = File(".github/workflows/ci.yml").readText()

    private val sizes = Regex("""size=\(([^)]*)\)""").findAll(ci).map { it.groupValues[1].trim().replace(Regex("""\s+"""), " ") }
        .filter { it.contains("--memory") }.toList()

    private fun setting(size: String, name: String) =
        Regex("""\b$name[ =]"?(\w+)""").find(size)?.groupValues?.get(1) ?: throw AssertionError("no $name in: $size")

    @Test
    fun previewsAndTheLiveSiteGetTheSameServer() {
        assertEquals("kaly2 is deployed as a preview and live", 2, sizes.size)
        assertEquals("the sizes in ci.yml have to be the same", sizes[0], sizes[1])
    }

    @Test
    fun theDatabaseIsOnADiskThatFitsTheQuota() {
        assertTrue("the database is in the home folder, /root, which is in memory unless a disk is there",
            sizes.all { it.contains("type=ephemeral-disk") && it.contains("mount-path=/root") })
        val disk = setting(sizes[0].substringAfter("ephemeral-disk"), "size").removeSuffix("Gi").toInt()
        val servers = setting(sizes[0], "max").toInt()
        assertTrue("$servers servers with $disk GB disks is more than the $CLOUD_RUN_DISK_LIMIT_GI GB Cloud Run allows",
            servers * disk <= CLOUD_RUN_DISK_LIMIT_GI)
    }
}
