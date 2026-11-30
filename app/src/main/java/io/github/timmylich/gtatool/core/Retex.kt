package io.github.timmylich.gtatool.core

/**
 * Plans a retexture (PC .txd files → mobile texture databases) so that every model shows what it would show on PC.
 *
 * The game's lookup (TextureDatabaseRuntime::GetTexture in libGTASA.so), names compared case-sensitively:
 *  1. "<name>" in the registered databases, following "affiliate=" aliases;
 *  2. "<name>_<TXD of the model, as written in the .ide>", but only when the entry found in step 1, or an alias target
 *     of it, has hassibling=1.
 * So a TXD-specific copy needs the flag on the plain entry, and a plain entry is shared by every TXD without a copy.
 *
 * On PC a model takes a texture from its TXD, then from the parent TXDs. The plan covers these (TXD, texture) pairs:
 *  - the plain entry is overwritten only when every model that references the texture uses a TXD of the pack;
 *    otherwise it keeps its picture and each TXD of the pack gets its own "<name>_<txd>" copy;
 *  - TXDs sharing a picture share one copy through aliases;
 *  - entries outside the plan that resolve through an overwritten one keep their picture ([Plan.prepare]).
 */
object Retex {
  /** One texture of the pack: [txd] is the TXD name without extension, [hash] identifies the picture. */
  class Item(val txd: String, val name: String, val hash: Long) {
    val key get() = "${txd.lowercase()}/${name.lowercase()}"
  }

  /** Write [item]'s picture as [target] into [db]; [like] is the entry whose attributes and size a new entry inherits. */
  class Write(val db: TexDb, val target: String, val item: Item, val like: TexDb.Entry?, val plain: String)

  class Alias(val db: TexDb, val name: String, val target: String)

  /** [prepare], then write every [writes] (exact names), then [finish]. */
  class Plan(val writes: List<Write>, val aliases: List<Alias>, val missing: List<Item>, private val flags: Set<Pair<TexDb, String>>) {
    /** TXD-specific copies. */
    val split get() = writes.count { it.target != it.plain }
    val dbs: Set<TexDb> get() = (writes.map { it.db } + aliases.map { it.db }).toSet()
    // Overwritten entry → the entry that took over its data.
    private val moved = HashMap<TexDb.Entry, TexDb.Entry>()
    private val keepFlag = ArrayList<Pair<TexDb, TexDb.Entry>>()

    /**
     * Names outside the plan that resolve through an entry of the plan are detached from it and keep their picture.
     * The old data is handed over, not copied, so the database does not grow.
     */
    fun prepare() {
      for (db in dbs) {
        val ops = (writes.filter { it.db === db }.map { it.target } + aliases.filter { it.db === db }.map { it.name }).toHashSet()
        // What made an entry's copies readable may have been the flag of its alias target.
        for (e in db.entries) if (flagged(db, e) && e.attrs()["hassibling"] != "1") keepFlag += db to e
        val detach = ArrayList<Pair<TexDb.Entry, TexDb.Entry>>()
        for (e in db.entries) if (e.name !in ops && e.offset < 0) {
          val links = chain(db, e)
          if (links.last().offset >= 0 && links.any { it.name in ops }) detach += e to links.last()
        }
        for ((e, stored) in detach) {
          val heir = if (stored.name in ops) moved[stored] else stored
          if (heir != null) db.alias(e.name, heir.name, exact = true)
          else { db.handOver(stored, e); moved[stored] = e }
        }
      }
    }

    /** [failed] are the writes that did not happen. */
    fun finish(failed: Set<Write> = emptySet()) {
      val bad = failed.map { it.db to it.target }.toSet()
      for ((db, t) in bad) db.exact(t)?.let { e -> moved[e]?.let { db.alias(t, it.name, exact = true) } }
      for (a in aliases) if ((a.db to a.target) !in bad) a.db.alias(a.name, a.target, exact = true)
      for ((db, e) in keepFlag) if (db in dbs) db.setSibling(e)
      for ((db, n) in flags) db.exact(n)?.let(db::setSibling)
    }
  }

  private const val MAX_HOPS = 8

  /** [e] and every entry its aliases lead to; the last one has the data unless the chain is broken. */
  private fun chain(db: TexDb, e: TexDb.Entry): List<TexDb.Entry> {
    val out = arrayListOf(e)
    while (out.last().offset < 0 && out.size <= MAX_HOPS) out += db.find(out.last().attrs()["affiliate"] ?: break) ?: break
    return out
  }

  private fun flagged(db: TexDb, e: TexDb.Entry) = chain(db, e).any { it.attrs()["hassibling"] == "1" }

  /** Follows aliases from [name] to the entry that has data (null when the chain is broken or too long). */
  fun resolve(db: TexDb, name: String): TexDb.Entry? = db.find(name)?.let { chain(db, it).last() }?.takeIf { it.offset >= 0 }

  /** The entries of [db] that models reach by [tex]: a database can hold several spellings as different textures. */
  private fun plains(db: TexDb, game: GameModels, tex: String): List<TexDb.Entry> =
    game.texSpellings(tex).mapNotNull { db.exact(it) }.ifEmpty { listOfNotNull(db.find(tex)) }

  /** The stored texture a model with [txd] shows for [name], by the game's rules. */
  fun shown(db: TexDb, game: GameModels, txd: String, name: String): TexDb.Entry? {
    val plain = plains(db, game, name).firstOrNull() ?: return null
    val copy = if (flagged(db, plain)) game.spellings(txd).firstNotNullOfOrNull { db.exact("${plain.name}_$it") } else null
    return chain(db, copy ?: plain).last().takeIf { it.offset >= 0 }
  }

  /**
   * "txd/texture" (lowercase) → the TXD and the pack texture this pair shows on PC. Besides the TXDs of the pack these
   * are the TXDs that inherit the texture from one of them.
   */
  fun contexts(dbs: List<TexDb>, items: List<Item>, game: GameModels): Map<String, Pair<String, Item>> {
    val out = LinkedHashMap<String, Pair<String, Item>>()
    for (i in items) out.putIfAbsent(i.key, i.txd to i)
    val packTxds = items.map { it.txd.lowercase() }.toHashSet()
    for (i in items) {
      val used = game.users(i.name)
      fun inherit(txd: String, depth: Int) {
        if (depth < MAX_HOPS) for (c in game.children(txd)) {
          val k = "$c/${i.name.lowercase()}"
          if (k in out) continue
          if (c !in packTxds && dbs.any { it.find("${i.name}_$c") != null }) continue // the TXD has its own picture
          if (c in used) out[k] = c to i
          inherit(c, depth + 1)
        }
      }
      inherit(i.txd, 0)
    }
    return out
  }

  /**
   * [addTo]: database for textures no database has, when a model uses them; with [addUnused] also the ones no known
   * model references (they may be applied by scripts). The rest is reported as missing.
   * [skip]: keys of items the game already shows; their TXDs keep what they have.
   */
  fun plan(dbs: List<TexDb>, items: List<Item>, game: GameModels, addTo: TexDb?, addUnused: Boolean = false, skip: Set<String> = emptySet()): Plan {
    val writes = ArrayList<Write>(); val aliases = ArrayList<Alias>(); val missing = ArrayList<Item>()
    val flags = LinkedHashSet<Pair<TexDb, String>>()
    fun place(db: TexDb, plain: String, members: List<Pair<String, Item>>, overwrite: Boolean) {
      val clusters = members.groupBy { it.second.hash }.values.sortedByDescending { it.size }
      for ((i, c) in clusters.withIndex()) {
        val names = c.flatMap { (t, _) -> game.spellings(t).map { "${plain}_$it" } }.distinct()
        val like = resolve(db, plain)
        if (i == 0 && overwrite) {
          writes += Write(db, plain, c[0].second, like, plain)
          for (n in names) if (db.exact(n) != null) aliases += Alias(db, n, plain)
        } else {
          writes += Write(db, names[0], c[0].second, db.exact(names[0])?.let { resolve(db, it.name) } ?: like, plain)
          for (n in names.drop(1)) aliases += Alias(db, n, names[0])
          flags += db to plain
        }
      }
    }
    for ((tex, list) in contexts(dbs, items, game).filterValues { it.second.key !in skip }.entries.groupBy({ it.key.substringAfter('/') }, { it.value })) {
      val users = game.users(tex)
      val found = dbs.filter { it.find(tex) != null }
      val all = list.map { it.first.lowercase() }.toSet().containsAll(users)
      for (db in found) for (e in plains(db, game, tex)) place(db, e.name, list, all)
      if (found.isNotEmpty()) continue
      val add = if (addTo == null) emptyList() else if (addUnused) list else list.filter { it.first.lowercase() in users }
      if (add.isNotEmpty()) for (n in game.texSpellings(list[0].second.name)) place(addTo!!, n, add, true)
      missing += (list - add.toSet()).map { it.second }
    }
    return Plan(writes, aliases, missing.distinctBy { it.key }, flags)
  }

  /** Spells texture references the way the databases do: PC ignores case, the mobile game does not. */
  fun fixCase(dff: ByteArray, dbs: List<TexDb>): ByteArray =
    Rw.renameDff(dff) { n -> if (dbs.any { it.exact(n) != null }) null else dbs.firstNotNullOfOrNull { it.find(n)?.name } }

  /** Picture hash for grouping identical textures across TXDs. */
  fun hash(t: Rw.Tex): Long = (t.w.toLong() shl 48) xor (t.h.toLong() shl 32) xor (t.px.contentHashCode().toLong() and 0xffffffffL)

  /** [t] looks like what models with [txd] already show for it, in every database that has it. */
  fun unchanged(dbs: List<TexDb>, game: GameModels, txd: String, t: Rw.Tex): Boolean {
    val found = dbs.filter { it.find(t.name) != null }
    return found.isNotEmpty() && found.all { db -> shown(db, game, txd, t.name)?.let { same(db, it, t.px, t.w, t.h) } ?: false }
  }

  /**
   * True when [px] looks like the stored texture [e] (same picture, allowing for DXT loss), compared at about
   * 32 px. Lets a whole-map pack skip the textures it does not change.
   */
  fun same(db: TexDb, e: TexDb.Entry, px: IntArray, w: Int, h: Int): Boolean {
    var lv = 0; var ew = e.width; var eh = e.height
    if (e.mips) while (maxOf(ew, eh) / 2 >= 32) { ew /= 2; eh /= 2; lv++ }
    val old = db.decode(e, lv) ?: return false
    val s = minOf(32, old.w, old.h)
    val a = Pixels.resize(old.px, old.w, old.h, s, s)
    val b = Pixels.resize(px, w, h, s, s)
    var sum = 0L; var worst = 0
    for (i in a.indices) for (sh in 0..24 step 8) {
      val d = Math.abs((a[i] ushr sh and 255) - (b[i] ushr sh and 255))
      sum += d; if (d > worst) worst = d
    }
    return sum < a.size * 4L * 6 && worst < 64
  }
}
