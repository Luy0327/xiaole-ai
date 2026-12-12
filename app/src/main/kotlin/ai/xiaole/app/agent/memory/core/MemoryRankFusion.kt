package ai.xiaole.app.agent.memory.core

internal data class MemoryFusedCandidate(
    val atom: MemoryAtom,
    val score: Double,
    val normalizedScore: Double,
)

internal object MemoryRankFusion {
    private const val RRF_K = 60

    fun fuse(channels: List<List<MemoryAtom>>): List<MemoryFusedCandidate> {
        val scores = linkedMapOf<String, Pair<MemoryAtom, Double>>()
        channels.forEach { channel ->
            val seen = mutableSetOf<String>()
            var rank = 0
            channel.forEach atomLoop@ { atom ->
                if (!seen.add(atom.atomId)) return@atomLoop
                rank += 1
                val contribution = 1.0 / (RRF_K + rank)
                val (existingAtom, existingScore) = scores[atom.atomId] ?: (atom to 0.0)
                scores[atom.atomId] = existingAtom to existingScore + contribution
            }
        }
        val maximumScore = scores.values.maxOfOrNull { it.second } ?: return emptyList()
        return scores.values
            .map { (atom, score) ->
                MemoryFusedCandidate(
                    atom = atom,
                    score = score,
                    normalizedScore = score / maximumScore,
                )
            }
            .sortedWith(compareByDescending<MemoryFusedCandidate> { it.score }.thenBy { it.atom.atomId })
    }
}
