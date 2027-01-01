package com.tunelab.musictag

/**
 * 把一个歌手字段拆成多个歌手。
 *
 * 本地音乐的 ARTIST 标签里常见「陈慧娴/黎明」「罗大佑&蒋志光」「A feat. B」这种写法，
 * 直接拿去聚合会得到一堆「A/B」式的假歌手，所以在这里统一拆开。
 *
 * 拆分规则分两类：
 * 1. 标点分隔： / ／ & ＆ 、 , ， ; ； | × +  —— 两侧可以没有空格
 * 2. 英文连接词： feat. / ft. / featuring / with / vs —— 必须两边都有空格，
 *    免得把 Wither、Feature 这类正常单词切断
 *
 * 少数本身名字里就带分隔符的乐队（AC/DC 等）在 [KEEP] 里放过，不拆。
 */
object ArtistNames {

    private const val UNKNOWN = "未知艺术家"

    /** 名字里天生带分隔符、不该拆的。比较时用小写。 */
    private val KEEP = setOf("ac/dc", "acdc", "a/b", "x&y")

    private val PUNCT = Regex("\\s*[/／&＆、,，;；|×+]\\s*")

    private val WORDS = Regex(
        "\\s+(?:feat\\.?|ft\\.?|featuring|with|vs\\.?)\\s+",
        RegexOption.IGNORE_CASE
    )

    /** 一首歌最多归到几个歌手名下，防止标签写成一长串。 */
    private const val MAX = 8

    fun split(raw: String?): List<String> {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return listOf(UNKNOWN)
        if (KEEP.contains(s.lowercase())) return listOf(s)

        val out = ArrayList<String>(4)
        val seen = HashSet<String>()
        for (chunk in s.split(PUNCT)) {
            for (part in chunk.split(WORDS)) {
                val name = part.trim().trim('-', '·', '.', ' ')
                if (name.isEmpty()) continue
                // 纯数字、纯标点的碎片跳过
                if (name.none { it.isLetter() }) continue
                if (!seen.add(name.lowercase())) continue
                out.add(name)
                if (out.size >= MAX) return out
            }
        }
        return if (out.isEmpty()) listOf(s) else out
    }

    /** 给列表用：拆开并去重，保留首次出现的写法。 */
    fun distinctAll(rawList: List<String>): List<String> {
        val out = ArrayList<String>()
        val seen = HashSet<String>()
        for (r in rawList) {
            for (n in split(r)) {
                if (seen.add(n.lowercase())) out.add(n)
            }
        }
        return out
    }
}
