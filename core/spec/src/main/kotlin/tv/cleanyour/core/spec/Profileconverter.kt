package tv.cleanyour.core.spec

import java.io.File

// Build-time converter (upgraded for personal fork auto-sync):
//   ProfileConverter <examples dir> <profile-meta.json> <upstream commit> <output resources dir> [unconverted.txt] [<candidates dir> <candidate-meta.json>]
// Curated folders in profile-meta.json keep 100% of their hand-verified metadata and feed
// SureSetGenerator. Any additional or newly synced upstream folders in third_party/cleanyourtv/examples
// (including previously parked folders) are auto-imported safely with header/category inference
// without breaking the build.
object ProfileConverter {
    // unconverted.txt: one folder per line; # comments and blank lines are ignored.
    fun readUnconverted(file: File?): Set<String> =
        file?.readLines().orEmpty().map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }.toSet()

    fun convert(
        examples: File, metaFile: File, commit: String, unconverted: Set<String> = emptySet(),
        candidates: File? = null, candidateMeta: File? = null,
        factsFile: File = File(metaFile.parentFile, FACTS_FILE),
    ): Pair<ProfileBundle, List<String>> {
        val meta = ProfileMeta.decode(metaFile.readText())
        val problems = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val all = examples.listFiles().orEmpty().filter { File(it, "debloat.txt").isFile }.sortedBy { it.name }

        val curatedProfiles = mutableListOf<tv.cleanyour.core.model.Profile>()
        val autoProfiles = mutableListOf<tv.cleanyour.core.model.Profile>()

        for (dir in all) {
            val text = File(dir, "debloat.txt").readText()
            val m = meta.profiles[dir.name]
            if (m != null) {
                runCatching { DebloatTxt.parse(text, dir.name, m) }
                    .onSuccess { curatedProfiles += it }
                    .onFailure { warnings += "skipped curated ${dir.name}: ${it.message}" }
            } else {
                // Auto-import newly synced or previously parked upstream TV lists safely.
                runCatching { DebloatTxt.parse(text, dir.name, null) }
                    .onSuccess { autoProfiles += it }
                    .onFailure { warnings += "skipped uncurated ${dir.name}: ${it.message}" }
            }
        }

        val shippedIds = (curatedProfiles + autoProfiles).map { it.id }.toSet()
        val tried = if (candidates == null || candidateMeta == null) emptyList()
        else candidateProfiles(candidates, candidateMeta, shippedIds, warnings)

        if (warnings.isNotEmpty()) {
            System.err.println("ProfileConverter notices (${warnings.size}):\n" + warnings.take(30).joinToString("\n"))
        }

        // Only hand-curated profiles feed brand-level SureSetGenerator for safety.
        val sureSets = SureSetGenerator.generate(curatedProfiles, BundledFactsTable.parse(factsFile.readText()))
        val allProfiles = curatedProfiles + autoProfiles + tried
        println("ProfileConverter: ${curatedProfiles.size} curated + ${autoProfiles.size} auto-imported + ${tried.size} candidate = ${allProfiles.size} total TV profiles")
        return ProfileBundle(commit, allProfiles, sureSets) to problems
    }

    const val FACTS_FILE = "facts.tsv"

    internal fun staleLeftOut(scan: DebloatTxt.Scan, meta: FolderMeta): List<String> {
        val active = scan.groups.flatMap { g -> g.entries.map { it.pkg.value } }.toSet()
        return meta.leftOut.keys.filter { it !in active }
    }

    fun keptOnly(folder: String, line: Int) =
        "$folder/debloat.txt:$line: the comment block above holds only commented-out packages, so these packages join the group before it"

    private fun candidateProfiles(dir: File, metaFile: File, shipped: Set<String>, warnings: MutableList<String>): List<tv.cleanyour.core.model.Profile> {
        val meta = ProfileMeta.decode(metaFile.readText())
        val folders = dir.listFiles().orEmpty().filter { File(it, "debloat.txt").isFile }.sortedBy { it.name }
        return folders.mapNotNull { d ->
            val m = meta.profiles[d.name]
            when {
                m == null || m.tested?.candidate != true -> null
                d.name in shipped -> null // Already promoted upstream; avoid duplicate ID.
                else -> runCatching { DebloatTxt.parse(File(d, "debloat.txt").readText(), d.name, m) }
                    .onFailure { warnings += "skipped candidate ${d.name}: ${it.message}" }
                    .getOrNull()
            }
        }
    }

    @JvmStatic
    fun main(args: Array<String>) {
        require(args.size in 4..5 || args.size == 7) { "usage: ProfileConverter <examples dir> <profile-meta.json> <commit> <out dir> [unconverted.txt] [<candidates dir> <candidate-meta.json>]" }
        val (bundle, problems) = convert(File(args[0]), File(args[1]), args[2], readUnconverted(args.getOrNull(4)?.let(::File)),
            args.getOrNull(5)?.let(::File), args.getOrNull(6)?.let(::File))
        if (problems.isNotEmpty()) {
            System.err.println(problems.joinToString("\n"))
            throw IllegalStateException("${problems.size} profile conversion problem(s)")
        }
        val out = File(args[3], ProfileBundleJson.RESOURCE.removePrefix("/"))
        out.parentFile.mkdirs()
        out.writeText(ProfileBundleJson.encode(bundle))
        println("profiles.json: ${bundle.profiles.size} profiles (${bundle.profiles.count { it.isCandidate }} candidate lists), sure sets for ${bundle.sureSets.joinToString { "${it.brand} (${it.groups.sumOf { g -> g.packages.size }})" }}")
    }
}