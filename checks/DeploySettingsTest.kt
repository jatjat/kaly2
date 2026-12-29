import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Checks that previews, the live site and CI's cluster all give kaly2 the same CPUs and memory. */
class DeploySettingsTest {
    private val CLOUD_RUN_DISK_LIMIT_GI = 100

    private val ci = File(".github/workflows/ci.yml").readText()
    private val cluster = File("k8s/kaly2.yaml").readText()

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
    fun ciTestsWithTheSameCpusAndMemory() {
        val limits = cluster.substringAfter("limits:").substringBefore("requests:")
        assertEquals("CPUs in k8s/kaly2.yaml", setting(sizes[0], "cpu"), Regex("""cpu: "(\w+)"""").find(limits)!!.groupValues[1])
        assertEquals("memory in k8s/kaly2.yaml", setting(sizes[0], "memory"), Regex("""memory: (\w+)""").find(limits)!!.groupValues[1])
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
